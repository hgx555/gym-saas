# 脚本目录

放"不用打开系统也能核对结果"的东西，评优/文档里很有用。

| 脚本 | 作用 | 状态 |
|---|---|---|
| `md2docx.py` | 把 `docs/` 下的 Markdown 渲染成带样式的 Word（封面/标题/表格/代码块），改完 md 重跑一次即可 | ✅ 已有 |
| `init-db.ps1` | **一键建库**：自动找 `mysql.exe`，依次执行 `schema.sql` → `seed.sql` → `demo_fixtures.sql`，最后自检表数 | ✅ 新增（已实跑） |
| `start-mysql.ps1` | **MySQL 启停**（ZIP 便携版）：`-Stop` 停止、`-Install` 注册为服务（需管理员） | ✅ 新增（已实跑） |
| `start-frontend.ps1` | **前端启动**：默认关 mock 连真后端，缺依赖自动安装；`-WithMock` / `-Background` / `-CheckOnly` | ✅ 新增（已实跑） |
| `check_acceptance.py` | 读取 `acceptance_cases.csv`，逐条调后端接口比对结果，输出通过/失败表 | ✅ 新增（已实跑） |
| `acceptance_cases.csv` | 47 组验收数据（含 11 组拔尖功能），覆盖 V1–V13 + 权限矩阵 | ✅ 新增 |
| `exploratory_test.py` | **真实用户模拟**：4 个角色逐个功能点一遍 + 故意输错（缺参/类型错/越权/超长/注入/畸形 JSON/错方法/伪造 token），126 个场景，自动判定并生成缺陷明细 | ✅ 新增（已实跑） |
| `export_reference.py` | 生成对照用的提成 Excel，验证「3 行、合计 360.00」 | ⬜ 未做（当前导出是 CSV，可用 `check_acceptance.py` 的 V9-1 用例核对） |

配套数据脚本在 `db/`：

| 文件 | 作用 |
|---|---|
| `db/schema.sql` | 建库建表（17 张） |
| `db/seed.sql` | 初始化数据（1 门店、3 种卡、2 教练、4 条时段、1 张演示卡、业务参数） |
| `db/demo_reset.sql` | 清空业务数据（含体测/附件/审计） |
| `db/demo_fixtures.sql` | **新增**：补验收需要的拒绝场景数据（次卡 0 次、过期卡、两个提醒会员、30 日未入场记录） |

---

## md2docx.py 用法

```bash
python scripts/md2docx.py docs/00-小组整体计划.md docs/00-小组整体计划.docx \
  "健身房 SaaS 管理系统" "小组整体计划" "文档编号：PLAN-001" "版本：v1.1"
```

生成的是**快照**：改完 Markdown 必须重跑，否则 docx 还是旧的。

---

## init-db.ps1 用法（Windows 建库推荐入口）

> ⚠️ **Windows PowerShell 5.1 不支持 `mysql -uroot -p < db\schema.sql`**，会报
> 「`<`运算符是为将来使用而保留的」。而且 PS 5.1 用 `Get-Content | mysql` 管道会把 UTF-8 中文注释传成乱码。

```powershell
# 在仓库根目录执行
powershell -ExecutionPolicy Bypass -File scripts\init-db.ps1
# 密码可以直传，避免交互
powershell -ExecutionPolicy Bypass -File scripts\init-db.ps1 -Password 你的MySQL密码
# 便携版（ZIP 安装、不想加 PATH）指定 bin 所在目录
powershell -ExecutionPolicy Bypass -File scripts\init-db.ps1 -MysqlHome C:\Tools\mysql-8.0.40-winx64 -Password ''
# 只建表和基础数据，不灌拒绝场景
powershell -ExecutionPolicy Bypass -File scripts\init-db.ps1 -SkipFixtures
```

脚本内部用 `cmd /c "... < file.sql"` 的**字节级重定向**，中文不会乱码；密码写在临时 `.cnf` 里、跑完即删，不会进命令行历史。找不到 `mysql.exe` 时会直接打印两种安装方式并退出。

