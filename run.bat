@echo off
chcp 65001 >nul
setlocal
cd /d "%~dp0"
if not exist ruoyi-admin\target\ruoyi-admin.jar goto :missing
if not exist ruoyi-ui\dist\index.html goto :missing
set "WUYE_UI_DIR=%~dp0ruoyi-ui\dist"
if not defined PORT set "PORT=8080"
java -jar ruoyi-admin\target\ruoyi-admin.jar
if errorlevel 1 pause
exit /b %errorlevel%
:missing
echo 缺少后端 JAR 或前端 dist。请先运行 start.bat 或完整解压运行包。
pause
exit /b 1
