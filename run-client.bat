@echo off
setlocal
set BASE=%~dp0
cd /d "%BASE%"

if defined JAVA_HOME (
  set JAVA=%JAVA_HOME%\bin\java
) else (
  set JAVA=java
)

if not exist out (
  echo Please run build.bat first.
  exit /b 1
)

rem Usage: run-client.bat [host] [port]
"%JAVA%" -cp out com.kkqxy.chatroom.client.ChatClient %*
