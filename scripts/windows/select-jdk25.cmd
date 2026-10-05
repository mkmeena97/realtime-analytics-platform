@echo off
rem ============================================================================
rem  Makes sure Maven runs on JDK 25. Called by dev-start.bat and run-tests.bat.
rem
rem  If Maven already uses JDK 25, nothing changes. Otherwise this looks for an
rem  installed JDK 25, including the ones IntelliJ downloads to %USERPROFILE%\.jdks,
rem  and sets JAVA_HOME and PATH for the calling script and the windows it opens.
rem  System-wide settings are not changed.
rem
rem  The caller must use: setlocal EnableDelayedExpansion
rem  Exit code 0 when JDK 25 is ready, 1 when none was found.
rem ============================================================================

set "MVN_JAVA="
for /f "tokens=3" %%v in ('mvn -v 2^>nul ^| findstr /b /c:"Java version"') do set "MVN_JAVA=%%v"
echo !MVN_JAVA!| findstr /b "25" >nul && exit /b 0

set "FOUND_JDK="
for /d %%d in ("%USERPROFILE%\.jdks\*" "%ProgramFiles%\Java\*" "%ProgramFiles%\Eclipse Adoptium\*" "%ProgramFiles%\Microsoft\*" "%ProgramFiles%\Zulu\*" "%ProgramFiles%\Amazon Corretto\*" "%ProgramFiles%\BellSoft\*") do call :try_jdk "%%~d"

if defined FOUND_JDK goto :found
echo   JDK 25 was not found. Maven currently runs on Java !MVN_JAVA!
echo   Install JDK 25, for example Eclipse Temurin 25 from adoptium.net, then run this again.
exit /b 1

:found
set "JAVA_HOME=!FOUND_JDK!"
set "PATH=!FOUND_JDK!\bin;!PATH!"
echo   Using JDK 25 from !FOUND_JDK!
exit /b 0

:try_jdk
if defined FOUND_JDK exit /b 0
if not exist "%~1\bin\java.exe" exit /b 0
"%~1\bin\java.exe" -version 2>&1 | findstr /r /c:"version .25" >nul || exit /b 0
set "FOUND_JDK=%~1"
exit /b 0
