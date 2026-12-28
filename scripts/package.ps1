#requires -Version 7.0
param(
    [string] $Screenshots = '',
    [switch] $SkipBuild
)
$ErrorActionPreference = 'Stop'
Set-Location -LiteralPath (Split-Path $PSScriptRoot -Parent)
if (!$SkipBuild) {
    .\mvnw.cmd clean verify
    if ($LASTEXITCODE -ne 0) { throw '后端构建失败' }
    npm.cmd --prefix ruoyi-ui ci --no-fund --no-audit
    if ($LASTEXITCODE -ne 0) { throw '前端安装失败' }
    npm.cmd --prefix ruoyi-ui test
    if ($LASTEXITCODE -ne 0) { throw '前端测试失败' }
    npm.cmd --prefix ruoyi-ui run build:prod
    if ($LASTEXITCODE -ne 0) { throw '前端构建失败' }
}
$version = (Get-Content -Raw -LiteralPath ruoyi-ui/package.json | ConvertFrom-Json).version
$root = (Resolve-Path -LiteralPath .).Path
$dest = New-Item -ItemType Directory -Path out -Force
$archiveName = "XXX-property-ruoyi-$version.zip"
$zip = Join-Path $dest.FullName $archiveName
$guide = Join-Path $dest.FullName "若依版-$version-先看这里.html"
$body = Join-Path $dest.FullName "guide-body-$version.html"
(ConvertFrom-Markdown -Path docs/新手部署指南.md).Html | Set-Content -LiteralPath $body -Encoding utf8
node scripts/create-guide.cjs $body $guide $Screenshots
if ($LASTEXITCODE -ne 0) { throw '安装指南生成失败' }
Remove-Item -LiteralPath $body
$files = @(
    'ruoyi-admin/target/ruoyi-admin.jar', 'README.md', 'RELEASE.md', 'LICENSE-RuoYi',
    'demo.bat', 'run.bat', 'config/application.properties.example', 'ruoyi-ui/LICENSE',
    'docs/企业使用评审.md', 'docs/新手部署指南.md', 'docs/若依架构与中间件.md', 'src/test/README.md',
    'deploy/app.env.example', 'deploy/compose.yaml', 'deploy/nginx.conf.example', 'deploy/wuye.service'
)
$dist = (Resolve-Path -LiteralPath ruoyi-ui/dist).Path
if (!(Test-Path -LiteralPath "$dist/index.html")) { throw '缺少前端构建产物' }
$files += Get-ChildItem -LiteralPath $dist -Recurse -File | ForEach-Object {
    $name = [System.IO.Path]::GetRelativePath($root,$_.FullName).Replace('\','/')
    if ($name -notmatch '^ruoyi-ui/dist/(index\.html|mark\.svg|assets/[a-zA-Z0-9_-]+\.(js|css)|vendor/fontawesome/(LICENSE\.txt|css/[a-z.-]+\.css|webfonts/[a-z0-9-]+\.woff2))$') {
        throw "前端构建目录含有未列入发布清单的文件 $name"
    }
    $name
}
$tmp = Join-Path $dest.FullName ([guid]::NewGuid().ToString('N') + '.zip')
$archive = [System.IO.Compression.ZipFile]::Open($tmp,'Create')
try {
    foreach ($entry in $files) {
        [void][System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($archive,(Resolve-Path -LiteralPath $entry).Path,$entry)
    }
    [void][System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($archive,$guide,'先看这里.html')
} finally { $archive.Dispose() }
[System.IO.File]::Move($tmp, $zip, $true)
Get-FileHash -LiteralPath $zip -Algorithm SHA256 | Format-List
