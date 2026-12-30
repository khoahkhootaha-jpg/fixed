@echo off
rem FireCRM - Run the application (requires Java 17 or newer)
cd /d %~dp0

where java >nul 2>nul
if errorlevel 1 (
    echo [FireCRM] Java not found. Please install JDK 17+ and add java to PATH.
    pause
    exit /b 1
)

if not exist "target\FireCRM.jar" (
    echo [FireCRM] target\FireCRM.jar not found. Run build_exe.bat first.
    pause
    exit /b 1
)

title FireCRM
java -Dfile.encoding=UTF-8 -jar "target\FireCRM.jar"
if errorlevel 1 (
    echo.
    echo [FireCRM] The application exited with an error.
    pause
)
