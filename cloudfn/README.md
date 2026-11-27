# 华为云函数工作流（FunctionGraph）

三个函数，全部用 **Python 3.10**，只用标准库，打包无需依赖。

| 函数目录 | 函数名（控制台） | 触发方式 | 作用 | 负责人 |
|---|---|---|---|---|
| `fn_commission/` | `fn-commission` | 后端 SDK 同步调用 | 计算销售提成、上课提成、合计 | B |
| `fn_reminder_daily/` | `fn-reminder-daily` | **定时触发器** + 手动触发 | 生成到期提醒、30 日未入场提醒 | B |

## 约定

- 入口函数名：`handler(event, context)`，返回 `dict`。
- 金额一律返回**字符串**，两位小数（`"360.00"`），Java 侧用 `BigDecimal` 接。
- 每次返回都带 `traceId`，后端存进 `commission.cloud_trace_id`，页面展示以证明"结果来自云端"。

## 本地自测

```bash
cd cloudfn/fn_commission
python -c "from index import handler; print(handler({'type':'TEACHING','coachLevel':'SENIOR','hourlyFee':'100','sessions':3}, None))"
```

预期：

```
{'salesCommission': '0.00', 'teachingCommission': '360.00', 'total': '360.00', ...}
```

## 部署

1. 华为云控制台 → 函数工作流 FunctionGraph → 创建函数 → 选 **Python 3.10**（或 3.9）。
2. 把 `index.py` 内容粘贴到在线编辑器，保存。
3. 「配置 → 测试事件」粘贴示例 JSON，点测试。
4. 定时触发器：配置 → 触发器 → 创建触发器 → 定时触发器 → Cron `0 0 8 * * ? *`（每天 08:00）。
5. 把函数名填进后端 `application.yml` 的 `gym.huawei.function-commission`。

> AK/SK 只在后端使用。函数本身不需要、也不应该持有密钥。
