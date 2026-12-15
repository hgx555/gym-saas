# 华为云函数工作流（FunctionGraph）

**两个**函数，全部用 **Python 3.10**，只用标准库，打包无需依赖。

| 函数目录 | 函数名（控制台，必须与后端配置一致） | 触发方式 | 作用 |
|---|---|---|---|
| `fn_commission/` | `fn-commission` | 后端 SDK 同步调用 | 计算销售提成、上课提成、合计 |
| `fn_reminder_daily/` | `fn-reminder-daily` | FunctionGraph 每天 08:00 定时 + 后端调度 + 店长手动触发 | 生成到期提醒、30 日未入场提醒 |

> 完整接入步骤见 [../docs/04-华为云接入清单.md](../docs/04-华为云接入清单.md)。

## 约定

- 入口函数名：`handler(event, context)`，返回 `dict`。
- 金额一律返回**字符串**，两位小数（`"360.00"`），Java 侧用 `BigDecimal` 接。
- 每次返回都带 `traceId`，后端存进 `commission.cloud_trace_id`，页面展示以证明"结果来自云端"。
- 后端按 URN 找函数：`urn:fss:<region>:<project-id>:function:default:<函数名>:latest`。

### 函数名（后端 `application.yml` 已固定）

```yaml
gym:
  huawei:
    function-commission: fn-commission
    function-reminder: fn-reminder-daily
```

控制台建的函数名必须与上面**完全一致**，否则调用返回 404。

## 环境变量

两个函数都只用 Python 标准库，不需要第三方依赖。提醒函数需要 2 个环境变量：

| 变量 | 作用 |
|---|---|
| `SNAPSHOT_URL` | 指向 OBS `snapshots/latest.json` 的 GET 临时签名链接（长期有效）。FunctionGraph 定时触发时 event 里没有 members，函数用 `context.getUserData("SNAPSHOT_URL")` 取该链接拉取会员快照 |
| `RESULT_URL` | 指向 OBS `snapshots/reminder-result.json` 的 PUT 临时签名链接（长期有效，签名时带 `Content-Type: application/json`）。定时触发生成后，函数把 `{today, members, keys, ...}` 写入该对象 |

- 后端每次手动触发以及每天 00:05 都会写 OBS `snapshots/latest.json`，链接指向的对象键不变，内容会被覆盖为最新快照。
- 快照里同时写 `existingKeys`（当天已有键 + 本轮 idle 期内已提醒过的 `INACTIVE_30` 键），定时触发路径与后端路径一样不会重复生成提醒；`INACTIVE_30` 同一未入场期只提醒一次，会员再次入场后重新计数。
- 手动触发（后端调云函数时带 `today / members / existingKeys`）优先使用 event.members，不读快照；只有定时触发（event 没有 members）才走 `SNAPSHOT_URL`。
- 定时触发（event 无 members）生成后写 `RESULT_URL`；后端 `ReminderService` 每天 **08:10** `@Scheduled` 读取 `snapshots/reminder-result.json` 落库。结果缺失/不是当天（如定时失败）时，后端才回退 `run()` 实时调同一云函数。
- 手动触发仍由后端 `POST /api/reminders/run` 实时调同一云函数；另提供 `POST /api/reminders/sync-timer`（店长）用于手动重试读取定时结果。

## 本地自测

```bash
# 提成
python -c "import importlib.util as u; s=u.spec_from_file_location('m','cloudfn/fn_commission/index.py'); m=u.module_from_spec(s); s.loader.exec_module(m); print(m.handler({'type':'TEACHING','coachLevel':'SENIOR','hourlyFee':'100','sessions':3}, None))"
# 期望 teachingCommission = '360.00'

# 提醒（含幂等）
python -c "import importlib.util as u; s=u.spec_from_file_location('m','cloudfn/fn_reminder_daily/index.py'); m=u.module_from_spec(s); s.loader.exec_module(m); print(m.handler({'today':'2026-12-01','members':[{'memberNo':'M0002','expireDate':'2026-12-16','lastCheckinDate':'2026-11-30'}]}, None))"

# 单元测试（18 个用例，不依赖华为云）
python -m unittest discover -s cloudfn/tests -v
```

预期返回：

```json
{"ok": true, "salesCommission": "0.00", "teachingCommission": "360.00", "total": "360.00",
 "traceId": "…", "calcAt": "…", "source": "HUAWEI_FUNCTIONGRAPH"}
```

## 部署

1. 控制台 → 函数工作流 FunctionGraph → 创建函数 → **Python 3.10**，名字照上表。
2. 把对应 `index.py` 整段贴进在线编辑器，处理程序填 `index.handler`，保存。
3. 「配置 → 测试事件」粘示例 JSON 点测试，确认 `"ok": true`。
4. 提醒函数：在「设置 → 环境变量」新增 `SNAPSHOT_URL`（`snapshots/latest.json` GET 链接）和 `RESULT_URL`（`snapshots/reminder-result.json` PUT 链接，签名带 `Content-Type: application/json`），并创建 **TIMER 触发器**（`0 0 8 * * ?`，附加信息留空）。函数代码用 `context.getUserData` 读取环境变量。
5. 把 AK/SK 与 project-id 填进后端 `application-local.yml`（**不要**写进 `application.yml`，也不要提交）。

> AK/SK 只在后端使用；GET/PUT 签名链接只授予两个快照对象的最小权限，链接本身不含 SK。

## 定时与手动为什么结果一致

- FunctionGraph TIMER（08:00，event 无 members）用 `SNAPSHOT_URL` 读取会员快照并生成提醒，再用 `RESULT_URL` 把结果写到 `snapshots/reminder-result.json`；
- 后端 `@Scheduled`（08:10）读取该结果对象落库（`FUNCTIONGRAPH_TIMER_RESULT`）；结果缺失/过期时才回退 `run()` 实时调用同一云函数；
- 店长手动触发仍由后端立即调同一云函数并落库；
- 定时路径与手动路径使用同一份快照 + 同一套云函数规则；提醒对象键是确定性的 `reminders/<日期>/<会员号>/<类型>.json`，同一天**重复触发不新增**；
- 幂等：快照内的 `existingKeys` + 数据库唯一键 `uk_reminder(biz_type, member_no, remind_date)`。
