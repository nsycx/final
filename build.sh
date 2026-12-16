#!/usr/bin/env bash
set -e
BASE="$(cd "$(dirname "$0")" && pwd)"
cd "$BASE"

if [ -n "$JAVA_HOME" ] && [ -x "$JAVA_HOME/bin/javac" ]; then
  JAVAC="$JAVA_HOME/bin/javac"
else
  JAVAC=javac
fi

mkdir -p out test-out
if [ -d out ]; then find out -type f -delete; fi
if [ -d test-out ]; then find test-out -type f -delete; fi

find src/main/java -name '*.java' -print > /tmp/chatroom-main-sources.txt
find src/test/java -name '*.java' -print > /tmp/chatroom-test-sources.txt

"$JAVAC" --release 8 -Xlint:-options -encoding UTF-8 -d out @/tmp/chatroom-main-sources.txt
"$JAVAC" --release 8 -Xlint:-options -encoding UTF-8 -cp out -d test-out @/tmp/chatroom-test-sources.txt

echo "编译完成：out/ (主程序), test-out/ (自测)"
