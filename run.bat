@echo off
setlocal EnableExtensions
chcp 65001 >nul
cd /d "%~dp0"

set "JDK25="
if exist "C:\Users\D1sser\.jdks\jdk-25.0.5.1+2\bin\java.exe" (
    set "JDK25=C:\Users\D1sser\.jdks\jdk-25.0.5.1+2"
)

if not defined JDK25 (
    for /d %%D in ("%USERPROFILE%\.jdks\*25*") do (
        if exist "%%~fD\bin\java.exe" set "JDK25=%%~fD"
    )
)
if not defined JDK25 (
    for /d %%D in ("%ProgramFiles%\Java\*25*" "%ProgramFiles%\Eclipse Adoptium\*25*") do (
        if exist "%%~fD\bin\java.exe" set "JDK25=%%~fD"
    )
)
if not defined JDK25 if defined JAVA_HOME (
    if exist "%JAVA_HOME%\bin\java.exe" set "JDK25=%JAVA_HOME%"
)

if not defined JDK25 (
    echo [WorkutaDLC] JDK 25 not found. Please install JDK 25 or set JAVA_HOME.
    if not "%WORKUTADLC_NO_PAUSE%"=="1" if not "%PULSE_NO_PAUSE%"=="1" pause
    exit /b 1
)

set "JAVA_HOME=%JDK25%"
set "PATH=%JAVA_HOME%\bin;%PATH%"

echo [WorkutaDLC] Using JDK: %JAVA_HOME%
echo [WorkutaDLC] Launching Minecraft 26.3 client...
call "%~dp0gradlew.bat" runClient %*
set "EXIT_CODE=%ERRORLEVEL%"

if not "%EXIT_CODE%"=="0" (
    echo.
    echo [WorkutaDLC] Client exited with code %EXIT_CODE%.
    if not "%WORKUTADLC_NO_PAUSE%"=="1" if not "%PULSE_NO_PAUSE%"=="1" pause
)

exit /b %EXIT_CODE%
