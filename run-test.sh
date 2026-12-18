#!/usr/bin/env bash
set -e
BASE="$(cd "$(dirname "$0")" && pwd)"
cd "$BASE"

if [ ! -f build.sh ]; then
  echo "找不到 build.sh"
  exit 1
fi
./build.sh >/dev/null

if [ -n "$JAVA_HOME" ] && [ -x "$JAVA_HOME/bin/java" ]; then
  JAVA="$JAVA_HOME/bin/java"
else
  JAVA=java
fi

"$JAVA" -Dfile.encoding=UTF-8 -cp "out:test-out" com.kkqxy.chatroom.ChatRoomSmokeTest
