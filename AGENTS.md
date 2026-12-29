# AGENTS.md

本文件是 `ld-distro-dms` 的仓库级工作约定和知识入口。查询项目知识时，先按下面的结构定位资料，再读取对应文档；不要只凭仓库名、文件名或经验猜测。

## 当前状态

- 基线日期：2026-12-29
- 架构与技术栈：SaaS 多租户 B2B2C 多级分销商管理系统；后端 Java 21 + Spring Boot 3.4 + Maven 8 模块化单体 + MySQL 8.0 + MyBatis-Plus + Flyway + Sa-Token + Redis；前端 Vue 3（`frontend-admin` PC 管理端 + `frontend-mobile` uni-app H5/小程序）。
- 当前阶段：**未上线（V1 迁移可压平为单一 `V1__init_schema.sql`，与 `db/demo/` 物理隔离；一旦发布生产，严禁修改任何已发布迁移脚本，一律追加 `V2+`）**。
- 已完成文档与工程基线：领域术语表（`GLOSSARY.md`）、8+2 模块架构（`ARCHITECTURE.md`）、14 份架构决策（`docs/design-docs/001~013`，含 `011-settlement-ledger-withdrawal-and-payout-flow.md`、`011-integration-acl-callback-and-payout-spi.md`、`012-commission-rule-application-and-outbox-pipeline.md` 与 `013-document-query-time-fields-and-controlled-export.md`）、核心业务流程规格（`docs/product-specs/core-business-flows.md`）、前端/安全/可靠性基线；已初始化 Maven 8 模块骨架、Flyway `V1__init_schema.sql`（26 张核心表）、`db/demo/` 演示种子、Schema 快照生成脚本与门禁测试、双端 Vue 3 前端骨架（`frontend-admin` 采用 Element Plus）与根目录 `Makefile`；`dms-tenant-iam`、`dms-commission`（规则/覆盖管理、Redis 规则缓存、订单事件消费与逆向冲正、双端只读与试算 API）、`dms-distributor`、`dms-order`（含 `dms-app` 的 `MyBatisOutboxEventPublisher`，已清偿 `TD-001`）、`dms-settlement`（见 `011-settlement-ledger-withdrawal-and-payout-flow.md`）与 `dms-integration`（外部集成防腐层，详见 `docs/design-docs/011-integration-acl-callback-and-payout-spi.md`）模块均已实现，并通过自动化测试与集成验收（历史模块独立验收记录保留于 `docs/QUALITY_SCORE.md`：`dms-order` 132/132、`dms-settlement` 376/376、`dms-integration` 260/260、`dms-commission` 449/449，均 0 遗留缺陷）；2026-12-28 分支 `feat/document-query-csv-export`（相对 `main` 基线 `09b6438`，Issue #9 / `013` 设计）已完成 8 类核心单据业务时间字段补齐、开放回调可选时间扩展、全仓统一 `timeField`/`from`/`to`/`sortBy`/`sortDir` 查询白名单、订单行与打款执行单独立分页查询、双端同步流式 UTF-8 BOM CSV 受控导出（限流/审计/防公式注入/PII 脱敏/分销商 `ACTIVE` 准入），最新全量门禁：`make verify-backend` 1205/1205 通过（`dms-common` 62 + `dms-tenant-iam` 146 + `dms-distributor` 110 + `dms-order` 128 + `dms-commission` 197 + `dms-settlement` 119 + `dms-integration` 74 + `dms-app` 369），`make verify-integration` 真实 MySQL + Redis 38/38 通过（含新增 `DocumentTimeQueryMysqlRedisIntegrationTest` 2 与 `DocumentExportSecurityMysqlRedisIntegrationTest` 2），Schema 快照无漂移（迁移脚本 SHA-256 `c196515b39b3075dac7d5704cafe11336f58495457e1f12678e91a52aa5a0592`），执行计划已归档至 `docs/exec-plans/completed/2026-12-28-document-query-and-export.md`；随后经 `codex` 独立集成验收 A1–A5（`:18501/:18502/:18503` 隔离环境，只验不改代码），静态合规/Schema/OpenAPI 全项 PASS、真实 HTTP/DB/Redis 黑盒断言累计 **197/197 PASS**（A2 45 + A3 58 + A4 52 + A5 42，0 阻断/高危/中危缺陷，判定 Passing；验收计划已归档至 `docs/exec-plans/completed/2026-12-28-document-query-and-export-acceptance.md`）；详见 `docs/QUALITY_SCORE.md`）；2026-12-29 当前分支 `feat/frontend-admin-integration`（相对 `main`，Draft PR #12，Issue #11）已完成 `frontend-admin` 后端全量对接（平台端租户/管理员与租户端工作台、分销商/等级、订单/订单行/逆向单、分润规则/试算/明细/冲正、结算账户/流水/提现/打款、业务配置/外部渠道/回调日志/IAM，双通道 RBAC、受控 CSV 导出与通用组件）；首轮独立集成验收捕获 8 项缺陷（B1/M2/M3/M1/M4/L1/L2/L3），已由提交 `507ac97`、`7225189`、`080e835`、`fe03f24`、`5934f62`、`2905e56`、`1abae57` 修复并合入，二次独立集成复测判定 **Passing**（129 PASS / 0 FAIL、0 新增缺陷、5 项非阻断观察）；`frontend-admin` Vitest 为 9 文件 55/55（新增 `rolePermission`/`distributorTrail`/`documentExport` 纯函数与 16 项单测），`demo_seed.sql` 演示种子为 `stl_ledger_entry` 18 行、`stl_withdrawal_request` 3 行、`stl_payout_order` 2 行，`DemoSeedSqlTest` 5/5、后端定向单测 33/33；复测计划与 Spec 已归档至 `docs/exec-plans/completed/2026-12-29-frontend-admin-retest-acceptance.md` 与 `docs/exec-plans/completed/2026-12-29-frontend-admin-retest-acceptance-specs/`（共 6 份）；2026-12-29 分支 `feat/frontend-element-plus`（Issue #13）完成 `frontend-admin` 组件库由 Ant Design Vue 4 全量迁移至 Element Plus（16 分支合流提交 `2921568`，卸载 `ant-design-vue` 与 `@ant-design/icons-vue`，`frontend-admin/src` 零残留），基础范围 `make verify-frontend` 退出码 0（`frontend-admin` type-check + Vitest 9 文件 55/55 + build，`frontend-mobile` type-check + H5 + mp-weixin build）且 Orca 内置浏览器核心页面冒烟全 PASS（console 0 error，Apple HIG 浅色基线正常），执行计划与 Spec 已归档至 `docs/exec-plans/completed/2026-12-29-frontend-element-plus-migration.md` 与 `docs/exec-plans/completed/2026-12-29-frontend-element-plus-migration-specs/`；独立集成验收（A1.1–A3，317 项断言 316 PASS / 1 FAIL Low，判定 Passing）遗留的 2 项 Low 已由 Bug 修复计划 B1–B3 修复（`RuleOverrideSection.vue`/`RuleSimulatePanel.vue` 组合输入框 padding 覆写、`SettlementAccountDetailDrawer.vue` 改 `el-descriptions`），合流 `314a1af`、`c8412af`，`make verify-frontend` 退出码 0，计划与 Spec 已归档至 `docs/exec-plans/completed/2026-12-29-frontend-element-plus-bugfix.md` 与 `docs/exec-plans/completed/2026-12-29-frontend-element-plus-bugfix-specs/`；随后经 `codex` 独立闭环复测（R1.1/R1.2 只读真实浏览器 + R2 门禁，隔离环境 `:18701`–`:18704` 已销毁）：**75/75 PASS**（R1.1 30 + R1.2 45），0 新增缺陷，2 项 Low 修复均确认（`.entry-row`/`.chain-row` padding 10px、输入内宽 42px；`el-descriptions` 2 列带边框、4 项标签、无死样式），判定 Passing，复测计划与 Spec 已归档至 `docs/exec-plans/completed/2026-12-29-frontend-element-plus-bugfix-retest-acceptance.md` 与 `docs/exec-plans/completed/2026-12-29-frontend-element-plus-bugfix-retest-acceptance-specs/`，详见 `docs/QUALITY_SCORE.md`。
- 本仓库资料按 Harness 风格维护；仍标注“待确认/待补充”的内容为未决问题，不代表已批准需求或已实现事实。

