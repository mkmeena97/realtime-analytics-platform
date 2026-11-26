@echo off
rem Stops the public tunnel and the platform started by start-public.bat. Data is kept.
cd /d "%~dp0"
echo Stopping the Cloudflare tunnel...
taskkill /im cloudflared.exe /f >nul 2>&1
echo Stopping the platform...
set "PUBLIC_URL=https://stopped.invalid"
docker compose -f docker-compose.yml -f deploy/docker-compose.public.yml --profile app stop
echo.
echo Stopped. Your data is kept; run start-public.bat to publish again.
pause
