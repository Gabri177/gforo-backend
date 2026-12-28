#!/bin/sh
# 备份数据库、点赞（在 Redis 里），以及用户上传的文件和密钥。每次备份都是完整的一份，放在 /backups/年月日_时分秒/ 里。
# 没变过的文件和上一份共用同一块硬盘空间，所以每天备份也只多占新文件的地方。
#   sh backup.sh          马上备份一次
#   sh backup.sh daily    每天凌晨备份（docker compose 里用的就是这个）
set -u
umask 077
KEEP_DAYS=${KEEP_DAYS:-14}
BACKUP_HOUR=${BACKUP_HOUR:-4}
DB=${DB_NAME:-gforo}

say() { echo "$(date '+%F %T') $*"; }
latest() { ls -1 /backups 2>/dev/null | grep -E '^[0-9]{8}_[0-9]{6}$' | tail -1; }

once() {
  name=$(date +%Y%m%d_%H%M%S)
  previous=$(latest)
  part=/backups/.part-$name
  rm -rf /backups/.part-*
  mkdir -p "$part/data" || return 1

  # 先备份数据库再备份文件，这样数据库里提到的文件一定都在
  if ! mysqldump -h "${DB_HOST:-mysql}" -u "${DB_USER:-root}" --single-transaction --quick --routines --triggers --no-tablespaces --set-gtid-purged=OFF "$DB" > "$part/$DB.sql"; then
    say "数据库没有备份成功"; rm -rf "$part"; return 1
  fi
  tail -1 "$part/$DB.sql" | grep -q "Dump completed" || { say "数据库备份不完整"; rm -rf "$part"; return 1; }
  gzip "$part/$DB.sql" || { rm -rf "$part"; return 1; }

  # 点赞只在 Redis 里。它自己会存成 dump.rdb，有改动时最多隔一小时；换文件是一下子换好的，随时可以拷
  if [ -s /redis/dump.rdb ]; then
    cp -p /redis/dump.rdb "$part/redis.rdb" || { say "点赞没有备份成功"; rm -rf "$part"; return 1; }
  else
    say "Redis 还没有存过，这一份里没有点赞"
  fi

  # media 里是还没压好的图片和视频，不用备份
  (cd /data && find . -path ./media -prune -o -type d -print) | while IFS= read -r dir; do mkdir -p "$part/data/$dir"; done
  (cd /data && find . -path ./media -prune -o -type f ! -name '*.part' ! -name '*.tmp' -print) > "$part/files.txt"
  while IFS= read -r file; do
    old=/backups/$previous/data/$file
    if [ -n "$previous" ] && [ -f "$old" ] && [ ! "/data/$file" -nt "$old" ] && [ "$(stat -c %s "$old")" = "$(stat -c %s "/data/$file")" ] && ln "$old" "$part/data/$file" 2>/dev/null; then continue; fi
    # 刚好在这时被用户删掉的文件，跳过就行
    cp -p "/data/$file" "$part/data/$file" || { [ -e "/data/$file" ] && { say "这个文件没有备份成功：$file"; echo "$file" >> "$part/failed.txt"; }; }
  done < "$part/files.txt"
  rm -f "$part/files.txt"
  if [ -s "$part/failed.txt" ]; then rm -rf "$part"; return 1; fi

  mv "$part" "/backups/$name" || return 1
  say "备份好了：$name，数据库 $(du -h "/backups/$name/$DB.sql.gz" | cut -f1)，文件 $(find "/backups/$name/data" -type f | wc -l) 个"
  # 新的备份成功了，才删旧的
  find /backups -maxdepth 1 -type d -name '20*_*' -mtime +"$KEEP_DAYS" ! -name "$name" | while IFS= read -r old; do rm -rf "$old" && say "删掉了 $KEEP_DAYS 天前的 $(basename "$old")"; done
}

if [ "${1:-}" != daily ]; then once; exit $?; fi

trap 'exit 0' TERM INT
while true; do
  # 刚开机、或者错过了凌晨那次，就先补一份
  if [ -z "$(find /backups -maxdepth 1 -type d -name '20*_*' -mmin -1380)" ]; then
    once || { say "一小时后再试"; sleep 3600 & wait $!; continue; }
  fi
  now=$(date +%s)
  next=$(date -d "today $BACKUP_HOUR:00" +%s)
  [ "$next" -le "$now" ] && next=$(date -d "tomorrow $BACKUP_HOUR:00" +%s)
  sleep $((next - now)) & wait $!
  once || say "这次没有成功，一小时后再试"
done
