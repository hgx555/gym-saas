# ============================================================
# 启动前端（Vite，默认连真后端、关闭 mock）
#
#   .\scripts\start-frontend.ps1                # 前台启动（Ctrl+C 停止）
#   .\scripts\start-frontend.ps1 -Background    # 后台启动
#   .\scripts\start-frontend.ps1 -WithMock      # 用前端 mock（不连后端，仅看页面）
#   .\scripts\start-frontend.ps1 -CheckOnly     # 只检查环境
#
# 前置：后端已在 8080 运行（.\scripts\start-backend.ps1）。
# 打开 http://localhost:5173 ，账号 manager/reception/coach/member，密码 123456
# ============================================================
param(
    [switch]$Background,
    [switch]$WithMock,
    [switch]$CheckOnly,
    [int]$Port = 5173
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)
$frontend = Join-Path $root "frontend"

function Write-Step($t) { Write-Host "`n==> $t" -ForegroundColor Cyan }
function Write-Ok($t)   { Write-Host "    OK  $t" -ForegroundColor Green }
function Write-Bad($t)  { Write-Host "    !!  $t" -ForegroundColor Red }

Write-Host "健身房 SaaS 前端启动器" -ForegroundColor White
Write-Host "前端目录：$frontend"

Write-Step "检查 Node / npm"
$node = (Get-Command node -ErrorAction SilentlyContinue)
if (-not $node) { Write-Bad "没装 Node.js（需要 20+）"; exit 1 }
Write-Ok ("node " + (& cmd /c "node -v 2>&1"))
Write-Ok ("npm  " + (& cmd /c "npm -v 2>&1"))

Write-Step "检查依赖"
$nm = Join-Path $frontend "node_modules"
if (Test-Path $nm) {
    $cnt = (Get-ChildItem $nm -Directory -ErrorAction SilentlyContinue | Measure-Object).Count
    Write-Ok "node_modules 已存在（$cnt 个包目录）"
} else {
    Write-Bad "缺少 node_modules，开始安装（首次约 1 分钟）"
    if ($CheckOnly) { Write-Host "    去掉 -CheckOnly 会自动安装" -ForegroundColor Yellow; exit 1 }
    Push-Location $frontend
    try { & cmd /c "npm install --registry https://registry.npmmirror.com --no-audit --no-fund 2>&1" } finally { Pop-Location }
    if ($LASTEXITCODE -ne 0) { Write-Bad "npm install 失败"; exit 1 }
    Write-Ok "依赖安装完成"
}

Write-Step "检查后端（mock 模式下可跳过）"
$backendUp = [bool](Get-NetTCPConnection -LocalPort 8080 -State Listen -ErrorAction SilentlyContinue)
if ($WithMock) {
    Write-Host "    -WithMock：使用前端 mock 数据，不连后端" -ForegroundColor Yellow
} elseif ($backendUp) {
    Write-Ok "后端 8080 正在监听"
} else {
    Write-Bad "后端没起来，页面会一直报网络错误。先运行 .\scripts\start-backend.ps1"
    if ($CheckOnly) { exit 1 }
}

Write-Step "检查端口 $Port"
$busy = Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue
if ($busy) {
    $ownPid = $busy[0].OwningProcess
    $proc = Get-Process -Id $ownPid -ErrorAction SilentlyContinue
    Write-Host "    $Port 已被 PID=$ownPid（$($proc.ProcessName)）占用" -ForegroundColor Yellow
    if ($proc.ProcessName -match 'node') {
        Write-Host "    前端似乎已在运行：http://localhost:$Port" -ForegroundColor Yellow
        if (-not $CheckOnly) { Start-Process "http://localhost:$Port"; exit 0 }
    } else {
        Write-Bad "端口被别的程序占用，先停掉。"
        exit 1
    }
} else {
    Write-Ok "端口空闲"
}

if ($CheckOnly) {
    Write-Host "`n检查通过。去掉 -CheckOnly 即可启动。" -ForegroundColor Green
    exit 0
}

Write-Step "启动 Vite"
if ($WithMock) {
    $env:VITE_USE_MOCK = "true"
    Write-Host "    模式：前端 MOCK（页面上的数据是假的，只用于看界面）" -ForegroundColor Yellow
} else {
    $env:VITE_USE_MOCK = "false"
    Write-Ok "模式：真实后端（http://localhost:8080，/api 走 Vite 代理）"
}

if ($Background) {
    $log = Join-Path $frontend "vite-stdout.log"
    $errLog = Join-Path $frontend "vite-stderr.log"
    Start-Process -FilePath "cmd.exe" -ArgumentList "/c", "npx vite --host 127.0.0.1" `
        -WorkingDirectory $frontend -RedirectStandardOutput $log -RedirectStandardError $errLog -WindowStyle Hidden | Out-Null
    for ($i = 0; $i -lt 30; $i++) {
        Start-Sleep -Seconds 1
        if (Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue) { break }
    }
    if (Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue) {
        Write-Host "`n启动成功：http://localhost:$Port" -ForegroundColor Green
        Start-Process "http://localhost:$Port"
    } else {
        Write-Bad "没起来，看 $errLog"
        exit 1
    }
} else {
    Write-Host "    前台运行，Ctrl+C 停止`n" -ForegroundColor Yellow
    Push-Location $frontend
    try { & cmd /c "npx vite --host 127.0.0.1" } finally { Pop-Location }
}
