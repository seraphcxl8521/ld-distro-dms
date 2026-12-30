# Design Docs

> 职责：登记项目级设计原则和设计决策，帮助后续维护者理解“为什么这样设计”。

## 当前状态

已完成系统核心架构、模块边界与 AI 基础库接入等设计决策（状态：`Accepted`）。技术架构总览见 [ARCHITECTURE.md](../../ARCHITECTURE.md)，领域术语定义见 [GLOSSARY.md](../../GLOSSARY.md)。

## 文档列表

| 文档 | 状态 | 范围 | 最近更新 |
| --- | --- | --- | --- |
| [core-beliefs.md](core-beliefs.md) | Baseline | 长期设计信念与工作原则 | 2026-12-26 |
| [001-modular-monolith-and-module-boundaries.md](001-modular-monolith-and-module-boundaries.md) | Accepted | Java 模块化单体 8 模块边界、Facade/Outbox 协作方式（Issue #24 扩展为 10 模块，见 015） | 2026-12-30 |
| [002-saas-shared-db-tenant-isolation.md](002-saas-shared-db-tenant-isolation.md) | Accepted | SaaS 共享库表 `tenant_id` 多租户数据隔离策略 | 2026-12-26 |
| [003-order-item-commission-and-negative-balance-reversal.md](003-order-item-commission-and-negative-balance-reversal.md) | Accepted | 订单行粒度分润、归因快照与逆向负余额抵扣机制 | 2026-12-26 |
| [004-tech-stack-and-infrastructure.md](004-tech-stack-and-infrastructure.md) | Accepted | 全栈技术选型、轻量中间件边界与资金工程底线 | 2026-12-29 |
| [005-database-schema-design.md](005-database-schema-design.md) | Accepted | MySQL 8.0 全量 26 张核心表结构、ER 关系与索引/幂等设计（Issue #24 压平扩展为 31 张核心表，见 015） | 2026-12-30 |
| [006-api-contract-and-auth.md](006-api-contract-and-auth.md) | Accepted | 四通道 API 契约、租户上下文解析、开放回调验签与统一响应/错误码规范 | 2026-12-28 |
| [007-commission-calculation-boundary.md](007-commission-calculation-boundary.md) | Accepted | 多级/极差/混合分润叠加、自购开关、SKU/类目覆盖与尾差守恒算法 | 2026-12-27 |
| [008-iam-auth-rbac-and-tenant-context.md](008-iam-auth-rbac-and-tenant-context.md) | Accepted | IAM 多通道有状态认证、强类型枚举 RBAC、Fail-Closed 租户上下文与单向会话边界 | 2026-12-27 |
| [009-distributor-hierarchy-auth-and-upgrade.md](009-distributor-hierarchy-auth-and-upgrade.md) | Accepted | 分销商认证入驻、物化路径层级治理、清退上移、归因快照契约与自动晋升设计 | 2026-12-28 |
| [010-order-lifecycle-snapshot-and-reverse-flow.md](010-order-lifecycle-snapshot-and-reverse-flow.md) | Accepted | 正逆向分销订单生命周期、归因快照固化、逆向行分摊对齐、结算挂起与自包含 Outbox 事件设计 | 2026-12-28 |
| [011-settlement-ledger-withdrawal-and-payout-flow.md](011-settlement-ledger-withdrawal-and-payout-flow.md) | Accepted | 结算账户四桶账本守恒、账户止付、提现审批、两阶段非事务打款编排、超时查单与人工核销设计 | 2026-12-28 |
| [011-integration-acl-callback-and-payout-spi.md](011-integration-acl-callback-and-payout-spi.md) | Accepted | 外部集成防腐层（ACL）：开放回调验签防重放与幂等管道、渠道配置密钥治理及三态打款 SPI 设计 | 2026-12-28 |
| [012-commission-rule-application-and-outbox-pipeline.md](012-commission-rule-application-and-outbox-pipeline.md) | Accepted | 分润规则应用层、Redis 规则缓存、双端只读与试算 API、事件乱序防护及全仓 Outbox 异步闭环设计 | 2026-12-28 |
| [013-document-query-time-fields-and-controlled-export.md](013-document-query-time-fields-and-controlled-export.md) | Accepted | 8 类业务单据时间字段补齐、全仓统一查询/排序契约与双通道同步流式 CSV 受控导出设计 | 2026-12-28 |
| [014-ops-baseline-and-single-node-deployment.md](014-ops-baseline-and-single-node-deployment.md) | Accepted | `192.168.0.200:10020` 单机 Docker Compose + frp/ECS `:10020` 运维基线、端口收敛、单槽 30 秒发布回滚、备份异机同步与双节点/云托管演进边界 | 2026-12-29 |
| [015-cxl-ai-copilot-kit-integration.md](015-cxl-ai-copilot-kit-integration.md) | Accepted | 全量接入 `cxl-ai-copilot-kit`（10 模块薄适配、L0/L1 分层与通道边界、V1 压平 31 表 + MyBatis-Plus Store SPI、OAuth 2.1 + 5 域裁剪 + `token_version` 秒级熔断、阶段 1 本地/BuildKit 分发） | 2026-12-30 |

> 编号说明：历史存在两份并列编号的 `011-` ADR（`011-settlement-ledger-withdrawal-and-payout-flow.md` 与 `011-integration-acl-callback-and-payout-spi.md`），属历史并列编号（为保持历史归档链接稳定，不重命名；新 ADR 从 `014` 顺延）。

## 状态约定

- `Draft`：正在讨论，尚未生效。
- `Accepted`：已确认，可作为实现和评审依据。
- `Baseline`：仓库初始化时采用的默认原则，尚未经过项目事实验证。
- `Superseded`：已被新决策替代；保留原文并链接替代文档。

## 新增设计文档的要求

1. 每份文档聚焦一个有边界的决策，文件名使用小写 kebab-case（例如 `001-inventory-boundaries.md`）。
2. 至少包含：背景与问题、约束、决策、备选方案、影响、验证方式、状态和关联需求。
3. 创建后在本文表格中登记，并链接到 [ARCHITECTURE.md](../../ARCHITECTURE.md)、[PRODUCT_SENSE.md](../PRODUCT_SENSE.md) 或对应产品规格。
4. 决策被替代时不要删除历史记录，更新状态并指向替代文档。

## 与产品规格的分工

- 产品规格回答“用户需要什么、什么算完成”。
- 设计文档回答“为什么采用这种结构或取舍、代价是什么”。
