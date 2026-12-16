#!/usr/bin/env bash
set -e
BASE="$(cd "$(dirname "$0")" && pwd)"
cd "$BASE"

if [ -n "$JAVA_HOME" ] && [ -x "$JAVA_HOME/bin/java" ]; then
  JAVA="$JAVA_HOME/bin/java"
else
  JAVA=java
fi

if [ ! -d out ]; then
  echo "尚未编译，请先执行 ./build.sh"
  exit 1
fi

# 用法: ./run-client.sh [服务端IP] [端口]
exec "$JAVA" -Dfile.encoding=UTF-8 -cp out com.kkqxy.chatroom.client.ChatClient "$@"
