# 华为云函数工作流（FunctionGraph）

**两个**函数，全部用 **Python 3.10**，只用标准库，打包无需依赖。

| 函数目录 | 函数名（控制台，必须与后端配置一致） | 触发方式 | 作用 |
|---|---|---|---|
| `fn_commission/` | `fn-commission` | 后端 SDK 同步调用 | 计算销售提成、上课提成、合计 |
| `fn_reminder_daily/` | `fn-reminder-daily` | **定时触发器** + 手动触发 | 生成到期提醒、30 日未入场提醒 |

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

## 环境变量（只有提醒函数需要，可选）

| 变量 | 作用 | 不配会怎样 |
|---|---|---|
| `OBS_BUCKET` | 读会员快照 `snapshots/latest.json`、写 `reminders/…` 幂等对象 | **定时触发拿不到会员数据**（返回 `dataSource: NONE` + warning）；手动触发仍可用 |
| `OBS_AK` / `OBS_SK` | 访问 OBS | 同上 |
| `OBS_ENDPOINT` | 默认 `obs.cn-north-4.myhuaweicloud.com` | 用默认值 |

## 本地自测

```bash
# 提成
python -c "import importlib.util as u; s=u.spec_from_file_location('m','cloudfn/fn_commission/index.py'); m=u.module_from_spec(s); s.loader.exec_module(m); print(m.handler({'type':'TEACHING','coachLevel':'SENIOR','hourlyFee':'100','sessions':3}, None))"
# 期望 teachingCommission = '360.00'

# 提醒（含幂等）
python -c "import importlib.util as u; s=u.spec_from_file_location('m','cloudfn/fn_reminder_daily/index.py'); m=u.module_from_spec(s); s.loader.exec_module(m); print(m.handler({'today':'2026-12-01','members':[{'memberNo':'M0002','expireDate':'2026-12-16','lastCheckinDate':'2026-11-30'}]}, None))"

# 单元测试（22 个用例，不依赖华为云）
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
4. 提醒函数：配置环境变量（见上表）→「触发器」→ 创建 **定时触发器**，每天 08:00。
5. 把 AK/SK 与 project-id 填进后端 `application-local.yml`（**不要**写进 `application.yml`，也不要提交）。

> AK/SK 只在后端使用。函数本身不需要、也不应该持有密钥（除了提醒函数访问 OBS 的情形）。

## 定时触发与手动触发为什么结果一致（ADR-08）

```
后端手动触发 ──写快照──> OBS snapshots/latest.json ──读──> 定时触发
                       （同一份数据 + 同一份代码 ⇒ 结果一致）
```

- 后端每次手动触发都会先写快照（`ReminderService.writeSnapshot`）；
- 定时触发收到空 event 时从 OBS 读快照；
- 提醒对象键是确定性的 `reminders/<日期>/<会员号>/<类型>.json`，因此**重复触发不新增**；
- 幂等三层：`existingKeys` → OBS `headObject` 判存 → 数据库唯一键 `uk_reminder`。
