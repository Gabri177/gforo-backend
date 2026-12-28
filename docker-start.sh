#!/bin/sh
# 用普通用户运行，不用 root。以前用 root 存下的文件，先交给这个用户。
set -e
mkdir -p /app/data/uploads /app/data/media
if [ "$(id -u)" = 0 ]; then
  find /app/data -path /app/data/media -prune -o ! -user gforo -exec chown -h gforo:gforo {} +
  # 压图片和视频的服务是另一个用户（10002）：上传的文件只能看，做好的放进 media，后端再拿走
  chown gforo:10002 /app/data/media
  chmod 2770 /app/data/media
  chmod a+rx /app/data
  find /app/data/uploads -type d ! -perm -005 -exec chmod a+rx {} +
  exec setpriv --reuid=gforo --regid=gforo --clear-groups java $JAVA_OPTS -jar /app/app.jar
fi
exec java $JAVA_OPTS -jar /app/app.jar
