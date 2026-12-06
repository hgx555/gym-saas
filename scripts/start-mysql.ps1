# ============================================================
# MySQL 启停（ZIP 便携版，不需要管理员）
#
#   .\scripts\start-mysql.ps1              # 启动（已在运行则只报告状态）
#   .\scripts\start-mysql.ps1 -Stop        # 停止
#   .\scripts\start-mysql.ps1 -Install     # 注册为 Windows 服务（需要管理员）
#
# 录视频/联调前先跑一次启动；关掉黑窗口不会停库，但重启电脑后要重新启动。
# ============================================================
param(
    [switch]$Stop,
    [switch]$Install,
    [string]$MysqlHome = "C:\Users\Lenovo\mysql-8.0.28-winx64",
    [string]$DataDir = "C:\Users\Lenovo\mysql-data",
    [string]$Ini = "C:\Users\Lenovo\mysql-my.ini",
    [int]$Port = 3306
)

$ErrorActionPreference = "Stop"
$mysqld = Join-Path $MysqlHome "bin\mysqld.exe"
$mysql = Join-Path $MysqlHome "bin\mysql.exe"

if (-not (Test-Path $mysqld)) {
    Write-Host "找不到 $mysqld" -ForegroundColor Red
    Write-Host "请用 -MysqlHome 指定解压目录，或先按 docs/02-测试方案.md 第 3 节安装 MySQL 8.0。" -ForegroundColor Yellow
    exit 1
}
if (-not (Test-Path $Ini)) {
    Write-Host "找不到配置文件 $Ini" -ForegroundColor Red
    exit 1
}

function Test-Running {
    [bool](Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue)
}

if ($Stop) {
    $procs = Get-Process mysqld -ErrorAction SilentlyContinue
    if (-not $procs) { Write-Host "没有运行中的 mysqld。" -ForegroundColor Yellow; exit 0 }
    $procs | ForEach-Object { Write-Host "停止 mysqld PID=$($_.Id)" -ForegroundColor Cyan; Stop-Process -Id $_.Id -Force }
    Start-Sleep -Seconds 2
    if (Test-Running) { Write-Host "端口 $Port 仍在监听，可能还有别的实例。" -ForegroundColor Yellow }
    else { Write-Host "已停止。" -ForegroundColor Green }
    exit 0
}

if ($Install) {
    $admin = ([Security.Principal.WindowsPrincipal][Security.Principal.WindowsIdentity]::GetCurrent()).IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)
    if (-not $admin) {
        Write-Host "注册服务需要管理员权限：请右键「以管理员身份运行」PowerShell 后重试。" -ForegroundColor Red
        exit 1
    }
    & $mysqld --install MySQL80 --defaults-file=$Ini
    & net start MySQL80
    Write-Host "已注册为服务 MySQL80（开机自启）。以后用 net start/stop MySQL80 控制。" -ForegroundColor Green
    exit 0
}

if (Test-Running) {
    Write-Host "MySQL 已在 $Port 端口运行。" -ForegroundColor Green
} else {
    Write-Host "启动 mysqld ..." -ForegroundColor Cyan
    $log = Join-Path $DataDir "mysqld.out.log"
    $err = Join-Path $DataDir "mysqld.err.log"
    Start-Process -FilePath $mysqld -ArgumentList "--defaults-file=$Ini", "--console" `
        -RedirectStandardOutput $log -RedirectStandardError $err -WindowStyle Hidden | Out-Null
    $ok = $false
    for ($i = 0; $i -lt 30; $i++) {
        Start-Sleep -Seconds 1
        if (Test-Running) { $ok = $true; break }
    }
    if (-not $ok) {
        Write-Host "启动失败，看错误日志：" -ForegroundColor Red
        Get-Content $err -Tail 15 -ErrorAction SilentlyContinue
        exit 1
    }
    Write-Host "启动成功（$($i + 1) 秒）。" -ForegroundColor Green
}

# 状态一览（不自动登录：root 已设密码，避免把密码写进脚本）
Write-Host ""
Write-Host "连接方式：" -ForegroundColor Cyan
Write-Host "  命令行：`"$mysql`" --defaults-file=`"$Ini`" -uroot -p"
Write-Host "  图形端：MySQL Workbench → localhost:3306 / root / 你的密码"
Write-Host "  库名：gym（17 张表）；后端期望的密码写在 application-local.yml"
