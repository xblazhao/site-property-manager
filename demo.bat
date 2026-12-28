@echo off
chcp 65001 >nul
setlocal
cd /d "%~dp0"
title XXX物业管理系统 - 本机体验
echo.
echo   XXX物业管理系统  /  仅供本机试用
echo   本窗口只连接本机的 wuye_demo 数据库。请先按照「先看这里.html」建库。
echo.
where java.exe >nul 2>nul
if errorlevel 1 (
  echo 未找到 Java。请安装 JDK 21，关闭本窗口后再试。
  pause
  exit /b 1
)
if not exist target\wuye-management.jar (
  echo 缺少 target\wuye-management.jar。请完整解压运行包，源码请先构建。
  pause
  exit /b 1
)
if not exist web\index.html (
  echo 缺少 web\index.html。请完整解压运行包。
  pause
  exit /b 1
)
if not defined DEMO_MYSQL_PORT set "DEMO_MYSQL_PORT=3306"
set "DB_URL=jdbc:mysql://127.0.0.1:%DEMO_MYSQL_PORT%/wuye_demo?serverTimezone=Asia/Shanghai"
set "DB_USERNAME=wuye_demo_app"
set "APP_INITIALIZE_DEMO=true"
set "APP_COOKIE_SECURE=false"
set "APP_BIND_ADDRESS=127.0.0.1"
set "APP_BOOTSTRAP_ADMIN_PASSWORD="
powershell.exe -NoProfile -Command "$ErrorActionPreference='Stop'; $db=Read-Host '1/2 请输入数据库账号 wuye_demo_app 的密码' -AsSecureString; if (!$db.Length) { throw '未输入数据库密码' }; $env:DB_PASSWORD=[System.Net.NetworkCredential]::new('', $db).Password; $admin=Read-Host '2/2 首次启动请设置 manager 登录密码（15 至 128 位），以后启动直接按回车' -AsSecureString; if ($admin.Length) { if ($admin.Length -lt 15 -or $admin.Length -gt 128) { throw '管理员密码须为 15 至 128 位，请重新启动' }; $again=Read-Host '请再输入一遍 manager 登录密码' -AsSecureString; $env:APP_BOOTSTRAP_ADMIN_PASSWORD=[System.Net.NetworkCredential]::new('', $admin).Password; if ($env:APP_BOOTSTRAP_ADMIN_PASSWORD -cne [System.Net.NetworkCredential]::new('', $again).Password) { throw '两次输入不同，请重新启动' } }; Write-Host '正在启动。看到启动完成的日志后，请在浏览器打开 http://127.0.0.1:8080 并保持本窗口开启。'; java -jar target/wuye-management.jar 8080; exit $LASTEXITCODE"
if errorlevel 1 (
  echo 程序已停止。如遇错误，请查看「先看这里.html」的常见问题部分。
  pause
  exit /b 1
)
endlocal
