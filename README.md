# ld-distro-dms

多租户 SaaS B2B2C 多级分销商管理系统，聚焦**多级分销商网络、正逆向分销订单管理、多级分润引擎与结算账务提现**；商品主数据、主商城交易履约与三方打款通道通过防腐层对接外部系统。

## 核心能力

- **多级分销商网络**：支持入驻审核、等级体系与结算驱动自动晋升、物化路径树形关系、人工移线（防环、整棵子树跟随）以及冻结/清退治理（清退直属下级自动上移）。
- **正逆向分销订单**：下单固化不可变归因快照（隔离后续移线与调级影响），按**订单行（SKU 实付金额，不含运费）**粒度核算分润；支持 `T+N` 售后期自动结算与逆向三态（`PROCESSING` 结算挂起 / `REFUNDED` 正式冲正 / `CLOSED` 解除挂起）。
- **多级分润与冲正**：支持直推/间推多级比例与等级极差可插拔策略、外部 SKU/类目分润覆盖、部分退款按行精准冲正或按实付占比分摊冲正。
- **结算账务与提现风控**：四非负余额列（冻结、可提现、提现中冻结、待抵扣欠款）+ Append-Only 幂等流水账本；已提现佣金逆向冲正自动转为待抵扣欠款并优先抵扣；打款通道超时强制查单防重。
- **SaaS 多租户与四通道隔离**：MySQL 共享库表 `tenant_id` 逻辑隔离；分离 `/api/platform/**`、`/api/tenant/**`、`/api/distributor/**` 与 `/api/open/**`（HMAC 签名与防重放）四套接口通道。
- **单据查询与受控导出**：8 类核心业务单据/流水补齐业务时间字段，统一 `timeField`/`from`/`to`/`sortBy`/`sortDir` 白名单查询；支持租户与分销商双通道同步流式 UTF-8 BOM CSV 导出（93 天时间窗、行数预检、限流、防公式注入、PII 脱敏与结构化审计日志）。

## 技术栈

| 端 / 层级 | 技术选型 |
| --- | --- |
| **后端（模块化单体）** | Java 21 (LTS)、Spring Boot 3.4、Maven 多模块、MySQL 8.0、MyBatis-Plus 3.5、Flyway、Sa-Token、Redis (Redisson)、ShedLock、SpringDoc OpenAPI 3 |
| **PC 管理端（`frontend-admin`）** | Vue 3、Vite、TypeScript、Element Plus、Pinia、Vue Router、Axios |
| **移动端 / 小程序（`frontend-mobile`）** | uni-app（Vue 3 + Vite + TypeScript CLI）、Wot Design Uni、Pinia（支持 H5 与微信小程序编译） |

## 仓库结构

```text
ld-distro-dms/
├── dms-common/              # 通用值对象（Money 分）、TenantContext、BaseEntity、Outbox 基础设施
├── dms-tenant-iam/          # SaaS 租户、租户业务规则配置与 RBAC 权限
├── dms-distributor/         # 分销商、等级、物化路径关系树与归因快照 Facade
├── dms-order/               # 正向分销订单、订单行、归因快照与逆向售后单
├── dms-commission/          # 分润规则、SKU/类目覆盖、Redis 规则缓存、分润明细与冲正流水
├── dms-settlement/          # 结算账户、资金流水账本、提现申请与打款执行单
├── dms-integration/         # 外部商城/ERP 回调与三方打款通道防腐层（ACL）
├── dms-app/                 # Spring Boot 装配（含 OutboxEventDispatcher、事件桥接消费者、双端 Controller 与 CORS）、V1__init_schema.sql、db/demo/ 与自动化门禁测试
├── frontend-admin/          # Vue 3 PC 管理端（平台超管 + 租户运营后台）
├── frontend-mobile/         # uni-app H5 / 微信小程序（分销商工作台）
├── scripts/                 # Schema 快照自动生成脚本（generate-db-schema.mjs）
├── docs/                    # 设计决策 ADR、产品规格、安全/可靠性/质量文档与自动生成 Schema 快照
├── deploy/                  # Dockerfile、Nginx 反代、本地仿真与单机生产 Compose、frp 模板与发布手册（见 deploy/README.md）
├── Makefile                 # 统一验证、Schema 生成、本地演示/仿真与镜像构建入口
├── docker-compose.demo.yml  # 本地 MySQL 8.0 + Redis 仿真/演示编排
└── .env.example             # 环境变量占位模板（严禁提交真实 .env）
```

## 快速开始

### 环境要求

- **JDK 21** + **Maven 3.10+**
- **Node.js 24+** + **pnpm 11+**
- **Docker / Docker Compose**（仅运行 `make demo-up` 或本地仿真库时需要）

### 常用命令

