#!/bin/sh
# 启动 Redis，每一步都记到硬盘上（appendonly），突然断电最多丢一秒。
# 以前没开过 appendonly 的，旧数据都在 dump.rdb 里。直接打开的话，Redis 不会看它，点赞和登录会全部变空，
# 所以第一次先把旧数据放到新的位置。dump.rdb 不会动。
set -e
cd /data
if [ -s dump.rdb ] && [ ! -e appendonlydir ]; then
  rm -rf .appendonlydir
  mkdir .appendonlydir
  cp dump.rdb .appendonlydir/appendonly.aof.1.base.rdb
  echo "file appendonly.aof.1.base.rdb seq 1 type b" > .appendonlydir/appendonly.aof.manifest
  mv .appendonlydir appendonlydir
  echo "已经把 dump.rdb 里的旧数据接过来了"
fi
# 压图片和视频的那个服务（media）读的是陌生人传来的文件，万一被钻了空子，也只看得到自己排的队，看不到登录和点赞
if [ -n "${MEDIA_PASSWORD:-}" ]; then
  set -- "$@" --user media on ">$MEDIA_PASSWORD" "~media:*" "~events:media-done" resetchannels -@all \
    +ping +select +eval +time +get +set +del +hget +hset +hincrby +zadd +zrem +zrangebyscore +xadd +blpop +lpush +ltrim
fi
exec docker-entrypoint.sh "$@"
