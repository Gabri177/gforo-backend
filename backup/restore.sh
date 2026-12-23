#!/bin/sh
# 用一份备份恢复数据库和上传的文件。现在的数据会先另存一份，恢复错了还能再换回来。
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

echo "先把现在的数据另存一份……"
KEEP_DAYS=36500 sh "$(dirname "$0")/backup.sh" || { echo "没能另存现在的数据，所以停下了，没有动任何数据"; exit 1; }

echo "正在恢复数据库……"
run() { mysql -h "${DB_HOST:-mysql}" -u "${DB_USER:-root}" "$@"; }
run -e "DROP DATABASE IF EXISTS \`$DB\`; CREATE DATABASE \`$DB\`"
gunzip -c "$from/$DB.sql.gz" | run "$DB"

echo "正在恢复上传的文件……"
find /data -mindepth 1 -delete
cp -a "$from/data/." /data/
echo "恢复好了，用的是 $1。现在可以启动后端了。"
