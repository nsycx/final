@echo off
setlocal
set BASE=%~dp0
cd /d "%BASE%"

if defined JAVA_HOME (
  set JAVAC=%JAVA_HOME%\bin\javac
) else (
  set JAVAC=javac
)

if exist out rmdir /s /q out
if exist test-out rmdir /s /q test-out
mkdir out
mkdir test-out

dir /b /s "src\main\java\*.java" > sources-main.txt
dir /b /s "src\test\java\*.java" > sources-test.txt

"%JAVAC%" --release 8 -Xlint:-options -encoding UTF-8 -d out @sources-main.txt
if errorlevel 1 goto fail
"%JAVAC%" --release 8 -Xlint:-options -encoding UTF-8 -cp out -d test-out @sources-test.txt
if errorlevel 1 goto fail

echo Build OK: out/ and test-out/
exit /b 0

:fail
echo Build FAILED
exit /b 1
