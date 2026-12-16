@echo off
setlocal
set BASE=%~dp0
cd /d "%BASE%"

call build.bat
if errorlevel 1 exit /b 1

if defined JAVA_HOME (
  set JAVA=%JAVA_HOME%\bin\java
) else (
  set JAVA=java
)

"%JAVA%" -cp "out;test-out" com.kkqxy.chatroom.ChatRoomSmokeTest
