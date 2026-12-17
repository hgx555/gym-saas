# ============================================================
# 一键建库：依次执行 schema.sql / seed.sql / demo_fixtures.sql
#
# 为什么需要这个脚本：
#   1) Windows PowerShell 5.1 **不支持** `mysql -uroot -p < db\schema.sql` 这种输入重定向
#      （报错：「<」运算符是为将来使用而保留的）；
#   2) PS 5.1 用 `Get-Content | mysql` 管道会把 UTF-8 的中文注释传成乱码，
#      导致 COMMENT 出现乱码 —— 本脚本内部走 cmd 的字节级重定向，不经过 PowerShell 编码转换。
#
# 用法（在仓库根目录或任意位置）：
#   powershell -ExecutionPolicy Bypass -File scripts\init-db.ps1
#   powershell -ExecutionPolicy Bypass -File scripts\init-db.ps1 -Password 你的密码
#   powershell -ExecutionPolicy Bypass -File scripts\init-db.ps1 -MysqlHome "C:\Tools\mysql-8.0.40-winx64"
#
# 只建第一批数据（不灌演示用的拒绝场景）：
#   ... -SkipFixtures
# ============================================================
param(
    [string]$User = "root",
    [string]$Password,
    [string]$MysqlHome,
    [switch]$SkipFixtures
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)
Write-Host "仓库根目录：$root" -ForegroundColor Cyan

# ---------- 1. 找 mysql.exe ----------
function Find-MysqlExe {
    param([string]$Hint)
    if ($Hint) {
        foreach ($candidate in @(
            (Join-Path $Hint "bin\mysql.exe"),
            (Join-Path $Hint "mysql.exe"))) {
            if (Test-Path $candidate) { return (Resolve-Path $candidate).Path }
        }
    }
    $cmd = Get-Command mysql.exe -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    foreach ($dir in @(
        "C:\Program Files\MySQL\MySQL Server 8.0\bin",
        "C:\Program Files\MySQL\MySQL Server 8.4\bin",
        "C:\Program Files (x86)\MySQL\MySQL Server 8.0\bin",
        "C:\Tools\mysql-8.0*\bin",
        "D:\Tools\mysql-8.0*\bin")) {
        $found = Get-ChildItem $dir -Filter mysql.exe -ErrorAction SilentlyContinue | Select-Object -First 1
        if ($found) { return $found.FullName }
    }
    return $null
}

$mysqlExe = Find-MysqlExe -Hint $MysqlHome
if (-not $mysqlExe) {
    Write-Host ""
    Write-Host "找不到 mysql.exe —— 这台机器上没有装 MySQL Server。" -ForegroundColor Red
    Write-Host ""
    Write-Host "注意：「装了 MySQL Workbench」不等于「装了 MySQL Server」。" -ForegroundColor Yellow
    Write-Host "Workbench 只是客户端，真正提供数据库的是 mysqld（MySQL Server 8.0）。" -ForegroundColor Yellow
    Write-Host ""
    Write-Host "安装方式二选一：" -ForegroundColor Cyan
    Write-Host "  A. winget 装 Installer（装完勾 MySQL Server 8.0）："
    Write-Host "       winget install --id Oracle.MySQL -e"
    Write-Host "  B. ZIP 免安装（不改系统服务、不需要管理员，适合赶作业）："
    Write-Host "       1. 浏览器下载 mysql-8.0.x-winx64.zip 并解压到 C:\Tools\mysql-8.0.40-winx64"
    Write-Host "       2. cd C:\Tools\mysql-8.0.40-winx64"
    Write-Host "       3. .\bin\mysqld --initialize-insecure --datadir=C:\Tools\mysql-data"
    Write-Host "       4. .\bin\mysqld --console --datadir=C:\Tools\mysql-data --port=3306   # 保持这个窗口不关"
    Write-Host "       5. 另开窗口：.\bin\mysql -uroot    # 初始密码为空"
    Write-Host "       6. 回来重跑本脚本：-MysqlHome C:\Tools\mysql-8.0.40-winx64 -Password ''"
    Write-Host ""
    exit 1
}
Write-Host "mysql.exe：$mysqlExe" -ForegroundColor Cyan

