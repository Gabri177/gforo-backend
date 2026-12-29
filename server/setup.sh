#!/bin/sh
# 把论坛装到服务器上，可以和别的项目放在一起。只需要 Docker：
#   sh server/setup.sh forum.example.com
# 再运行一次就是更新：密码和数据都不动。
set -eu
cd "$(dirname "$0")/.."

say() { printf '%s\n' "$*"; }
stop() { say "$*" >&2; exit 1; }

docker compose version >/dev/null 2>&1 || stop "没有找到 Docker Compose，请先装好 Docker：https://docs.docker.com/engine/install/ | Docker with Compose is required"
docker info >/dev/null 2>&1 || stop "连不上 Docker。没启动的先启动，没有权限的在前面加 sudo | Cannot reach Docker: start it, or run this with sudo"

saved() { sed -n "s/^$1=//p" .env 2>/dev/null | tail -1; }
domain=${1:-$(saved GFORO_DOMAIN)}
[ -n "$domain" ] || stop "后面写上论坛的域名：sh server/setup.sh forum.example.com | Add the forum's domain"
domain=$(printf %s "$domain" | sed -E 's#^https?://##; s#/.*$##' | tr 'A-Z' 'a-z')
printf %s "$domain" | grep -Eq '^[a-z0-9]([a-z0-9.-]*[a-z0-9])?$' || stop "这不像一个域名：$domain | Not a domain name: $domain"

secret() { od -An -N20 -tx1 /dev/urandom | tr -d ' \n'; }
# 端口有没有人在用。容器开的口也算
busy() { docker run --rm --network host --entrypoint sh redis:7 -c "cat /proc/net/tcp /proc/net/tcp6 2>/dev/null" | awk -v p="$(printf ':%04X' "$1")" '$4 == "0A" && substr($2, length($2) - 4) == p { found = 1 } END { exit !found }'; }

# 构建最多要 1.5 GB 左右。内存不够时，系统会把别的程序关掉，可能正好是别的项目，所以不够就先不动
need=${GFORO_BUILD_MB:-2000}
free=$(docker run --rm --entrypoint sh redis:7 -c "cat /proc/meminfo" | awk '/^(MemAvailable|SwapFree):/ { kb += $2 } END { print int(kb / 1024) }')
if [ "${free:-0}" -lt "$need" ]; then
  say "空着的内存只有 ${free:-0} MB，构建时可能挤掉别的项目，所以先停下了。加 2 GB 的 swap，再运行一次就行 | Only ${free:-0} MB of memory is free. Building could push out your other projects, so nothing was done. Add 2 GB of swap, then run this again:" >&2
  say "  sudo fallocate -l 2G /swapfile && sudo chmod 600 /swapfile && sudo mkswap /swapfile && sudo swapon /swapfile" >&2
  say "  echo '/swapfile none swap sw 0 0' | sudo tee -a /etc/fstab" >&2
  exit 1
fi

if [ ! -f .env ]; then
  # 数据还在、密码却没了的话，新密码打不开旧数据，不能往下走
  if docker volume inspect gforo_mysql-data >/dev/null 2>&1; then
    stop "这台机器上已经有论坛的数据（gforo_mysql-data），但是没有 .env。把原来的 .env 放回来再运行 | Forum data (gforo_mysql-data) is already here, but its .env is missing. Put it back first"
  fi
  # 以前直接用 docker compose up 装的，数据叫另一个名字。新装的碰不到它，但要先问清楚是不是真的想另装一个
  if [ -z "${GFORO_FRESH:-}" ] && docker volume inspect gforo-backend_mysql-data >/dev/null 2>&1; then
    stop "这台机器上有以前装的论坛（gforo-backend_mysql-data）。想把数据搬过来，看 README 的“装到服务器”；想另装一个空的，旧的不动，就在新文件夹里重新下载，再运行：GFORO_FRESH=1 sh server/setup.sh $domain | An older install is here. To move its data see the README. For a new empty forum beside it, download into a new folder and run the command above"
  fi
  port=${GFORO_PORT:-3000}
  while busy "$port"; do port=$((port + 1)); done
  web=
  for dir in ../gforo-frontend ../gforo-web; do
    if [ -z "$web" ] && [ -f "$dir/Dockerfile" ] && [ -f "$dir/next.config.ts" ]; then web=$dir; fi
  done
  (
    umask 077
    cat > .env <<E
# server/setup.sh 生成的。密码不要改：数据库是照它建的
COMPOSE_PROJECT_NAME=gforo
COMPOSE_FILE=docker-compose.yml:docker-compose.server.yml
# 清空就不压图片和视频，少占内存
COMPOSE_PROFILES=media
GFORO_DOMAIN=$domain
# 只在服务器自己里面用，外面打不开
GFORO_PORT=$port
GFORO_WEB=${web:-https://github.com/Gabri177/gforo-frontend.git#main}
GFORO_DB_PASSWORD=$(secret)
GFORO_REDIS_PASSWORD=$(secret)
GFORO_MEDIA_PASSWORD=$(secret)
E
  )
  say "密码都生成好了，存在 .env | Passwords are in .env"
elif [ "$domain" != "$(saved GFORO_DOMAIN)" ]; then
  sed "s/^GFORO_DOMAIN=.*/GFORO_DOMAIN=$domain/" .env > .env.new && cat .env.new > .env && rm .env.new
fi
port=$(saved GFORO_PORT)
sed -e "s/FORUM_DOMAIN/$domain/" -e "s/FORUM_PORT/$port/" server/nginx.conf > server/gforo.nginx.conf

say "正在构建，第一次要几分钟 | Building, a few minutes the first time"
# 一个一个来，内存小的服务器也撑得住
for part in gforo-backend web media; do
  if docker compose config --services | grep -qx "$part"; then docker compose build "$part"; fi
done
docker compose up -d --remove-orphans
# 后来关掉压缩的，把还在跑的那个收掉
docker compose config --services | grep -qx media || docker compose --profile media rm -sf media >/dev/null 2>&1 || true

printf '等论坛启动 | Waiting for the forum '
tries=0
until docker compose exec -T web node -e 'fetch("http://gforo-backend:8080/api/site").then((r) => process.exit(r.ok ? 0 : 1), () => process.exit(1))' 2>/dev/null; do
  tries=$((tries + 1))
  [ "$tries" -lt 90 ] || { say ""; stop "三分钟还没起来，看看 docker compose logs gforo-backend | Not up after three minutes, check the logs"; }
  printf .
  sleep 2
done
say ""
say ""
say "装好了，还差三步 | Installed. Three steps left:"
say ""
say "1. 交给现有的 nginx，再开 HTTPS | Hand it to your nginx, then turn on HTTPS:"
say "   sudo cp $(pwd)/server/gforo.nginx.conf /etc/nginx/conf.d/gforo.conf"
say "   sudo nginx -t && sudo systemctl reload nginx"
say "   sudo certbot --nginx -d $domain"
say ""
say "2. 看站长的用户名和密码 | The owner's name and password:"
say "   docker compose exec gforo-backend cat /app/data/first-login.txt"
say ""
say "3. 登录后打开 https://$domain/admin/settings/site，填上网址，再设发件邮箱 | Sign in, set the address, then the mail account"
