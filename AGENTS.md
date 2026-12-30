# AGENTS.md

本文件是 `ld-distro-dms` 的仓库级工作约定和知识入口。查询项目知识时，先按下面的结构定位资料，再读取对应文档；不要只凭仓库名、文件名或经验猜测。

## 当前状态

- 基线日期：2026-12-30
- 架构与技术栈：SaaS 多租户 B2B2C 多级分销商管理系统；后端 Java 21 + Spring Boot 3.5 + Maven 10 模块化单体 + MySQL 8.0 + MyBatis-Plus + Flyway + Sa-Token + Redis，并接入通用 AI 基础库 `cxl-ai-copilot-kit`（见 ADR `015`）；前端 Vue 3（`frontend-admin` PC 管理端采用 Element Plus + `@cxl-ai/ai-assistant-core` / `@cxl-ai/ai-assistant-vue`，`frontend-mobile` 采用 uni-app H5/小程序）。
- 当前阶段：**未上线（V1 迁移可压平为单一 `V1__init_schema.sql`，与 `db/demo/` 物理隔离；一旦发布生产，严禁修改任何已发布迁移脚本，一律追加 `V2+`）**。
- 已完成文档与工程基线：领域术语表（`GLOSSARY.md`）、10 模块架构（原 8 个业务/支撑模块 + `dms-assistant`、`dms-agent` 两个 AI 薄适配模块，见 `ARCHITECTURE.md`）、16 份架构决策（`docs/design-docs/001~015`，含两份并列 `011-`、运维基线 `014-ops-baseline-and-single-node-deployment.md` 与 AI 基础库接入 `015-cxl-ai-copilot-kit-integration.md`）、核心业务流程规格（`docs/product-specs/core-business-flows.md`）、Apple HIG 视觉与交互基线（`docs/DESIGN.md`）、前端/安全/可靠性基线；`main` 已合入原 8 模块业务后端、26 张核心表基线（`V1__init_schema.sql`）与双端 Vue 3 前端；当前分支（Draft PR #25，Issue #24，尚未合入 `main`）扩展为 10 模块后端（`dms-common`、`dms-tenant-iam`、`dms-distributor`、`dms-order`、`dms-commission`、`dms-settlement`、`dms-integration`、`dms-assistant`、`dms-agent` 与 `dms-app` 装配），Flyway `V1__init_schema.sql` 压平为 **31 张核心表**（含 `cmn_audit_log` 操作审计日志表、4 张 AI 相关表 `ai_assistant_session` / `ai_assistant_message` / `agt_oauth_client` / `agt_oauth_grant` 与 `tnt_user.token_version`）、`db/demo/` 演示种子（由 `scripts/generate-demo-seed.mjs` 确定性生成：2 个租户分别 2 级/3 级分销，领克/极氪 4S 店商品，租户 1 480 单 + 租户 2 560 单、时间跨度 2026-07~2026-12，覆盖全状态订单/逆向单（约 5%）/分润/冲正/账户流水/提现/打款/回调与审计样本，两租户业务数据互不重复；`make generate-demo-seed` 重新生成，`make verify-demo-seed` 校验生成物一致）、Schema 快照生成脚本与门禁测试，以及双端 Vue 3 前端（`frontend-admin` 已全量对接并完成 Element Plus 迁移，`frontend-mobile` 骨架就绪）；Issue #9 受控 CSV 导出（`013`）、Issue #11 `frontend-admin` 全量对接与二次独立复测 Passing（129 PASS / 0 FAIL）、Issue #13 Element Plus 全量迁移（提交 `2921568`）与缺陷修复闭环复测（75/75 PASS）均已合入并归档至 `docs/exec-plans/completed/`；Issue #15 运维基线：`192.168.0.200:10020` 单机 Docker Compose + frp/阿里云 ECS `:10020` 外网透传、单槽 30 秒发布与自动回滚、本地容器仿真 `make local-up` 与发布手册 `deploy/README.md`（见 ADR `014` 与 `docs/RELIABILITY.md`），计划与子任务 Spec 已归档至 `docs/exec-plans/completed/`，`TD-002` 已关闭；真实 `192.168.0.200` 生产机部署、生产 `linux/amd64` 镜像本机构建与全页面深链/非 Chromium/移动端真实浏览器 E2E 仍为 `Not measured`，详见 `docs/QUALITY_SCORE.md`。
- Issue #24（Draft PR #25，尚未合入 `main`）已全量接入 `cxl-ai-copilot-kit`：后端新增 `dms-assistant`（应用内帮助助手 L0 薄适配）与 `dms-agent`（外部智能体 MCP 网关与 OAuth 2.1 委托授权 L1 薄适配），`V1__init_schema.sql` 压平为 31 表，前端落地应用内帮助助手右侧抽屉、`/oauth/consent`、`/tenant/profile/agent-grants` 与操作日志 `agent` 通道筛选，Nginx 精确透传 OAuth/MCP 端点且不劫持 `/oauth/consent`，Docker 改为 BuildKit `cxl_kit` 容器内编译，详见 `docs/design-docs/015-cxl-ai-copilot-kit-integration.md`；2026-12-30 独立集成验收（A0–A10）判定 **Failing**（220 PASS / 22 FAIL，2 High + 1 Medium 真实产品缺陷），随后验收缺陷修复 B1–B7 完成（D1 异常映射、D-A7-02/D-A9-01 19 位 grant id、D2/D-A8-01 平台 audience 隔离及 Low-1/Low-2/Low-4），`make verify` 退出码 0（后端 1426/1426、`frontend-admin` Vitest 109/109），随后 2026-12-30 定向复测 R0–R9 判定 **Passing**（424 断言 420 PASS / 4 FAIL 为 R5 停用租户 401 vs 403 Low 口径观察，0 Blocker/High/Medium；D1、D-A7-02/D-A9-01、D2/D-A8-01 与 Low-1/Low-2/Low-4 在真实 MySQL/Redis/无痕 Chromium 隔离环境全部验证闭环，隔离环境已销毁 0 残留），随后 F1 修复停用租户 AI 入口状态码 `401→403/40302`（`DmsPrincipalResolver` 抛 `TENANT_SUSPENDED`、宿主 `DmsAgentTenantInterceptor` 覆盖 `/mcp` 与 `/api/agent/tools/**`，`make verify` 退出码 0、后端 1431/1431、`frontend-admin` Vitest 109/109），R5 Low 口径观察已关闭；F1 修复独立集成验收 F1-A 判定 **Passing**（93 项 92 PASS / 1 FAIL 为 RB12 低危口径观察 O-F1A-01，0 Blocker/High/Medium；5 个 AI 入口停用租户 403/40302 实测闭环、无效/撤销/停用账号仍 401、RBAC 仍 403、集成测试 43/43、隔离环境销毁 0 残留）；详见已完成计划 `docs/exec-plans/completed/2026-12-30-cxl-ai-copilot-kit-integration.md`（含 26 份子任务 Spec）、验收计划 `docs/exec-plans/completed/2026-12-30-cxl-ai-copilot-kit-acceptance.md`、修复计划 `docs/exec-plans/completed/2026-12-30-cxl-ai-copilot-kit-acceptance-bugfix.md`、复测计划 `docs/exec-plans/completed/2026-12-30-cxl-ai-copilot-kit-retest-acceptance.md`、停用租户 403 修复计划 `docs/exec-plans/completed/2026-12-30-cxl-ai-copilot-kit-suspended-tenant-403-fix.md` 与 F1 独立验收计划 `docs/exec-plans/completed/2026-12-30-cxl-ai-copilot-kit-suspended-tenant-403-acceptance.md`；最新全量门禁与实测数据以 `docs/QUALITY_SCORE.md` 登记为准。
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
| 系统结构、模块边界、依赖与数据归属 | [ARCHITECTURE.md](ARCHITECTURE.md) | 已确认 10 模块架构（含两个 AI 薄适配模块）与协作基线，见 ADR `015` |
| 设计决策索引 | [docs/design-docs/index.md](docs/design-docs/index.md) | 先查索引，再读对应设计文档 |
| 长期设计信念与取舍原则 | [docs/design-docs/core-beliefs.md](docs/design-docs/core-beliefs.md) | 不替代具体设计决策或产品规格 |
| 当前执行计划与进度 | `docs/exec-plans/active/` | 只把其中的内容视为进行中的工作 |
| 已完成计划、结果与验证记录 | `docs/exec-plans/completed/` | 用于查历史决策和交付证据 |
| 技术债 | [docs/exec-plans/tech-debt-tracker.md](docs/exec-plans/tech-debt-tracker.md) | 查已知问题、影响和下一步 |
| 数据库结构 | [docs/generated/db-schema.md](docs/generated/db-schema.md) | 只作为生成快照读取，不手工修改；由 `make generate-db-schema` 自动生成 |
| 产品需求总览 | [docs/product-specs/index.md](docs/product-specs/index.md) | 先看规格列表和状态 |
| 新用户引导需求 | [docs/product-specs/new-user-onboarding.md](docs/product-specs/new-user-onboarding.md) | 当前为待补模板，需求尚未确认 |
| 外部设计系统、构建工具参考 | `docs/references/` | `design-system-reference-llms.txt` 指向 `docs/DESIGN.md` 与 Element Plus / Wot Design Uni；`nixpacks-llms.txt`、`uv-llms.txt` 已标注 `Not Adopted` |
| 视觉、交互与内容设计规范 | [docs/DESIGN.md](docs/DESIGN.md) | 已确认 Apple HIG 浅色视觉与交互基线 |
| 前端技术选型与实现约定 | [docs/FRONTEND.md](docs/FRONTEND.md) | 已确认 Vue 3 双端技术栈与后端通道约定 |
| 计划的写法、模板与归档规则 | [docs/PLANS.md](docs/PLANS.md) | 新建或迁移执行计划前必读 |
| 产品判断、优先级与领域背景 | [docs/PRODUCT_SENSE.md](docs/PRODUCT_SENSE.md) | 已链接确认的核心业务流程规格；商业定位、角色与优先级仍待确认 |
| 质量基线、验收证据与缺口 | [docs/QUALITY_SCORE.md](docs/QUALITY_SCORE.md) | 只记实测结果，未测标 `Not measured` |
| 部署、运维、监控与恢复 | [docs/RELIABILITY.md](docs/RELIABILITY.md) | 已确认三环境同源、`192.168.0.200:10020` 单机 Docker Compose + frp/ECS `:10020` 基线、备份与单槽发布/回滚流程（另见 `deploy/README.md`） |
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
