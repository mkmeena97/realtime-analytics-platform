@echo off
rem ============================================================================
rem  Stops the local platform.
rem
rem    dev-stop.bat         stop services, frontend and Docker containers (data is kept)
rem    dev-stop.bat clean   also delete ALL local data: databases, Keycloak users, uploads
rem ============================================================================
setlocal EnableExtensions
cd /d "%~dp0"

echo.
echo === Analytics Platform: local stop ===
echo.

echo Stopping the services and the frontend...
for %%w in (analytics-gateway analytics-datasource analytics-query analytics-dashboard analytics-realtime analytics-alerts analytics-frontend) do (
    taskkill /FI "WINDOWTITLE eq %%w*" /T /F >nul 2>&1
)

if /i "%~1"=="clean" goto :clean

echo Stopping Docker containers (your data is kept)...
docker compose stop
echo.
echo Stopped. Start again with dev-start.bat
exit /b 0

:clean
echo.
echo This permanently deletes all local data: databases, Keycloak users and settings,
echo uploaded files, Kafka messages and Grafana data.
set /p "ANSWER=Type DELETE to confirm: "
if not "%ANSWER%"=="DELETE" (
    echo Cancelled. Stopping containers without deleting data...
    docker compose stop
    exit /b 0
)
docker compose down -v
if exist "services\datasource-service\storage" rmdir /s /q "services\datasource-service\storage"
if exist "storage" rmdir /s /q "storage"
if exist "%USERPROFILE%\.analytics-platform" rmdir /s /q "%USERPROFILE%\.analytics-platform"
echo.
echo All local data deleted. The next dev-start.bat starts from scratch.
exit /b 0
