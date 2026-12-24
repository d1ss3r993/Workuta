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
echo [WorkutaDLC] Building mod...
call "%~dp0gradlew.bat" build %*
set "EXIT_CODE=%ERRORLEVEL%"

echo.
if not "%EXIT_CODE%"=="0" (
    echo [WorkutaDLC] Build failed with exit code %EXIT_CODE%.
    if not "%WORKUTADLC_NO_PAUSE%"=="1" if not "%PULSE_NO_PAUSE%"=="1" pause
    exit /b %EXIT_CODE%
)

echo [WorkutaDLC] Build succeeded! Output JAR is in "%~dp0build\libs\WorkutaDLC.jar"
if not exist "%~dp0build\libs\WorkutaDLC.jar" goto :build_done

set "PRISM_MODS=%APPDATA%\PrismLauncher\instances\Fabulously.Optimized-v15.0.0-beta.5\minecraft\mods"
set "LUNAR_MODS=%USERPROFILE%\.lunarclient\profiles\26\mods\fabric-26.3"

call :deploy_jar "Prism" "%PRISM_MODS%" "Fabulously\.Optimized|PrismLauncher"
call :deploy_jar "Lunar" "%LUNAR_MODS%" "\.lunarclient|moonsworth"

:build_done
if not "%WORKUTADLC_NO_PAUSE%"=="1" if not "%PULSE_NO_PAUSE%"=="1" pause
exit /b 0

:deploy_jar
set "TARGET_NAME=%~1"
set "TARGET_DIR=%~2"
set "PROC_REGEX=%~3"

if not exist "%TARGET_DIR%" (
    echo [WorkutaDLC] WARN: %TARGET_NAME% mods directory not found: "%TARGET_DIR%"
    goto :eof
)

powershell -NoProfile -Command "$mc = Get-CimInstance Win32_Process -Filter \"Name='javaw.exe' OR Name='java.exe'\" | Where-Object { $_.CommandLine -match '%PROC_REGEX%' }; if ($mc) { exit 2 }" >nul 2>&1
if "%ERRORLEVEL%"=="2" (
    echo [WorkutaDLC] WARN: %TARGET_NAME% Minecraft is running! Skipping copy to prevent ZipException crash. Close Minecraft and re-run build.bat.
    goto :eof
)

if exist "%TARGET_DIR%\pulse-1.0.0.jar" del /F /Q "%TARGET_DIR%\pulse-1.0.0.jar" >nul 2>&1
copy /Y "%~dp0build\libs\WorkutaDLC.jar" "%TARGET_DIR%\WorkutaDLC.jar.tmp" >nul
if errorlevel 1 (
    del /F /Q "%TARGET_DIR%\WorkutaDLC.jar.tmp" >nul 2>&1
    echo [WorkutaDLC] WARN: Could not copy WorkutaDLC.jar to %TARGET_NAME% mods ^(close Minecraft if running^).
    goto :eof
)
move /Y "%TARGET_DIR%\WorkutaDLC.jar.tmp" "%TARGET_DIR%\WorkutaDLC.jar" >nul
if errorlevel 1 (
    del /F /Q "%TARGET_DIR%\WorkutaDLC.jar.tmp" >nul 2>&1
    echo [WorkutaDLC] WARN: Could not replace WorkutaDLC.jar in %TARGET_NAME% mods ^(close Minecraft if running^).
) else (
    echo [WorkutaDLC] Deployed %TARGET_NAME% WorkutaDLC.jar -^> "%TARGET_DIR%\WorkutaDLC.jar"
)
goto :eof
