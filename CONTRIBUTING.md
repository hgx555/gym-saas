# 协作规范

## 1. 分支

| 分支 | 用途 | 谁能推 |
|---|---|---|
| `main` | 随时可运行的稳定版 | 只接受 PR 合并，**禁止直接 push** |
| `feature/xxx` | 一个新功能 | 各自 |
| `fix/xxx` | 修 bug | 各自 |
| `docs/xxx` | 文档 | 各自 |

命名示例：`feature/card-checkin`、`feature/booking-cancel`、`fix/freeze-date-overlap`。

## 2. 提交信息（Conventional Commits）

```
feat(卡): 储值卡扣款按折扣计算
fix(预约): 修复 2 小时内取消仍退还课时
docs(概设): 补充模块结构图
test(提成): 增加高级教练 360.00 用例
chore: 升级 Spring Boot 到 3.3.5
```

一次提交只做一件事，别攒三天。**提交前必须能编译通过。**

## 3. 日常流程

```bash
git pull                     # 早上先拉
git checkout -b feature/xxx  # 开分支
git add . && git commit -m "feat(模块): 做了什么"
git push origin feature/xxx  # 晚上推
# 到 GitHub 上点 "Compare & pull request"
```

- PR 标题写清楚做了什么，描述里贴一张页面截图或接口返回。
- 至少 1 人 Review 通过才能合。**代码 PR 优先找 A 或 B；文档 PR 由文档组另一人评审**（C、D 互审）。
- 合并后删掉远程分支。

## 4. 冲突解决

1. `git pull` 提示冲突，打开文件找到 `<<<<<<<` / `=======` / `>>>>>>>`。
2. **不要慌着删**，先看两边的代码，和对方在群里确认保留哪份。
3. 改完删掉三行标记，`git add` → `git commit`。
4. 第一次遇到冲突，喊 A 一起解决。

## 5. 密钥与配置

- 数据库密码、华为云 AK/SK 只写进 `backend/src/main/resources/application-local.yml`，复制 `application-local.yml.example` 改。
- 该文件已在 `.gitignore` 中，**提交前用 `git status` 检查一遍**。
- 华为云 AK/SK 由组长在 IAM 里创建，一人一份子用户密钥；主账号密钥不下发。

## 6. 文档协作

### 6.1 铁律：一份 docx 只有一个主笔

`.docx` 是 zip 二进制，**Git 无法逐行合并**。两人先后改同一份，后推送的人会撞上
`CONFLICT (content)`，只能二选一 —— 必然有一个人写的内容全丢。

因此：

1. **一份文档只有一个主笔**，名单见 [docs/课程文档/README.md](docs/课程文档/README.md)。非主笔不要直接改 docx。
2. 改之前先 `git pull`，改完**立刻** commit + push，禁止攒一周再提交。
3. 开改前在群里喊"我在改 XX 文档"，改完喊"改完了"。

非主笔要把内容交给主笔，请写到 `docs/草稿/<文档名>-<代号>.md`（Markdown 能 diff、能合并、能 Review），由主笔粘进 docx。

冲突处理步骤见 [docs/课程文档/README.md](docs/课程文档/README.md) 第五节。**冲突的修复成本是预防成本的十倍。**

### 6.2 其他

- 每周五打 tag 备份：`git tag v0.x && git push --tags`。
- 视频、大图片不进 Git，放网盘，链接写进 README。
- 提交信息按 `docs(需求规格): 补充 4.2 业务规则` 的格式写，一次提交只改一份文档。
