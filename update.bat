@echo off
setlocal
cd /d "%~dp0"

echo Updating client (main)...
git pull origin main
if errorlevel 1 (
    echo Failed to update main branch!
    pause
    exit /b 1
)

echo Done! Client is up to date.
pause