## 查询知识时的资料入口

```text
AGENTS.md
ARCHITECTURE.md
GLOSSARY.md
docs/
├── design-docs/
│   ├── index.md
│   ├── core-beliefs.md
│   └── ...
├── exec-plans/
│   ├── active/
│   ├── completed/
│   └── tech-debt-tracker.md
├── generated/
│   └── db-schema.md
├── product-specs/
│   ├── index.md
│   ├── new-user-onboarding.md
│   └── ...
├── references/
│   ├── design-system-reference-llms.txt
│   ├── nixpacks-llms.txt
│   ├── uv-llms.txt
│   └── ...
├── DESIGN.md
├── FRONTEND.md
├── PLANS.md
├── PRODUCT_SENSE.md
├── QUALITY_SCORE.md
├── RELIABILITY.md
└── SECURITY.md
```

`docs/exec-plans/active/` 和 `docs/exec-plans/completed/` 通过 `.gitkeep` 保留在 Git 中；新增计划文件后目录仍需保留。

### 按问题定位文档

| 要查询的内容 | 首要入口 | 使用说明 |
| --- | --- | --- |
| 全局约定、资料地图 | `AGENTS.md` | 先读本文件，再进入具体文档 |
| 领域核心术语定义 | [GLOSSARY.md](GLOSSARY.md) | 统一业务语言与禁用同义词 |
| 系统结构、模块边界、依赖与数据归属 | [ARCHITECTURE.md](ARCHITECTURE.md) | 已确认 8+2 模块架构与协作基线 |
| 设计决策索引 | [docs/design-docs/index.md](docs/design-docs/index.md) | 先查索引，再读对应设计文档 |
| 长期设计信念与取舍原则 | [docs/design-docs/core-beliefs.md](docs/design-docs/core-beliefs.md) | 不替代具体设计决策或产品规格 |
| 当前执行计划与进度 | `docs/exec-plans/active/` | 只把其中的内容视为进行中的工作 |
| 已完成计划、结果与验证记录 | `docs/exec-plans/completed/` | 用于查历史决策和交付证据 |
| 技术债 | [docs/exec-plans/tech-debt-tracker.md](docs/exec-plans/tech-debt-tracker.md) | 查已知问题、影响和下一步 |
| 数据库结构 | [docs/generated/db-schema.md](docs/generated/db-schema.md) | 只作为生成快照读取，不手工修改；由 `make generate-db-schema` 自动生成 |
| 产品需求总览 | [docs/product-specs/index.md](docs/product-specs/index.md) | 先看规格列表和状态 |
| 新用户引导需求 | [docs/product-specs/new-user-onboarding.md](docs/product-specs/new-user-onboarding.md) | 当前为待补模板，需求尚未确认 |
| 外部设计系统、构建工具参考 | `docs/references/` | 包含 `design-system-reference-llms.txt`、`nixpacks-llms.txt`、`uv-llms.txt`；当前均为待补占位，先确认项目是否实际采用 |
| 视觉、交互与内容设计规范 | [docs/DESIGN.md](docs/DESIGN.md) | 项目级设计约定，当前待补充 |
| 前端技术选型与实现约定 | [docs/FRONTEND.md](docs/FRONTEND.md) | 已确认 Vue 3 双端技术栈与后端通道约定 |
| 计划的写法、模板与归档规则 | [docs/PLANS.md](docs/PLANS.md) | 新建或迁移执行计划前必读 |
| 产品判断、优先级与领域背景 | [docs/PRODUCT_SENSE.md](docs/PRODUCT_SENSE.md) | 用户、场景、价值与取舍依据，当前待补充 |
| 质量基线、验收证据与缺口 | [docs/QUALITY_SCORE.md](docs/QUALITY_SCORE.md) | 只记实测结果，未测标 `Not measured` |
| 部署、运维、监控与恢复 | [docs/RELIABILITY.md](docs/RELIABILITY.md) | 已确认三环境同源、双节点拓扑、备份与发布基线 |
| 安全、隐私、权限与敏感数据 | [docs/SECURITY.md](docs/SECURITY.md) | 已确认四通道鉴权、PII 加密、事务与导出安全红线 |

