#!/bin/sh
# 用一份备份恢复数据库、点赞和上传的文件。先停下后端和 Redis。现在的数据会先另存一份，恢复错了还能再换回来。
#   sh restore.sh                    看看有哪些备份
#   sh restore.sh 20261224_040000    用这一份恢复
set -eu
DB=${DB_NAME:-gforo}
if [ -z "${1:-}" ]; then
  echo "现有的备份："; ls -1 /backups | grep -E '^[0-9]{8}_[0-9]{6}$' || echo "（还没有）"; exit 0
fi
from=/backups/$1
[ -f "$from/$DB.sql.gz" ] && [ -d "$from/data" ] || { echo "没有这一份备份：$1"; exit 1; }
gzip -t "$from/$DB.sql.gz"
gunzip -c "$from/$DB.sql.gz" | tail -1 | grep -q "Dump completed" || { echo "这一份备份不完整，没有动任何数据"; exit 1; }

# Redis 开着时，停下来的那一刻会把旧的又写回去
if [ -s "$from/redis.rdb" ] && bash -c "exec 3<>/dev/tcp/${REDIS_HOST:-redis}/6379" 2>/dev/null; then
  echo "Redis 还开着，没有动任何数据。先运行：docker compose stop gforo-backend redis"; exit 1
fi

echo "先把现在的数据另存一份……"
KEEP_DAYS=36500 sh "$(dirname "$0")/backup.sh" || { echo "没能另存现在的数据，所以停下了，没有动任何数据"; exit 1; }

echo "正在恢复数据库……"
run() { mysql -h "${DB_HOST:-mysql}" -u "${DB_USER:-root}" "$@"; }
run -e "DROP DATABASE IF EXISTS \`$DB\`; CREATE DATABASE \`$DB\`"
gunzip -c "$from/$DB.sql.gz" | run "$DB"

if [ -s "$from/redis.rdb" ]; then
  echo "正在恢复点赞……"
  # 只留 dump.rdb，Redis 下次启动时会从它接着用，见 redis/start.sh
  rm -rf /redis/appendonlydir /redis/.appendonlydir
  cp "$from/redis.rdb" /redis/dump.rdb
else
  echo "这一份备份里没有点赞，现在的点赞没有动。"
fi

echo "正在恢复上传的文件……"
find /data -mindepth 1 -delete
cp -a "$from/data/." /data/
echo "恢复好了，用的是 $1。现在可以启动 Redis 和后端了。"