# ---------- 2. 取密码 ----------
if (-not $PSBoundParameters.ContainsKey("Password")) {
    $secure = Read-Host "请输入 MySQL $User 的密码（无密码直接回车）" -AsSecureString
    $Password = [Runtime.InteropServices.Marshal]::PtrToStringAuto(
        [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure))
}

# ---------- 3. 建临时配置文件（避免密码出现在命令行历史里） ----------
$optFile = Join-Path $env:TEMP ("gym-my-{0}.cnf" -f ([guid]::NewGuid().ToString("N")))
@"
[client]
user=$User
password=$Password
default-character-set=utf8mb4
"@ | Set-Content -Path $optFile -Encoding ASCII

try {
    # ---------- 4. 依次执行 SQL ----------
    $files = @("db\schema.sql", "db\migration-v0.8-revenue.sql", "db\migration-v0.9-attendance.sql", "db\migration-v0.10-account-cancel.sql", "db\migration-v0.11-salary-deduction.sql", "db\seed.sql")
    if (-not $SkipFixtures) { $files += "db\demo_fixtures.sql" }

    foreach ($rel in $files) {
        $sqlPath = Join-Path $root $rel
        if (-not (Test-Path $sqlPath)) {
            Write-Host "跳过（文件不存在）：$rel" -ForegroundColor Yellow
            continue
        }
        Write-Host ""
        Write-Host "==> 执行 $rel" -ForegroundColor Cyan
        # 关键：走 cmd 的输入重定向，管道与编码都不经过 PowerShell
        $fmt = '"{0}" --defaults-extra-file="{1}" --default-character-set=utf8mb4 < "{2}"'
        $cmdLine = $fmt -f $mysqlExe, $optFile, $sqlPath
        & cmd.exe /c $cmdLine
        if ($LASTEXITCODE -ne 0) {
            Write-Host ""
            Write-Host "执行 $rel 失败（退出码 $LASTEXITCODE）。常见原因：" -ForegroundColor Red
            Write-Host "  · 密码不对 → 重新运行本脚本并输入正确密码"
            Write-Host "  · MySQL 服务没启动 → net start MySQL80，或确认 mysqld --console 那个窗口没关"
            Write-Host "  · 端口不是 3306 → 加上 -P 你的端口（改本脚本第 4 步的 cmdLine）"
            exit $LASTEXITCODE
        }
    }

    # ---------- 5. 自检 ----------
    Write-Host ""
    Write-Host "==> 自检" -ForegroundColor Cyan
    $checkSql = @(
        "SELECT COUNT(*) AS tables_in_gym FROM information_schema.tables WHERE table_schema='gym';"
        "SELECT COUNT(*) AS card_types FROM gym.card_type;"
        "SELECT card_no, balance, discount_rate, single_price, expire_date FROM gym.member_card;"
    ) -join " "
    $tmpSql = Join-Path $env:TEMP ("gym-check-{0}.sql" -f ([guid]::NewGuid().ToString("N")))
    $checkSql | Set-Content -Path $tmpSql -Encoding ASCII
    $fmt2 = '"{0}" --defaults-extra-file="{1}" --default-character-set=utf8mb4 -t < "{2}"'
    $cmdLine = $fmt2 -f $mysqlExe, $optFile, $tmpSql
    & cmd.exe /c $cmdLine
    Remove-Item $tmpSql -ErrorAction SilentlyContinue

    Write-Host ""
    Write-Host "建库完成。期望结果：" -ForegroundColor Green
    Write-Host "  tables_in_gym = 27"
    Write-Host "  card_types    = 3"
    Write-Host "  member_card   = MK0001 / 1000.00 / 0.80 / 100.00 / 2026-12-31"
    Write-Host ""
    Write-Host "下一步：" -ForegroundColor Cyan
    Write-Host "  1) 把 MySQL 密码写进 backend\src\main\resources\application-local.yml（连同华为云 AK/SK）"
    Write-Host "  2) cd backend; mvn spring-boot:run"
    Write-Host "  3) curl.exe -s http://localhost:8080/api/system/db-check     # 应返回 tableCount: 27"
}
finally {
    Remove-Item $optFile -ErrorAction SilentlyContinue
}