## 查询与判断规则

1. **先索引，后细节。** 对设计决策和产品需求，先查 `index.md`；对执行状态，先查 `docs/exec-plans/active/`；不要直接假设某个文件或能力存在。
2. **区分事实来源。**
   - 当前已实现的行为：源码、配置、迁移文件，以及由其生成的 `docs/generated/db-schema.md`。
   - 已确认的目标行为：状态为 `Approved` 的产品规格或设计文档。
   - 进行中的工作：`docs/exec-plans/active/` 中的计划。
   - 未决内容：标为“待确认/待补充”的条目，不得当成需求或实现事实。
3. **文档冲突不要静默选择。** 对比状态、更新日期和关联提交/Issue，明确记录冲突并修正权威文档；无法判断时向负责人确认。
4. **代码与约束冲突按风险报告。** `docs/SECURITY.md` 中的安全基线优先于实现便利；若实现违反它，应视为待修复问题，而不是反向改写安全要求。
5. **资料缺失就说明缺失。** 先给出最接近的文档入口和已知事实，再把缺失项记录到对应文档；不要编造未确认的架构、产品规则或数据库结构。
6. **生成物不手改与 Schema 门禁。** `docs/generated/db-schema.md` 必须由实际 Flyway 迁移脚本经命令自动生成；变更表结构必须同步重生成该快照并通过 Schema 门禁校验无漂移。
7. **持久层与模块边界红线。** 严禁跨模块直查或修改对方数据库表；数据库查询 100% 参数化，严禁拼接 SQL 或使用 `${...}`；严禁在数据库事务内发起同步外部 HTTP 请求。
8. **验证闭环与实测留痕。** 声称“完成”前必须运行统一一键验证入口（如 `make verify`），并将实测命令与结果登记到 `docs/QUALITY_SCORE.md`；未验证项如实标为 `Not measured`。
9. **避免复制粘贴。** 每个主题保留一个权威文档，其他位置只链接它并说明差异。

