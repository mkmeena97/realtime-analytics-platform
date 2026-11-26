@echo off
rem ============================================================================
rem  Publishes the platform from this computer at a public https address,
rem  through a free Cloudflare quick tunnel (no account, router or firewall changes).
rem
rem    start-public.bat     start (the address changes every time)
rem    stop-public.bat      stop
rem
rem  Runs everything in Docker; stop dev-start.bat windows first (dev-stop.bat).
rem ============================================================================
cd /d "%~dp0"
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\windows\start-public.ps1"
if errorlevel 1 (
    echo.
    pause
    exit /b 1
)
pause
