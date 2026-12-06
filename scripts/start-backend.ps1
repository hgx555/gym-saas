# ============================================================
# 启动后端（自动找 JDK 21，默认用 mock 时钟 = 演示口径）
#
#   .\scripts\start-backend.ps1                 # 前台启动（Ctrl+C 停止，能看日志）
#   .\scripts\start-backend.ps1 -Background     # 后台启动（不占窗口）
#   .\scripts\start-backend.ps1 -CheckOnly      # 只做环境检查，不启动
#   .\scripts\start-backend.ps1 -RealClock      # 用真实时间（不复现 2026-12-01 的数字）
#   .\scripts\start-backend.ps1 -SkipBuild      # 不重新编译，直接跑现有 jar
#
# 前置：MySQL 已启动（.\scripts\start-mysql.ps1），database gym 已建好。
# ============================================================
param(
    [switch]$Background,
    [switch]$CheckOnly,
    [switch]$RealClock,
    [switch]$SkipBuild,
    [string]$JavaHome = "",
    [int]$Port = 8080
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)
$backend = Join-Path $root "backend"
$jar = Join-Path $backend "target\gym-backend-0.1.0-SNAPSHOT.jar"

function Write-Step($t) { Write-Host "`n==> $t" -ForegroundColor Cyan }
function Write-Ok($t)   { Write-Host "    OK  $t" -ForegroundColor Green }
function Write-Bad($t)  { Write-Host "    !!  $t" -ForegroundColor Red }

Write-Host "健身房 SaaS 后端启动器" -ForegroundColor White
Write-Host "仓库：$root"

