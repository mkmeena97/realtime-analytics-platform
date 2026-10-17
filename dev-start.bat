@echo off
rem ============================================================================
rem  Starts the whole platform for local development on Windows.
rem
rem    dev-start.bat           build the services, then start everything
rem    dev-start.bat nobuild   skip the Maven build (faster when Java code is unchanged)
rem
rem  Each service opens in its own window. Stop everything with dev-stop.bat.
rem ============================================================================
setlocal EnableExtensions EnableDelayedExpansion
cd /d "%~dp0"
set "ROOT=%~dp0"
set "BUILD=1"
if /i "%~1"=="nobuild" set "BUILD=0"

echo.
echo === Analytics Platform: local start ===
echo.

rem ---------- 1. Prerequisites ----------
echo [1/6] Checking prerequisites...
call :require docker "Docker Desktop" || goto :fail
call :require mvn "Maven 3.9+" || goto :fail
call :require node "Node.js 22.12+" || goto :fail
call :require curl.exe "curl, included in Windows 10 and later," || goto :fail

docker info >nul 2>&1
if errorlevel 1 (
    echo   Docker is installed but not running. Start Docker Desktop and try again.
    goto :fail
)

call "%ROOT%scripts\windows\select-jdk25.cmd" || goto :fail

for /f "tokens=1 delims=." %%v in ('node -v') do set "NODE_MAJOR=%%v"
set "NODE_MAJOR=!NODE_MAJOR:v=!"
if !NODE_MAJOR! LSS 22 (
    echo   Node.js 22.12 or newer is required. Run "nvm use 22" or install it, then try again.
    goto :fail
)

if not exist ".env" (
    copy ".env.example" ".env" >nul
    echo   Created .env from .env.example. Open .env, replace every change-me value, then run this again.
    goto :fail
)
set "MISSING_KEYS="
for /f "tokens=1 delims==" %%k in ('findstr /r /b "[A-Z]" ".env.example"') do (
    findstr /r /b /c:"%%k=" ".env" >nul || set "MISSING_KEYS=!MISSING_KEYS! %%k"
)
if defined MISSING_KEYS (
    echo   .env is missing settings added since you created it:!MISSING_KEYS!
    echo   Copy those lines from .env.example into .env, give them values, then run this again.
    goto :fail
)
findstr /c:"change-me" ".env" >nul
if not errorlevel 1 (
    echo   .env still contains change-me values. Replace them all, then run this again.
    goto :fail
)

call :port_free 8065 "API Gateway" || goto :fail
call :port_free 8066 "Data Source Service" || goto :fail
call :port_free 8067 "Analytics Service" || goto :fail
call :port_free 8068 "Dashboard Service" || goto :fail
call :port_free 8069 "Realtime Service" || goto :fail
call :port_free 5050 "Alert Service" || goto :fail
call :port_free 5173 "Frontend" || goto :fail
echo   OK

rem ---------- 2. Infrastructure ----------
echo [2/6] Starting PostgreSQL, Redis, Kafka, Keycloak and Grafana...
docker compose up -d
if errorlevel 1 goto :fail

echo [3/6] Waiting for Keycloak (about a minute on the first start)...
set /a TRIES=0
:wait_keycloak
set "KC="
for /f "delims=" %%s in ('docker inspect --format "{{.State.Health.Status}}" analytics-platform-keycloak-1 2^>nul') do set "KC=%%s"
if "!KC!"=="healthy" goto :keycloak_ready
set /a TRIES+=1
if !TRIES! GEQ 60 (
    echo   Keycloak did not become healthy in 5 minutes. See: docker compose logs keycloak --tail 50
    goto :fail
)
timeout /t 5 /nobreak >nul
goto :wait_keycloak
:keycloak_ready
echo   Keycloak is ready

rem ---------- 3. Build ----------
if "%BUILD%"=="1" (
    echo [4/6] Building the services...
    pushd services
    call mvn -q -B install -DskipTests
    if errorlevel 1 (
        popd
        echo   The build failed. See the errors above.
        goto :fail
    )
    popd
) else (
    echo [4/6] Skipping the build
)

