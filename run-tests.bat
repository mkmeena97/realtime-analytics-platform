@echo off
rem ============================================================================
rem  Runs every automated test, the same checks as CI.
rem  Docker Desktop must be running: service tests start a real PostgreSQL in Docker.
rem
rem    run-tests.bat            all tests
rem    run-tests.bat services   service tests only
rem    run-tests.bat frontend   frontend tests only
rem ============================================================================
setlocal EnableExtensions EnableDelayedExpansion
cd /d "%~dp0"
set "RESULT=0"
set "WHAT=%~1"

if /i not "%WHAT%"=="frontend" (
    echo.
    echo === Service tests ===
    docker info >nul 2>&1
    if errorlevel 1 (
        echo Docker is not running. Start Docker Desktop: the service tests need it.
        exit /b 1
    )
    call "%~dp0scripts\windows\select-jdk25.cmd" || exit /b 1
    pushd services
    call mvn -B verify
    if errorlevel 1 set "RESULT=1"
    popd
)

if /i not "%WHAT%"=="services" (
    echo.
    echo === Frontend tests ===
    pushd frontend
    if not exist "node_modules" call npm.cmd ci
    call npx.cmd vitest run
    if errorlevel 1 set "RESULT=1"
    call npm.cmd run build
    if errorlevel 1 set "RESULT=1"
    popd
)

echo.
if "%RESULT%"=="0" (
    echo === All tests passed ===
) else (
    echo === Some tests FAILED: see the output above ===
)
exit /b %RESULT%
