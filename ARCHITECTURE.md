# Architecture

> 职责：记录已确认的系统结构、模块边界、依赖关系、数据归属与运行拓扑。
> 当前状态：已确认核心架构、技术栈与模块边界基线（确认日期：2026-12-26，基线日期：2026-12-28）；已初始化 8 模块后端骨架、Flyway `V1__init_schema.sql`（26 张核心表）、自动化门禁与双端 Vue 3 前端骨架；`dms-tenant-iam`、`dms-commission`（已实现完整规则/覆盖管理、Redis 规则缓存、订单事件消费与逆向冲正、双端只读与试算 API）、`dms-distributor`、`dms-order`、`dms-settlement`（见 [011-settlement-ledger-withdrawal-and-payout-flow.md](docs/design-docs/011-settlement-ledger-withdrawal-and-payout-flow.md)）与 `dms-integration`（外部集成防腐层，详见 [011-integration-acl-callback-and-payout-spi.md](docs/design-docs/011-integration-acl-callback-and-payout-spi.md)）已实现并通过自动化测试与集成验收（2026-12-28 当前工作树 `feat/commission-module` 完成 `dms-commission` 应用层与全仓 Outbox 异步闭环后，`make verify-backend` 1097/1097 后端测试通过（`dms-common` 38 + `dms-tenant-iam` 146 + `dms-distributor` 110 + `dms-order` 110 + `dms-commission` 193 + `dms-settlement` 107 + `dms-integration` 73 + `dms-app` 320）+ 双端前端构建通过、Schema 生成无漂移（迁移脚本 SHA-256 `2fd2c852098c3d3095d32a18e6e992bb2b8c1138d12e0bd9ea6391803221d404`）；`make verify-integration` 真实 MySQL + Redis 34/34 通过（见 [docs/QUALITY_SCORE.md](docs/QUALITY_SCORE.md)）；`dms-app` 托管 `MyBatisOutboxEventPublisher`（已清偿 `TD-001`）、`OutboxEventDispatcher`（ShedLock 拉取、多消费者广播、5 档退避与死信标记）、3 个 Outbox 桥接消费者（`OrderToCommissionOutboxConsumer`、`CommissionToSettlementOutboxConsumer`、`OrderSettledToDistributorUpgradeOutboxConsumer`）、双端 Commission Controller（`TenantCommissionController`、`DistributorCommissionController`）、`OrderSettlementScheduler`（ShedLock）、`PayoutQueryScheduler`（ShedLock）、默认 `PayoutChannelPort` 装配、开放回调验签/租户渠道治理装配与 `IamWebMvcConfig` 可配置 CORS（`dms.cors.allowed-origin-patterns`，仅 `/api/**` 白名单）；`dms-order` 经 `codex` 独立 HTTP/DB 验收 132/132 PASS（D1–D4 修复后 R1–R5 定向复测，0 遗留缺陷）；`dms-settlement` 经 `codex` 独立 HTTP/DB 黑盒验收 376/376 PASS（D1 修复后 R1 定向复测全绿，0 遗留缺陷，判定 Passing）；`dms-integration` 经 `codex` 独立 HTTP/DB 验收 260/260 PASS（D1 修复后 R1 定向复测，0 遗留缺陷，判定 Passing）；`dms-commission` 经 `codex` 独立 HTTP/DB/Redis 黑盒验收 449/449 PASS（A1–A9 全部通过，0 阻断/高危/中危缺陷，判定 Passing；3 项观察已修复并经 R1 定向复测正式关闭，0 遗留缺陷，验收计划已归档）；详见 [docs/QUALITY_SCORE.md](docs/QUALITY_SCORE.md)）。

## 已知仓库事实与已确认基线

| 项目 | 当前事实 / 已确认结论 |
| --- | --- |
| 仓库名 | `ld-distro-dms`（多租户 B2B2C 多级分销商管理系统） |
| 许可证 | Apache License 2.0 |
| 后端技术栈 | Java 21 (LTS) + Spring Boot 3.4.x + Maven 多模块 + MySQL 8.0 + MyBatis-Plus 3.5.x + Flyway + Sa-Token + Redis (Redisson) + ShedLock（详见 [004-tech-stack-and-infrastructure.md](docs/design-docs/004-tech-stack-and-infrastructure.md)） |
| 前端技术栈 | Vue 3 + Vite + TypeScript + Pinia + pnpm（PC：`Ant Design Vue`；移动端：`uni-app CLI + Wot Design Uni`），详见 [docs/FRONTEND.md](docs/FRONTEND.md) |
| 领域术语表 | [GLOSSARY.md](GLOSSARY.md) |
| 源码 / 构建 | 已初始化：后端 Maven 8 模块骨架（`dms-common` 等 8 模块）、`dms-app` 启动配置与迁移脚本；`frontend-admin`、`frontend-mobile` 基础骨架；统一验证入口 `make verify` |

