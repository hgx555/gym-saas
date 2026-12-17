# 健身房 SaaS 管理系统 (gym-saas)

> 软件工程导论 · 实验 14 ｜ 4 人小组 ｜ 2026 秋季

单店健身房管理系统：会员卡（期限卡/次卡/储值卡）、私教预约与课时、销售与上课提成、会籍冻结与续费提醒、体测档案，以及前台售课与营业记录（售卡/课时/充值按天汇总）、整班上课确认与到课记录，以及会员/教练账号注销（个人资料匿名化、历史记录保留）。
**提成与提醒由华为云 FunctionGraph 函数工作流计算**，附件存华为云 OBS 并通过临时签名链接访问。

---

## 一、技术栈

| 部分 | 技术 | 端口 | 负责人 |
|---|---|---|---|
| 前端 | Vue 3 + Vite + Element Plus + Axios | 5173 | C |
| 后端 | Java 21 + Spring Boot 3.3 + MyBatis-Plus | 8080 | A / B |
| 数据库 | MySQL 8.0（utf8mb4） | 3306 | A |
| 云函数 | Python 3.10（FunctionGraph） | — | B |
| 对象存储 | 华为云 OBS（私有桶 + 临时签名 URL） | — | B |

## 二、目录结构

```
gym-saas/
├─ docs/        # 文档：小组整体计划、环境手册、四份课程文档、AI 记录
├─ backend/     # Spring Boot 工程
├─ frontend/    # Vue 3 工程
├─ cloudfn/     # 华为云函数（Python）
├─ db/          # schema.sql / seed.sql / demo_reset.sql
├─ scripts/     # 验收数据自动核对脚本
└─ .github/     # PR 模板、Issue 模板
```

## 三、快速开始

> 完整步骤见 [docs/01-环境搭建手册.md](docs/01-环境搭建手册.md)

```bash
# 1) 建库并初始化数据（先装好 MySQL 8，密码写进 backend/src/main/resources/application-local.yml）
mysql -uroot -p < db/schema.sql
# 已有旧库升级（新库也可重复执行）
mysql -uroot -p gym < db/migration-v0.8-revenue.sql
mysql -uroot -p gym < db/migration-v0.9-attendance.sql
mysql -uroot -p gym < db/migration-v0.10-account-cancel.sql
mysql -uroot -p gym < db/migration-v0.11-salary-deduction.sql
mysql -uroot -p gym < db/seed.sql

# 2) 启动后端（IDEA 里运行 GymApplication，或命令行）
cd backend && mvn spring-boot:run

# 3) 启动前端
cd frontend && npm install && npm run dev
```

打开 http://localhost:5173 应看到「后端健康检查」页面，其中 `serverTime` 为后端返回的当前时间。

## 四、常用命令

| 目的 | 命令 |
|---|---|
| 后端编译 | `cd backend && mvn -q package` |
| 后端启动 | `cd backend && mvn spring-boot:run` |
| 前端安装依赖 | `cd frontend && npm install` |
| 前端开发 | `cd frontend && npm run dev` |
| 前端打包 | `cd frontend && npm run build` |
| 接口文档 | 启动后访问 `http://localhost:8080/swagger-ui/index.html` |
| **数据库自检** | 启动后访问 `http://localhost:8080/api/system/db-check`（返回 `connected:true` 且 `tableCount:27` 才算装好） |
| 重置演示数据 | `mysql -uroot -p gym < db/demo_reset.sql` 后重跑 `db/seed.sql` |

## 五、文档索引

| 文件 | 说明 |
|---|---|
| [docs/00-小组整体计划.md](docs/00-小组整体计划.md) | 范围、分工、排期、规范（**先读这个**） |
| [docs/01-环境搭建手册.md](docs/01-环境搭建手册.md) | 装机清单与冒烟测试 |
| [docs/02-测试方案.md](docs/02-测试方案.md) | **测试怎么做**：分层策略、V1–V13 用例、执行命令、已发现缺陷 |
| [docs/03-演示验收清单.md](docs/03-演示验收清单.md) | **录视频时照着念**：13 步主流程、正反例配对、10 个踩坑点 |
| [docs/04-华为云接入清单.md](docs/04-华为云接入清单.md) | **华为云这一段怎么做**：AK/SK、两个函数、定时触发器、OBS 快照、故障对照表 |
| [docs/验收记录/](docs/验收记录/) | 自动核对、真实用户模拟、云函数单元测试的运行记录 |
| [CONTRIBUTING.md](CONTRIBUTING.md) | 分支、提交、评审规则 |
| [docs/课程文档/](docs/课程文档/README.md) | **四份课程正式文档** + 主笔分配 + docx 协作规则 |
| [docs/参考资料/](docs/参考资料/) | 原始任务书（只读，不要改） |

## 六、⚠️ 红线

1. **AK/SK、数据库密码绝不提交**——只放 `application-local.yml`（已被忽略）。
2. **不直接 push `main`**，一律走分支 + Pull Request。
3. **文档同一时刻只有一个人编辑**（.docx 无法合并）。
4. 金额一律 `BigDecimal` / `DECIMAL(10,2)`，保留两位小数；所有"当前时间"必须走 `TimeService`，禁止 `LocalDateTime.now()`。
