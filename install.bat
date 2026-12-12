@echo off
setlocal
cd /d "%~dp0"
set "ADB=adb"
if exist "%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe" set "ADB=%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe"
if exist "%ANDROID_HOME%\platform-tools\adb.exe" set "ADB=%ANDROID_HOME%\platform-tools\adb.exe"
if defined ANDROID_SERIAL goto install
if not "%~1"=="" set "ANDROID_SERIAL=%~1"
:install
if not exist "app\build\outputs\apk\debug\app-debug.apk" call build.bat
if errorlevel 1 exit /b %errorlevel%
"%ADB%" install --no-streaming -r "app\build\outputs\apk\debug\app-debug.apk"
exit /b %errorlevel%
