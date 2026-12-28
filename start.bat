@echo off
chcp 65001 >nul
setlocal
cd /d "%~dp0"
call mvnw.cmd clean verify
if errorlevel 1 goto :error
call npm.cmd --prefix ruoyi-ui ci --no-audit --no-fund
if errorlevel 1 goto :error
call npm.cmd --prefix ruoyi-ui test
if errorlevel 1 goto :error
call npm.cmd --prefix ruoyi-ui run build:prod
if errorlevel 1 goto :error
call run.bat
exit /b %errorlevel%
:error
echo 构建失败。请检查 JDK 17+、Node.js、网络和上方错误。
pause
exit /b 1