如果只想手工执行单条命令，等价的写法是：

```powershell
cd C:\Users\Lenovo\Desktop\软工作业\shiyan\gym-saas-main
cmd /c "mysql -uroot -p --default-character-set=utf8mb4 < db\schema.sql"
cmd /c "mysql -uroot -p --default-character-set=utf8mb4 < db\seed.sql"
cmd /c "mysql -uroot -p --default-character-set=utf8mb4 < db\demo_fixtures.sql"
```

---

## acceptance_cases.csv 格式

在该表基础上做了扩展（`scripts/README.md` 旧版只有 5 列，无法自动执行）：

| 列 | 说明 |
|---|---|
| `case_id` | 用例编号，如 `V1-1`、`V6-3`、`X-2` |
| `req_id` | 对应需求编号 `REQ-F-xxx` / `REQ-QA-xxx` / `REQ-IF-xxx` |
| `scenario` | 场景描述（念出来就能理解） |
| `level` | `api`（脚本自动跑）/ `manual`（页面手工核对） |
| `role` | 用哪个演示账号：`manager` / `reception` / `coach` / `member` / `-` |
| `method` `path` | 接口方法与路径（相对 `--base-url`） |
| `headers_json` | 额外请求头，如 `{"Idempotency-Key":"acc-V1-1"}`，没有就留空或 `-` |
| `body_json` | 请求体 JSON，没有就留空或 `-` |
| `expect_code` | 期望的统一响应体 `code`（`0`/`40000`/`40300`/`40900`/`50000`） |
| `expect_json` | 期望响应字段的**子集**，支持 4 个特殊标记（见下）；`manual` 行写"页面应看到什么" |
| `note` | 前置条件与口径说明（脚本失败时会把它打出来） |

### `expect_json` 的特殊标记

| 写法 | 含义 |
|---|---|
| `"__nonempty__"` | 该字段非空（用于 `cloudTraceId`） |
| `"__gt0__"` | 该字段是数字且 > 0（用于提醒第一次 `inserted`） |
| `{"__body_contains__": ["EXPIRY_15", "EXPIRY_7"]}` | 响应原文里必须出现这些子串（用于列表类返回） |
| `{"csv_contains": ["360.00"], "csv_line_count": 5}` | 针对 CSV 导出：包含子串 + 行数 |

数值比较是十进制宽松比较：`80.00` = `80.0` = `"80.00"`。

---

## check_acceptance.py 用法

```bash
# 0) 每次跑之前重置数据（幂等类用例必须干净起点）
mysql -uroot -p gym < db/demo_reset.sql
mysql -uroot -p gym < db/seed.sql
mysql -uroot -p gym < db/demo_fixtures.sql

# 1) 启动后端（gym.clock.mode=mock，fixed-datetime=2026-12-01T09:00:00）

# 2) 跑
python scripts/check_acceptance.py
python scripts/check_acceptance.py --only V1-1,V3-3,X-2
python scripts/check_acceptance.py --list
python scripts/check_acceptance.py --base-url http://localhost:8080/api --password 123456
```

输出的 4 种状态：`PASS` / `FAIL`（带 actual 与前置信）/ `SKIP`（需人工准备）/ `MANUAL`（页面类，按 note 手工核对）。

**执行顺序有讲究**：`V4-1 → V4-5` 必须按顺序（冻结次数是累加的）；`V5-1` 是独立场景，需重置后用 `--only V5-1` 单跑；`V12-*`、`V11-*` 依赖干净数据。

> 说明：本脚本编写环境没有 MySQL，**未做过端到端联调**。首次使用若报错，先跑 `--list` 确认用例读取正常，再逐条用 `--only` 定位。

---

## 2026-12-05 实跑记录（本机真实环境）