if not exist "frontend\node_modules" (
    echo   Installing frontend packages...
    pushd frontend
    call npm.cmd ci
    if errorlevel 1 (
        popd
        goto :fail
    )
    popd
)

rem ---------- 4. Services and frontend, each in its own window ----------
echo [5/6] Starting the services and the frontend...
start "analytics-gateway" cmd /k "title analytics-gateway && cd /d "%ROOT%services" && mvn -pl api-gateway spring-boot:run"
start "analytics-datasource" cmd /k "title analytics-datasource && cd /d "%ROOT%services" && mvn -pl datasource-service spring-boot:run"
start "analytics-query" cmd /k "title analytics-query && cd /d "%ROOT%services" && mvn -pl analytics-service spring-boot:run"
start "analytics-dashboard" cmd /k "title analytics-dashboard && cd /d "%ROOT%services" && mvn -pl dashboard-service spring-boot:run"
start "analytics-realtime" cmd /k "title analytics-realtime && cd /d "%ROOT%services" && mvn -pl realtime-service spring-boot:run"
start "analytics-alerts" cmd /k "title analytics-alerts && cd /d "%ROOT%services" && mvn -pl alert-service spring-boot:run"
start "analytics-frontend" cmd /k "title analytics-frontend && cd /d "%ROOT%frontend" && npm.cmd run dev"

echo [6/6] Waiting for everything to respond...
call :wait_http "http://localhost:9065/actuator/health" "API Gateway" || goto :fail
call :wait_http "http://localhost:9066/actuator/health" "Data Source Service" || goto :fail
call :wait_http "http://localhost:9067/actuator/health" "Analytics Service" || goto :fail
call :wait_http "http://localhost:9068/actuator/health" "Dashboard Service" || goto :fail
call :wait_http "http://localhost:9069/actuator/health" "Realtime Service" || goto :fail
call :wait_http "http://localhost:6050/actuator/health" "Alert Service" || goto :fail
call :wait_http "http://localhost:5173" "Frontend" || goto :fail

echo.
echo === Everything is running ===
echo   App:             http://localhost:5173
echo   Keycloak admin:  http://localhost:8180/admin
echo   Grafana:         http://localhost:3001
echo   Email inbox:     http://localhost:8025
echo.
echo   Stop everything with dev-stop.bat
echo.
start "" "http://localhost:5173"
exit /b 0

rem ============================== helpers =====================================

:require
rem Messages are printed outside ( ) blocks, so text containing brackets cannot break them.
where %1 >nul 2>&1 && exit /b 0
echo   %~2 is not installed or not on PATH.
exit /b 1

:port_free
set "PORT_PID="
for /f "tokens=5" %%p in ('netstat -ano ^| findstr /r /c:":%~1 .*LISTENING"') do set "PORT_PID=%%p"
if not defined PORT_PID exit /b 0
set "PORT_PROGRAM=an unknown program"
for /f "tokens=1" %%n in ('tasklist /FI "PID eq !PORT_PID!" /NH 2^>nul') do set "PORT_PROGRAM=%%n"
echo   Port %~1, needed by the %~2, is already used by !PORT_PROGRAM! - process !PORT_PID!.
echo   It is probably a copy you started earlier from IntelliJ or a terminal. Stop that copy,
echo   or end the process with:  taskkill /PID !PORT_PID! /F
exit /b 1

:wait_http
set /a LEFT=60
:wait_http_loop
set "CODE="
for /f %%c in ('curl.exe -s -o nul -w "%%{http_code}" "%~1" 2^>nul') do set "CODE=%%c"
if "!CODE!"=="200" (
    echo   %~2 is up
    exit /b 0
)
set /a LEFT-=1
if !LEFT! LEQ 0 (
    echo   %~2 did not respond in 5 minutes. Check its window for errors.
    exit /b 1
)
timeout /t 5 /nobreak >nul
goto :wait_http_loop

:fail
echo.
echo Start-up stopped. Fix the problem above and run dev-start.bat again.
exit /b 1