# ---------- 1. 找 JDK 21 ----------
Write-Step "检查 JDK（项目要求 21，PATH 里是 17 不行）"
$candidates = @()
if ($JavaHome) { $candidates += (Join-Path $JavaHome "bin\java.exe") }
if ($env:JAVA_HOME) { $candidates += (Join-Path $env:JAVA_HOME "bin\java.exe") }
$candidates += @(
    "C:\Tools\jdk21.0.12_12\bin\java.exe",
    "C:\Program Files\Java\jdk-21\bin\java.exe",
    "C:\Program Files\Eclipse Adoptium\jdk-21*\bin\java.exe"
)
$java = $null
foreach ($c in $candidates) {
    $hit = Get-ChildItem $c -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($hit) {
        # java -version 往 stderr 写；走 cmd 合并输出，避免 PS 5.1 把 stderr 当成终止性错误
        $ver = & cmd.exe /c "`"$($hit.FullName)`" -version 2>&1"
        if (($ver | Out-String) -match 'version "21') { $java = $hit.FullName; break }
    }
}
if (-not $java) {
    Write-Bad "没找到 JDK 21。装一个或加 -JavaHome 参数指定。"
    exit 1
}
Write-Ok "java = $java"
$env:JAVA_HOME = Split-Path -Parent (Split-Path -Parent $java)

# ---------- 2. 检查 MySQL ----------
Write-Step "检查 MySQL（3306）"
$mysqlUp = [bool](Get-NetTCPConnection -LocalPort 3306 -State Listen -ErrorAction SilentlyContinue)
if ($mysqlUp) {
    Write-Ok "3306 正在监听"
} else {
    Write-Bad "MySQL 没启动。先运行：.\scripts\start-mysql.ps1"
    if ($CheckOnly) { exit 1 }
    Write-Host "    尝试自动启动..." -ForegroundColor Yellow
    $starter = Join-Path $root "scripts\start-mysql.ps1"
    if (Test-Path $starter) { & powershell -ExecutionPolicy Bypass -File $starter | Out-Null }
    Start-Sleep -Seconds 3
    $mysqlUp = [bool](Get-NetTCPConnection -LocalPort 3306 -State Listen -ErrorAction SilentlyContinue)
    if (-not $mysqlUp) { Write-Bad "仍然没起来，先手动解决 MySQL 再跑本脚本。"; exit 1 }
    Write-Ok "已启动"
}

# ---------- 3. 检查配置 ----------
Write-Step "检查 application-local.yml（MySQL 密码 / 华为云 AK/SK）"
$local = Join-Path $backend "src\main\resources\application-local.yml"
if (-not (Test-Path $local)) {
    Write-Bad "缺少 application-local.yml（从 .example 复制一份并填 MySQL 密码）"
    if ($CheckOnly) { exit 1 }
} else {
    $raw = Get-Content $local -Raw -Encoding UTF8
    if ($raw -match 'password:\s*"[^"]+"') { Write-Ok "MySQL 密码已填" } else { Write-Bad "MySQL 密码没填" }
    if ($raw -match 'ak:\s*"[^"]{8,}"' -and $raw -match 'sk:\s*"[^"]{8,}"' -and $raw -match 'project-id:\s*"[^"]{8,}"') {
        Write-Ok "华为云 AK/SK + project-id 已填（提成/提醒可演示）"
    } else {
        Write-Host "    --  华为云凭证未填：提成与提醒会返回 50002（其余功能正常）" -ForegroundColor Yellow
    }
    if ($raw -match 'bucket:\s*"[^"]+"') { Write-Ok "OBS 桶已填" } else { Write-Host "    --  OBS 桶未填（附件走本地存储 + 签名，功能可用）" -ForegroundColor Yellow }
}

# ---------- 4. 端口占用 ----------
Write-Step "检查端口 $Port"
$busy = Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue
if ($busy) {
    $pid8080 = $busy[0].OwningProcess
    $proc = Get-Process -Id $pid8080 -ErrorAction SilentlyContinue
    Write-Host "    $Port 已被 PID=$pid8080（$($proc.ProcessName)）占用" -ForegroundColor Yellow
    if ($proc.ProcessName -match 'java') {
        Write-Host "    看起来后端已在运行，直接用即可：curl http://localhost:$Port/api/health" -ForegroundColor Yellow
        if (-not $CheckOnly) { exit 0 }
    } else {
        Write-Bad "端口被别的程序占用，先停掉它。"
        exit 1
    }
} else {
    Write-Ok "端口空闲"
}

# ---------- 5. 构建 ----------
Write-Step "构建后端"
if ($CheckOnly) {
    # -CheckOnly 只做环境检查，不构建。
    # 重要：后端在运行时 jar 被占用，此时构建会把 jar 换成"瘦 jar"
    # （repackage 重命名失败），下次启动就会报「没有主清单属性」。
    if (Test-Path $jar) { Write-Ok ("jar 已存在（{0:N1} MB）" -f ((Get-Item $jar).Length / 1MB)) }
    else { Write-Bad "还没有 jar，去掉 -CheckOnly 会自动构建" }
} elseif ($SkipBuild -and (Test-Path $jar)) {
    Write-Ok "跳过构建（-SkipBuild），使用现有 jar"
} else {
    Push-Location $backend
    try {
        $out = & cmd /c "mvn -B --no-transfer-progress -q package 2>&1"
        if ($LASTEXITCODE -ne 0) {
            Write-Bad "构建失败，最后几行："
            $out | Select-Object -Last 20
            Write-Host "    若提示 Unable to rename *.jar：后端还在运行、jar 被占用，先停掉再构建。" -ForegroundColor Yellow
            exit 1
        }
        Write-Ok "BUILD SUCCESS"
    } finally { Pop-Location }
}
if (-not $CheckOnly) {
    if (-not (Test-Path $jar)) { Write-Bad "找不到 $jar"; exit 1 }
    $sizeMB = [math]::Round((Get-Item $jar).Length / 1MB, 1)
    if ($sizeMB -lt 5) {
        Write-Bad ("jar 只有 {0} MB —— 这是瘦 jar（可执行 jar 应约 50 MB）。先停掉后端再构建。" -f $sizeMB)
        exit 1
    }
    Write-Ok ("jar = {0:N1} MB" -f $sizeMB)
}

if ($CheckOnly) {
    Write-Host "`n检查通过。去掉 -CheckOnly 即可启动。" -ForegroundColor Green
    exit 0
}

# ---------- 6. 启动 ----------
$clockArgs = if ($RealClock) {
    @("--gym.clock.mode=real")
} else {
    @("--gym.clock.mode=mock", "--gym.clock.fixed-datetime=2026-12-01T09:00:00")
}
$argList = @("-jar", $jar) + $clockArgs

Write-Step "启动后端"
if ($RealClock) {
    Write-Host "    时钟模式：REAL（真实时间，无法复现 2026-12-01 的验收数字）" -ForegroundColor Yellow
} else {
    Write-Ok "时钟模式：MOCK / 2026-12-01 09:00:00（演示口径）"
}

if ($Background) {
    $log = Join-Path $backend "target\backend-stdout.log"
    $errLog = Join-Path $backend "target\backend-stderr.log"
    Start-Process -FilePath $java -ArgumentList $argList -WorkingDirectory $backend `
        -RedirectStandardOutput $log -RedirectStandardError $errLog -WindowStyle Hidden | Out-Null
    Write-Host "    后台启动，日志：$log" -ForegroundColor Yellow
} else {
    Write-Host "    前台运行，Ctrl+C 停止`n" -ForegroundColor Yellow
    Push-Location $backend
    try { & $java @argList } finally { Pop-Location }
    exit 0
}

# ---------- 7. 等健康检查 ----------
for ($i = 0; $i -lt 45; $i++) {
    Start-Sleep -Seconds 2
    try {
        $r = curl.exe -s --max-time 3 "http://localhost:$Port/api/health" 2>$null
        if ($r -match '"UP"') {
            Write-Host "`n启动成功：$r" -ForegroundColor Green
            Write-Host "自检：curl.exe -s http://localhost:$Port/api/system/db-check" -ForegroundColor Cyan
            exit 0
        }
    } catch {}
}
Write-Bad "90 秒内没等到健康检查，看 target\backend-stderr.log"
exit 1