| 项目 | 命令 | 结果 |
|---|---|---|
| 建库 | `scripts\init-db.ps1 -MysqlHome C:\Users\Lenovo\mysql-8.0.28-winx64 -Password 你的MySQL密码` | ✅ 17 张表、3 种卡、MK0001 余额 1000.00 |
| 编译 | `cd backend; mvn package` | ✅ BUILD SUCCESS，`Tests run: 2, Failures: 0` |
| 启动后端 | `C:\Tools\jdk21.0.12_12\bin\java.exe -jar target\gym-backend-0.1.0-SNAPSHOT.jar --gym.clock.mode=mock` | ✅ `/api/health` 返回 `serverTime=2026-12-01T09:00`；`/api/system/db-check` 返回 `tableCount=17` |
| 接口核对 | `python scripts\check_acceptance.py` | ✅ 28 条：通过 18 / 失败 10（失败均为华为云 AK/SK 未配置或未造提成演示数据） |
| V5-1 单项 | `python scripts\check_acceptance.py --only V5-1` | ✅ 通过（`2026-12-31 → 2027-01-10`） |
| 云函数 | `python -m unittest discover -s cloudfn/tests -v` | ✅ 18 个用例全绿 |

输出归档在 `docs/验收记录/`。

### check_acceptance.py 的断言约定（踩过坑后修订）

- 业务字段都在统一响应体的 **`data`** 里，脚本自动取 `data` 再比；只有 `code` / `message` / `traceId` 在顶层。
- 长文案用 `xxx_contains`：如 `{"message_contains": "余额不足"}`，按子串匹配（精确相等会把「次数已用尽，请联系前台续卡」判错）。
- 数值按十进制比较：`80.00` = `80.0` = `"80.00"`。
- 特殊标记：`"__nonempty__"`（字段非空）、`"__gt0__"`（数字大于 0）、`"__body_contains__": [...]`（原文含子串）、`"csv_contains"/"csv_line_count"`（导出 CSV）。
- 输出重定向到文件时**不要走 PowerShell 管道**（PS 5.1 会按 GBK 解码导致中文乱码），用：
  `cmd /c "python scripts\check_acceptance.py > docs\验收记录\xxx.txt 2>&1"`，并先 `$env:PYTHONUTF8="1"`。

### 环境相关

- 本机 `java` 在 PATH 里是 17，项目要 21：`mvn` 走 `JAVA_HOME`(21) 没问题，但 `java -jar` 必须用 `C:\Tools\jdk21.0.12_12\bin\java.exe`，否则报 `UnsupportedClassVersionError: class file version 65.0`。
- `application.yml` 默认 `clock.mode: real`，要复现验收数字必须加 `--gym.clock.mode=mock --gym.clock.fixed-datetime=2026-12-01T09:00:00`。

---

## exploratory_test.py 用法（真实用户模拟）

```powershell
# 前置：重置数据 + 后端以 mock 时钟启动
$mysql = "C:\Users\Lenovo\mysql-8.0.28-winx64\bin\mysql.exe"
$opt = "--defaults-file=C:\Users\Lenovo\mysql-my.ini"
foreach ($f in "db\demo_reset.sql","db\seed.sql","db\demo_fixtures.sql") {
  cmd /c "`"$mysql`" $opt -uroot -p你的MySQL密码 --default-character-set=utf8mb4 < `"$f`""
}

python scripts\exploratory_test.py                  # 全部 10 个分组
python scripts\exploratory_test.py --list           # 看分组
python scripts\exploratory_test.py --group auth,privacy,freeze
```

分组：`auth` 登录会话 / `privacy` 会员档案与隐私 / `checkin` 卡与核销 / `booking` 预约课时 / `slot` 排期 / `freeze` 冻结 / `cloud` 提成提醒 / `assessment` 体测附件 / `admin` 参数时钟审计 / `protocol` 协议级异常。

判定：`OK` 符合预期 · `BUG` 不符合预期（进缺陷清单）· `NOTE` 可接受但不理想。明细自动写到 `docs/验收记录/真实用户模拟-明细.md`。

**注意**：脚本会改动数据（核销扣款、冻结、预约），每轮跑前必须重置；体测接口要求 `multipart/form-data`（与前端 `FormData` 一致），用 JSON 会得到 Content-Type 不支持的 40000。