```bash
# 1. 复制本地环境变量占位模板（按需填写本地值，严禁提交 .env）
cp .env.example .env

# 2. 从 V1__init_schema.sql 重新生成数据库结构快照（docs/generated/db-schema.md）
make generate-db-schema

# 3. 由 scripts/generate-demo-seed.mjs 确定性生成演示种子（dms-app/src/main/resources/db/demo/demo_seed.sql）
make generate-demo-seed
# 校验已提交的 demo_seed.sql 与生成器输出一致（已纳入 make verify）
make verify-demo-seed

# 4. 后端全模块编译与自动化门禁测试（Schema 门禁 + 架构守卫 + 单元测试）
make verify-backend

# 5. 双端前端依赖安装、类型检查与构建（Admin + Mobile H5 + 微信小程序）
make verify-frontend

# 6. 一键全量验证（Schema 生成 + 种子校验 + 后端测试 + 双端前端构建）
make verify

# 7. 启动本地演示数据库/Redis 并导入隔离的 db/demo/demo_seed.sql（2 个租户：2 级/3 级分销；吉利/领克/极氪 4S 店商品；租户 1 480 单、租户 2 560 单，覆盖 2026-07~2026-12、全状态订单/逆向单/分润/提现/打款/回调，需先启动 Docker；旧演示库因 ID 段调整需重建后导入）
make demo-up

# 8. 本地容器仿真（与生产一致的 MySQL 8.0 + Redis + Nginx 反代，访问 http://127.0.0.1:10020/；停止用 make local-down）
make local-up
```

单机生产部署（`192.168.0.200:10020` + frp/ECS `:10020`）、镜像构建/推送/离线交付与 30 秒发布/回滚流程见 [deploy/README.md](deploy/README.md)。

### 关键配置项

以下配置项可通过 `application.yml` 或环境变量覆盖（生产环境敏感项由外部注入，禁止写入仓库）：

| 配置项 | 默认值 | 说明 |
| --- | --- | --- |
| `dms.commission.max-total-rate-bps` | `5000` | 单行总佣金率封顶（万分比，硬上限 `< 10000`） |
| `dms.commission.active-rule-cache-ttl-seconds` | `600` | 生效规则整包缓存 TTL（秒） |
| `dms.commission.empty-rule-cache-ttl-seconds` | `60` | 无规则空占位缓存 TTL（秒） |
| `dms.outbox.dispatcher.enabled` | `true` | Outbox 派发器开关 |
| `dms.outbox.dispatcher.fixed-delay-ms` | `2000` | Outbox 轮询间隔（毫秒） |
| `dms.outbox.dispatcher.batch-size` | `100` | 每轮拉取事件批量大小 |
| `dms.outbox.dispatcher.max-retries` | `5` | 退避重试上限（5 档：10s/30s/120s/600s/1800s，超限转 `FAILED`） |
| `dms.cors.allowed-origin-patterns` | 开发默认 `http://localhost:*` / `http://127.0.0.1:*`；生产默认空（拒绝全部来源，经 `DMS_CORS_ALLOWED_ORIGIN_PATTERNS` 注入） | 仅 `/api/**` 白名单，不允许 `*` 通配与携带凭证 |
| `dms.export.rate-limit.tenant-seconds` | `10` | 租户端导出频次限流窗口（秒） |
| `dms.export.rate-limit.distributor-seconds` | `60` | 分销商端导出频次限流窗口（秒） |
| `dms.export.max-rows.tenant` | `10000` | 租户端单次导出行数上限 |
| `dms.export.max-rows.distributor` | `2000` | 分销商端单次导出行数上限 |

## 文档导航

所有设计与工程规范均采用单一权威来源维护，查阅请先从索引进入：

- **全局工作约定与资料地图**：[AGENTS.md](AGENTS.md)
- **领域核心术语表**：[GLOSSARY.md](GLOSSARY.md)
- **系统架构与模块边界**：[ARCHITECTURE.md](ARCHITECTURE.md)
- **核心业务流程规格（含流程图）**：[docs/product-specs/core-business-flows.md](docs/product-specs/core-business-flows.md)
- **架构决策记录（ADR 001~014）**：[docs/design-docs/index.md](docs/design-docs/index.md)
- **单机部署与发布手册**：[deploy/README.md](deploy/README.md)
- **数据库物理结构快照（自动生成）**：[docs/generated/db-schema.md](docs/generated/db-schema.md)
- **前端工程约定**：[docs/FRONTEND.md](docs/FRONTEND.md)
- **安全与隐私基线**：[docs/SECURITY.md](docs/SECURITY.md)
- **部署、备份与可靠性基线**：[docs/RELIABILITY.md](docs/RELIABILITY.md)
- **质量基线与实测验证记录**：[docs/QUALITY_SCORE.md](docs/QUALITY_SCORE.md)
- **执行计划与独立验收归档**：[docs/exec-plans/completed/](docs/exec-plans/completed/)（含 Issue #11 `frontend-admin` 实现、首轮验收、缺陷修复与二次复测，Issue #13 `frontend-admin` 由 Ant Design Vue 4 全量迁移至 Element Plus 及其验收、Bug 修复与闭环复测计划及子任务 Spec，以及 Issue #15 运维基线、Favicon 404 治理与全仓文档一致性计划及其子任务 Spec）；当前无进行中的执行计划，`docs/exec-plans/active/` 保留占位

## 许可证

本项目基于 [Apache License 2.0](LICENSE) 开源。