## 系统上下文与定位

- **业务定位**：SaaS 多租户 B2B2C 推客/代销分佣平台，负责多级分销商网络管理、正逆向分销订单管理、多级分润计算引擎以及分销商结算账务与提现。
- **系统边界**：本系统仅拥有分销商、层级关系、归因快照、分销正逆向订单、分润与结算账户的权威数据。商品主数据、主商城交易与履约、三方支付与打款通道均视为外部系统，统一通过集成防腐层（`dms-integration`）接入。

## 模块与依赖

架构形态采用 **Java 模块化单体（8 个后端子模块）+ 2 套前端工程**，详见 [001-modular-monolith-and-module-boundaries.md](docs/design-docs/001-modular-monolith-and-module-boundaries.md)。

### 后端模块清单

| 层级 | 模块名 | 职责边界 | 数据归属 |
| --- | --- | --- | --- |
| 支撑层 | `dms-common` | 通用值对象（Money、TenantId）、统一异常与错误码、共享密码策略与密码服务（`PasswordService`/`PasswordPolicy`）、幂等与审计工具、Outbox 基础设施与通用事件消费幂等表（`cmn_event_consume_log`） | 通用事件基础设施表（`cmn_outbox_event`、`cmn_event_consume_log`、`shedlock`） |
| 支撑层 | `dms-tenant-iam` | SaaS 租户生命周期、租户上下文隔离、平台/租户/分销商身份认证与 RBAC；保留 `LoginAttemptService` 并通过 `LoginAttemptFacade` 对外复用 | 租户、账号、角色权限表 |
| 核心域 | `dms-distributor` | 分销商入驻/审核/状态、等级体系与晋升、多级关系树、移线记录、归因快照查询 Facade（仅依赖 `dms-common` + `dms-tenant-iam`，通过 `DistributorTerminationGuard` SPI 与 Outbox 事件解耦，详见 [009-distributor-hierarchy-auth-and-upgrade.md](docs/design-docs/009-distributor-hierarchy-auth-and-upgrade.md)） | 分销商、层级树、等级、关系变更史 |
| 核心域 | `dms-order` | 正向分销订单与逆向订单管理、订单行（SKU 实付，不含运费）、归因快照固化、可退金额校验、履约节点推进与 `T+N` 定时结算（单向依赖 `dms-common` + `dms-tenant-iam` + `dms-distributor`，已通过独立 HTTP/DB 验收，详见 [010-order-lifecycle-snapshot-and-reverse-flow.md](docs/design-docs/010-order-lifecycle-snapshot-and-reverse-flow.md)） | 分销订单、订单行、归因快照、逆向单 |
| 核心域 | `dms-commission` | 分润规则（多级分佣 + 等级极差策略、外部 SKU/类目覆盖）管理、纯内存试算、Redis 规则整包缓存（`dms:commission:active-rule:{tenantId}`）、订单事件消费（`DistributionOrderCreated`/`DistributionOrderSettled`/`ReverseOrderRefunded`）与逆向冲正、双端只读查询（规则/覆盖管理、幂等消费、按单聚合下游事件；仅依赖 `dms-common` + `dms-tenant-iam`，详见 [012-commission-rule-application-and-outbox-pipeline.md](docs/design-docs/012-commission-rule-application-and-outbox-pipeline.md)） | 分润规则、分润单、分润明细、冲正单 |
| 核心域 | `dms-settlement` | 结算账户（冻结/可提现/待抵扣欠款）、四桶分账本与逆向冲正、负余额自动抵扣、人工核销、提现审批、两阶段非事务打款编排与超时查单收敛（仅依赖 `dms-common` + `dms-tenant-iam` + `dms-distributor`，详见 [011-settlement-ledger-withdrawal-and-payout-flow.md](docs/design-docs/011-settlement-ledger-withdrawal-and-payout-flow.md)） | 结算账户、账本流水、提现单、打款单 |
| 集成层 | `dms-integration` | 外部防腐层（ACL）：`/api/open/v1/**` 开放回调验签/防重放/幂等管道与 7 命令路由、租户渠道配置与密钥生命周期治理、回调日志只读查询、出站打款三态 SPI（非生产 `SimulatedPayoutChannelAdapter`，不接入真实三方网关；仅依赖 `dms-common` + `dms-tenant-iam` + `dms-order`，详见 [011-integration-acl-callback-and-payout-spi.md](docs/design-docs/011-integration-acl-callback-and-payout-spi.md)） | 外部回调日志、渠道配置与映射 |
| 装配层 | `dms-app` | Spring Boot 启动装配、4 通道 API 入口（`/api/platform/**`、`/api/tenant/**`、`/api/distributor/**`、`/api/open/**`）、双端只读订单/结算/分润 Controller（`TenantCommissionController` 15 端点与 `DistributorCommissionController`）、`MyBatisOutboxEventPublisher`（Outbox 持久化）、`OutboxEventDispatcher`（ShedLock 每 2s 拉取、多消费者广播、5 档退避与死信标记）及 3 个 Outbox 桥接消费者（`OrderToCommissionOutboxConsumer`、`CommissionToSettlementOutboxConsumer`、`OrderSettledToDistributorUpgradeOutboxConsumer`，串联订单 → 分润 → 结算 & 自动晋升）、`IamWebMvcConfig` 可配置 CORS（`dms.cors.allowed-origin-patterns`，仅 `/api/**` 白名单）、`OrderSettlementScheduler`（ShedLock 定时结算）、`PayoutQueryScheduler`（ShedLock 超时查单）、默认 `PayoutChannelPort` 装配与开放回调验签/租户渠道治理装配 | 经 `cmn_outbox_event` 写 Outbox 事件（无独立业务表归属） |

