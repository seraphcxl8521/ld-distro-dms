# Architecture

> 职责：记录已确认的系统结构、模块边界、依赖关系、数据归属与运行拓扑。
> 当前状态：已确认核心架构、技术栈与模块边界基线（确认日期：2026-12-26）；已初始化 8 模块后端骨架、Flyway `V1__init_schema.sql`（25 张核心表）、自动化门禁与双端 Vue 3 前端骨架，业务功能尚未实现。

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
| 支撑层 | `dms-common` | 通用值对象（Money、TenantId）、统一异常、幂等与审计工具、Outbox 基础设施 | 无业务表（仅通用事件基础设施） |
| 支撑层 | `dms-tenant-iam` | SaaS 租户生命周期、租户上下文隔离、平台/租户/分销商身份认证与 RBAC | 租户、账号、角色权限表 |
| 核心域 | `dms-distributor` | 分销商入驻/审核/状态、等级体系与晋升、多级关系树、移线记录、归因快照查询 Facade | 分销商、层级树、等级、关系变更史 |
| 核心域 | `dms-order` | 正向分销订单与逆向订单管理、订单行（SKU 实付，不含运费）、归因快照固化、可退金额校验、履约节点推进 | 分销订单、订单行、归因快照、逆向单 |
| 核心域 | `dms-commission` | 分润规则（多级分佣 + 等级极差策略、外部 SKU/类目覆盖）、订单行粒度拆账、待结算/已结算/冲正状态机、逆向精准/分摊冲正 | 分润规则、分润单、分润明细、冲正单 |
| 核心域 | `dms-settlement` | 结算账户（冻结/可提现/待抵扣欠款）、资金流水账本、负余额自动抵扣、提现审批与打款单 | 结算账户、账本流水、提现单、打款单 |
| 集成层 | `dms-integration` | 外部防腐层（ACL）：上游商城/ERP 订单与售后回调适配、三方支付打款通道对接 | 外部回调日志、渠道映射与原始对账记录 |
| 装配层 | `dms-app` | Spring Boot 启动装配、4 通道 API 入口（`/api/platform/**`、`/api/tenant/**`、`/api/distributor/**`、`/api/open/**`）与一期只读报表查询 | 无写表（只读聚合查询） |

### 跨模块依赖与协作约定

- **严禁循环依赖，严禁跨模块直接访问对方数据库表。**
- **同步只读 / 快照查询**：走目标模块对外暴露的 Java Facade API（例如 `dms-order` 落单时调用 `dms-distributor` 生成归因快照）。
- **跨模块状态推进**：通过 **MySQL 本地事务事件表（Domain Event / Outbox）** 异步解耦驱动，消费方强制幂等。
- **核心正逆向事件流**（详见 [003-order-item-commission-and-negative-balance-reversal.md](docs/design-docs/003-order-item-commission-and-negative-balance-reversal.md)）：
  1. 正向支付：`dms-integration` → `dms-order`（落正向单 + 固化归因快照）→ 事件 → `dms-commission`（订单行粒度算待结算分润）→ 事件 → `dms-settlement`（入冻结余额）。
  2. 过售后期结算：`dms-order`（确认完结）→ 事件 → `dms-commission`（置为已结算）→ 事件 → `dms-settlement`（冻结转可提现，有欠款优先抵扣）。
  3. 逆向退款：`dms-integration` → `dms-order`（落逆向单 + 校验可退）→ 事件 → `dms-commission`（按行精准或占比分摊生成分润冲正）→ 事件 → `dms-settlement`（扣冻结或可提现，允许产生待抵扣欠款）。

## 数据归属与存储

- **主存储与缓存**：**MySQL 8.0**（持久化与 Outbox 事件）+ **Redis / Redisson**（多端登录态、分润规则缓存、分布式锁）。一期不引入独立 MQ 与 XXL-JOB，定时任务采用 **Spring `@Scheduled` + ShedLock**。
- **多租户隔离**：采用 **共享库共享表 + 全业务表强制 `tenant_id` 逻辑隔离**（MyBatis-Plus `TenantLineInnerInterceptor` 强制拦截），详见 [002-saas-shared-db-tenant-isolation.md](docs/design-docs/002-saas-shared-db-tenant-isolation.md)。
- **数据底线**：金额字段统一使用 `BIGINT`（单位：分）并由 `dms-common` 的 `Money` 值对象封装；业务主键统一采用雪花算法 `BIGINT` ID。
- **数据库迁移与快照**：采用 **Flyway** 管理版本化 DDL 迁移；数据库结构快照将由实际 schema 生成至 [docs/generated/db-schema.md](docs/generated/db-schema.md)。

## 部署与运行拓扑

待确认：本地开发、测试、生产环境拓扑与中间件清单。运行与运维约定见 [docs/RELIABILITY.md](docs/RELIABILITY.md)。

## 架构决策记录

架构级取舍统一登记在 [docs/design-docs/index.md](docs/design-docs/index.md)，长期设计信念见 [docs/design-docs/core-beliefs.md](docs/design-docs/core-beliefs.md)。

## 维护规则

- 只在技术选型或结构被明确确认后，把“待确认”替换为事实，并写明依据或关联决策文档。
- 架构变化时同步更新本文件、相关设计文档和 [docs/QUALITY_SCORE.md](docs/QUALITY_SCORE.md)。
