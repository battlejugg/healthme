#!/bin/sh
# 容器入口：
#   DB_INIT=1 → 初始化数据库（仅 http 服务设置；ws 进程经 chessRoomStore
#   惰性建表共享同一库文件，better-sqlite3 WAL + busy_timeout 保证并发安全）
#   然后 exec 真正的 CMD（cluster-master / ws-server）
set -e

if [ "$DB_INIT" = "1" ]; then
  DB_FILE="${DB_PATH:-/app/data/healthme.db}"
  # 文件存在不代表已初始化：ws 可能先惰性建表创建了只含 chess_rooms 的空库，
  # 以 users 表是否存在为准
  NEED_INIT=1
  if [ -f "$DB_FILE" ]; then
    CNT=$(node -e "const D=require('better-sqlite3');const d=new D(process.argv[1]);process.stdout.write(String(d.prepare(\"SELECT count(*) c FROM sqlite_master WHERE type='table' AND name='users'\").get().c))" "$DB_FILE" 2>/dev/null || echo 0)
    if [ "$CNT" != "0" ]; then NEED_INIT=0; fi
  fi
  if [ "$NEED_INIT" = "1" ]; then
    echo "[entrypoint] 执行数据库初始化：$DB_FILE"
    node src/database/init.js
  else
    echo "[entrypoint] 数据库已初始化，跳过"
  fi
fi

exec "$@"