### 跨模块依赖与协作约定

- **严禁循环依赖，严禁跨模块直接访问对方数据库表。**
- **同步只读 / 快照查询**：走目标模块对外暴露的 Java Facade API（例如 `dms-order` 落单时调用 `dms-distributor` 生成归因快照）。
- **跨模块状态推进**：通过 **MySQL 本地事务事件表（Domain Event / Outbox，`cmn_outbox_event`）** 异步解耦驱动，消费方强制幂等，通用消费幂等由 `cmn_event_consume_log` 按 `(tenant_id, consumer_group, event_key)` 唯一去重。
- **分销商模块解耦**：`dms-distributor` 仅依赖 `dms-common` 与 `dms-tenant-iam`；审核通过写 `DistributorActivated` Outbox 事件，清退前置校验通过装配层桥接的 `DistributorTerminationGuard` SPI 实现，不直接依赖 `dms-settlement`。
- **核心正逆向事件流**（详见 [003-order-item-commission-and-negative-balance-reversal.md](docs/design-docs/003-order-item-commission-and-negative-balance-reversal.md)）：
  1. 正向支付：`dms-integration` → `dms-order`（落正向单 + 固化归因快照）→ 事件 → `dms-commission`（订单行粒度算待结算分润）→ 事件 → `dms-settlement`（入冻结余额）。
  2. 过售后期结算：`dms-order`（确认完结）→ 事件 → `dms-commission`（置为已结算）→ 事件 → `dms-settlement`（冻结转可提现，有欠款优先抵扣）。
  3. 逆向退款：`dms-integration` → `dms-order`（落逆向单 + 校验可退）→ 事件 → `dms-commission`（按行精准或占比分摊生成分润冲正）→ 事件 → `dms-settlement`（扣冻结或可提现，允许产生待抵扣欠款）。

## 数据归属与存储

- **主存储与缓存**：**MySQL 8.0**（持久化与 Outbox 事件）+ **Redis / Redisson**（多端登录态、登录防爆破、分润规则缓存、租户级分布式锁）。一期不引入独立 MQ 与 XXL-JOB，定时任务采用 **Spring `@Scheduled` + ShedLock**。
- **多租户隔离**：采用 **共享库共享表 + 全业务表强制 `tenant_id` 逻辑隔离**（`MyBatisPlusConfig` 依次注册 `TenantLineInnerInterceptor`、`PaginationInnerInterceptor`（`Page<T>` 参数化分页）与 `OptimisticLockerInnerInterceptor`），详见 [002-saas-shared-db-tenant-isolation.md](docs/design-docs/002-saas-shared-db-tenant-isolation.md)。
- **数据底线**：金额字段统一使用 `BIGINT`（单位：分）并由 `dms-common` 的 `Money` 值对象封装；业务主键统一采用雪花算法 `BIGINT` ID。
- **数据库迁移与快照**：采用 **Flyway** 管理版本化 DDL 迁移（`V1__init_schema.sql`，26 张核心表）；数据库结构快照由实际 schema 通过 `make generate-db-schema` 生成至 [docs/generated/db-schema.md](docs/generated/db-schema.md)。

## 部署与运行拓扑

待确认：本地开发、测试、生产环境拓扑与中间件清单。运行与运维约定见 [docs/RELIABILITY.md](docs/RELIABILITY.md)。

## 架构决策记录

架构级取舍统一登记在 [docs/design-docs/index.md](docs/design-docs/index.md)，长期设计信念见 [docs/design-docs/core-beliefs.md](docs/design-docs/core-beliefs.md)。

## 维护规则

- 只在技术选型或结构被明确确认后，把“待确认”替换为事实，并写明依据或关联决策文档。
- 架构变化时同步更新本文件、相关设计文档和 [docs/QUALITY_SCORE.md](docs/QUALITY_SCORE.md)。