## 常见任务的最短查阅路径

- **新功能或需求变更：** `docs/product-specs/index.md` → 对应规格 → `docs/design-docs/index.md` → `ARCHITECTURE.md` → `docs/SECURITY.md` → `docs/QUALITY_SCORE.md` → `docs/PLANS.md`。
- **缺陷修复：** `docs/exec-plans/active/` / `completed/` → `ARCHITECTURE.md` → 源码与测试 → `docs/QUALITY_SCORE.md`；涉及数据时查 `docs/generated/db-schema.md`。
- **前端或交互改动：** `docs/DESIGN.md` → `docs/FRONTEND.md` → 对应产品规格 → `docs/QUALITY_SCORE.md`。
- **部署、备份或故障处理：** `docs/RELIABILITY.md` → `docs/SECURITY.md` → `docs/generated/db-schema.md`。

## 资料维护约定

- 架构、产品、设计、前端、质量、可靠性或安全约束发生变化时，在同一次改动中更新对应权威文档。
- 执行计划使用 `YYYY-MM-DD-<short-slug>.md` 命名；完成后先补充结果和验证证据，再从 `active/` 移到 `completed/`。
- 明确暂缓的已知问题记入 `docs/exec-plans/tech-debt-tracker.md`，写清影响、状态和下一步；解决时附上验证结果。
- `docs/references/` 中的参考文件补充来源 URL、版本/提交和获取日期；未被项目采用的参考必须明确标注。
- 文档、日志和示例中不得出现真实密钥、token、密码、`.env` 值或敏感个人数据。
- 当占位内容被真实事实替代时，同步更新本文件中的“当前状态”和相关索引。
