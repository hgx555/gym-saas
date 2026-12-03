# 脚本目录

放"不用打开系统也能核对结果"的东西，评优/文档里很有用。

| 脚本 | 作用 | 负责人 |
|---|---|---|
| `md2docx.py` | 把 `docs/` 下的 Markdown 渲染成带样式的 Word（封面/标题/表格/代码块），改完 md 重跑一次即可 | A |
| `check_acceptance.py` | 读取 `acceptance_cases.csv`（10+ 组输入与预期输出），逐条调后端接口比对结果，输出通过/失败表 | D |
| `export_reference.py` | 生成对照用的提成 Excel，验证「3 行、合计 360.00」 | B |

## md2docx.py 用法

```bash
python scripts/md2docx.py docs/00-小组整体计划.md docs/00-小组整体计划.docx \
  "健身房 SaaS 管理系统" "小组整体计划" "文档编号：PLAN-001" "版本：v1.1"
```

生成的是**快照**：改完 Markdown 必须重跑，否则 docx 还是旧的。

## 验收用例表格式（`acceptance_cases.csv`）

```csv
case_id,req_id,scenario,input_json,expected_json,actual,result,note
V1,REQ-F-003,储值卡八折扣款,"{""cardId"":1,""singlePrice"":100,""discount"":0.8}","{""amount"":""80.00""}",,,
```

## 运行

```bash
python scripts/check_acceptance.py --base-url http://localhost:8080/api
```
