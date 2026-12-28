# 009 分销商认证、物化路径层级治理、归因快照与自动晋升设计

- **状态**：Accepted
- **最近更新**：2026-12-28
- **关联文档**：[ARCHITECTURE.md](../../ARCHITECTURE.md)、[GLOSSARY.md](../../GLOSSARY.md)、[core-business-flows.md](../product-specs/core-business-flows.md)、[001-modular-monolith-and-module-boundaries.md](001-modular-monolith-and-module-boundaries.md)、[005-database-schema-design.md](005-database-schema-design.md)、[006-api-contract-and-auth.md](006-api-contract-and-auth.md)、[008-iam-auth-rbac-and-tenant-context.md](008-iam-auth-rbac-and-tenant-context.md)

## 背景与问题

`dms-distributor` 作为核心域模块，负责分销商移动端注册/登录与入驻审核、等级体系与自动晋升、多级关系树治理（移线、冻结/解冻、清退上移）以及向 `dms-order` 提供下单时刻归因快照。进入编码前需明确以下结构性权衡：

1. **分销商认证与防枚举**：现有 `dst_distributor` 表未预留密码字段，需要确定一期移动端凭证机制、`PENDING`/`REJECTED` 状态登录语义及共享密码/防爆破基础设施的归属。
2. **跨模块单向依赖与防环**：分销商审核通过需通知结算建户，清退前需校验未结余额/欠款；而 `dms-settlement` 提现时需查询分销商状态。必须避免 `dms-distributor` 与 `dms-settlement` 之间产生循环依赖。
3. **关系树并发安全与统计一致性**：物化路径（`ancestor_path`）在高并发移线或清退子树上移时存在成环与路径覆盖风险；同时 `direct_active_count` 需在所有状态与拓扑变更中保持强一致。
4. **归因快照与冻结节点语义**：下游 `dms-commission` 需要沿祖先链计算多级分佣与等级极差，必须明确快照是否截断以及链条中遇到冻结节点时的表达方式。
5. **晋升评估与 Outbox 消费幂等**：订单结算事件重复投递可能导致 `settled_sales_amount` 与 `settled_order_count` 重复累加，当前 schema 尚无通用事件消费幂等表。

## 约束

- 严格遵守 [001-modular-monolith-and-module-boundaries.md](001-modular-monolith-and-module-boundaries.md) 的单向依赖与禁止跨模块访问表红线：`dms-distributor` 仅依赖 `dms-common` 与 `dms-tenant-iam`，严禁依赖 `dms-settlement` 或 `dms-order`。
- 严格遵守 [SECURITY.md](../SECURITY.md) 与 [008-iam-auth-rbac-and-tenant-context.md](008-iam-auth-rbac-and-tenant-context.md) 的 Fail-Closed `TenantContext`、AEAD 加密、盲索引、明文 PII 鉴权审计（`pii:decrypt`）及日志脱敏要求。
- 当前未上线，表结构增量允许压平合入 `V1__init_schema.sql`，并必须同步执行 `make generate-db-schema` 更新 [db-schema.md](../generated/db-schema.md) 通过 Schema 门禁。

## 决策

### 1. 分销商手机号 + 密码认证、入驻审核与共享安全基座

- **表结构增量**：在 `V1__init_schema.sql` 的 `dst_distributor` 表新增 `password_hash VARCHAR(128) NULL`（允许为空以兼容后续微信授权或外部导入）。
- **共享密码与防爆破能力**：将 `PasswordService` 与 `PasswordPolicy`（BCrypt + 8~64 位含字母和数字复杂度校验）下沉至 `dms-common`（`dms-tenant-iam` 复用同一组件）；`LoginAttemptService`（Redis 连续失败 5 次锁定 15 分钟）保留在 `dms-tenant-iam`，通过 `LoginAttemptFacade` 暴露给 `dms-distributor` 复用，避免污染 `dms-common` 引入 Redis 依赖。
- **登录态与防枚举门禁**：
  - 仅 `ACTIVE` 状态分销商允许登录并调用 `DistributorAuthSessionFacade.issueToken(tenantId, distributorId)` 签发 `distributor` Token。
  - `PENDING` 与 `REJECTED` 分销商调用登录接口时，**先校验密码正确性**，校验通过后再返回明确业务错误码（`DISTRIBUTOR_PENDING` / `DISTRIBUTOR_REJECTED` 及拒绝原因），不签发 Token，避免未鉴权接口被用于手机号枚举。
  - `FROZEN` 与 `TERMINATED` 分销商禁止登录，且在冻结、清退、改密、重置密码时立即调用 `DistributorAuthSessionFacade.kickout(distributorId)` 踢出全部会话。
- **邀请码与 `REJECTED` 重申**：
  - 注册入驻携带 `inviteCode` 时，若邀请码不存在或对应上级非 `ACTIVE`，直接拒绝注册，严禁静默挂根。
  - `REJECTED` 分销商允许同一手机号重新提交注册入驻：复用原记录重置为 `PENDING`，覆盖更新 `password_hash`、`nickname` 与预绑定上级，历史拒绝原因留痕于 `extra_json`，避免破坏 `uk_tenant_mobile_hash` 唯一约束。
- **编号与邀请码**：`distributor_no` 与 `invite_code`（8 位无歧义大写字母数字，排除 `0/O/1/I`）由系统自动生成，租户内唯一且不可修改。
- **PII 脱敏与审计**：列表与详情默认仅返回 `mobile_masked`，支持按完整手机号通过 `mobile_hash` 精确查询；仅持有 `TenantPermission.PII_DECRYPT` 的运营账号调用明文查看接口时解密 `mobile_encrypted` 并写入 `SecurityAuditLogger`。

### 2. 跨模块单向解耦（Outbox + 装配层 SPI）

- **审核通过建户**：分销商变为 `ACTIVE`（含自动通过、人工审核通过、租户后台人工创建）时，在同一本地事务内向 `cmn_outbox_event` 写入 `DistributorActivated` 事件，由 `dms-settlement` 异步幂等初始化结算账户（结算记账侧亦支持懒建户兜底）。
- **清退前置校验 SPI**：`dms-distributor` 定义 `DistributorTerminationGuard` 扩展点，由 `dms-app` 装配层桥接 `dms-settlement` 的 `SettlementAccountFacade`（在 `dms-settlement` 实现前提供安全默认守卫，并要求清退命令显式携带人工核销确认标记）。全程保持 `dms-distributor` 不依赖 `dms-settlement`。

### 3. 物化路径层级树并发治理与统计强一致

- **租户级分布式锁**：同一租户内所有变更树拓扑的写操作（移线、清退子树上移）统一获取 Redisson 租户级分布式锁 `dms:dst:tree:lock:{tenantId}`，彻底杜绝并发移线成环或 `ancestor_path` 覆盖写。
- **深度上限**：限制最大树深度 `MAX_TREE_DEPTH = 40`（入驻挂接、移线目标子树合并后深度均须 `<= 40`），确保 `ancestor_path`（`VARCHAR(1024)`）永不溢出。
- **移线约束**：仅允许 `ACTIVE` 或 `FROZEN` 节点作为被移线对象；新上级仅允许 `0`（根节点）或 `ACTIVE`/`FROZEN` 节点；强制防环校验（禁止移至自身或自身任意后代）；整棵子树跟随更新 `ancestor_path` 与 `depth` 并追加 `dst_reparent_log`。
- **移线审计口径**：`dst_reparent_log.affected_subtree_count` 为被移线节点 B 本身与所有受影响后代节点数量之和，即 `descendants.size() + 1`。
- **清退子树上移与归档**：
  - 清退节点 B 时，将 B 的所有非终态直属下级（`ACTIVE`/`FROZEN`/`PENDING`）上移至 B 的原有效上级 A（若 B 为根或 A 已非有效节点则挂根 `0`），批量重写整棵子树的 `ancestor_path` 与 `depth`（减 1），并为每个上移的直属子节点追加 `dst_reparent_log`（注明上级清退自动上移）。
  - B 变为 `TERMINATED` 后保留其原 `parent_id`/`ancestor_path` 作为历史归档，不再参与任何团队树查询或新订单归因。
- **`direct_active_count` 强一致维护**：严格等于直属下级中 `ACTIVE` 节点数，在同一本地事务内同步增减：
  - 下级审核通过/人工创建为 `ACTIVE`：上级 `+1`；
  - 冻结（`ACTIVE -> FROZEN`）：上级 `-1`；解冻（`FROZEN -> ACTIVE`）：上级 `+1`；
  - 移线：仅当被移节点为 `ACTIVE` 时，原上级 `-1`、新上级 `+1`；
  - 清退 B：原上级 A 扣除 B（若原为 `ACTIVE`）并加上上移至 A 的 `ACTIVE` 直属下级数量。

### 4. 归因快照 Facade 契约与冻结节点语义

- **完整祖先链**：`AttributionSnapshotFacade.snapshotChain(tenantId, directDistributorId)` 返回从直推分销商（`level = 0`）沿 `ancestor_path` 向上直至根节点的**完整祖先链**，不在 `dms-distributor` 侧按 `max_commission_depth` 提前截断，以支持 `dms-commission` 沿链计算等级极差。
- **节点模型与状态透传**：`AttributionNode` 扩展为 `(long distributorId, int level, Long tierId, int tierLevel, DistributorStatus status)`（`tierId` 允许为 `null`）。
  - 直推分销商不存在时抛出 `NOT_FOUND`；
  - 直推分销商非 `ACTIVE`（含 `FROZEN`/`TERMINATED`/`PENDING`/`REJECTED`）时抛出 `DISTRIBUTOR_NOT_ACTIVE` 拒绝归因；
  - 祖先链中若存在 `FROZEN` 节点，保留其拓扑位置并透出 `status = FROZEN`，由 `dms-commission` 跳过对其分佣而不篡改层级深度。

### 5. 等级体系、晋升规则与通用消费幂等

- **等级初始化与删除保护**：分销商审核通过（或人工创建未指定等级）时，自动分配租户当前 `tier_level` 最小的未软删等级（若租户尚未创建任何等级，允许 `tier_id = null, tier_level = 0`）。软删除 `dst_tier` 时，若该等级下仍存在未软删分销商，禁止删除。
- **晋升规则模型（`upgrade_rule_json`）**：结构化为 `{ matchMode: "ALL" | "ANY", minSettledSalesAmount, minSettledOrderCount, minDirectActiveCount }`（默认 `ALL`，未配置或 `<= 0` 的阈值项视为不限制）。
- **触发时机与跳级**：严格仅在消费 `DistributionOrderSettled` 事件时触发自动晋升评估；一次评估同时满足多个更高等级门槛时允许直接跳级至最高满足等级（一期只升不降，写一条 `AUTO_UPGRADE` 的 `dst_tier_change_log`）。
- **业绩统计口径与通用消费幂等表**：
  - `settled_sales_amount` 与 `settled_order_count` 一期按直推个人结算业绩累加；因一期只升不降，已结算订单后续逆向退款不回扣累计值。
  - 在 `V1__init_schema.sql` 新增通用表 `cmn_event_consume_log`（归属 `dms-common`，唯一键 `(tenant_id, consumer_group, event_key)`），在本地事务内先插入消费幂等记录再累加指标并评估晋升，同时供后续 `dms-commission` / `dms-settlement` 统一复用。

### 6. 一期 HTTP API 边界

- **分销商移动端 `/api/distributor/v1/**`**：注册入驻、登录、登出、修改密码、个人资料与邀请码、直推下级列表、等级与晋升进度。
- **租户管理端 `/api/tenant/v1/tiers/**` & `/api/tenant/v1/distributors/**`**：等级 CRUD（含软删保护）、分销商分页查询/详情/明文手机号查看（`pii:decrypt` + 审计）、审核通过/拒绝、人工创建、移线、人工调级、冻结/解冻、清退、重置密码、下级树查询、移线与调级审计历史查询。

## 备选方案

- **一期采用手机号 + 短信验证码免密登录**：虽无需改动 `dst_distributor` 表，但强依赖短信通道配置与验证码发送体验，在独立部署/演示环境下不如手机号 + 密码直接闭环，故选择手机号 + 密码并保留 `wx_openid` 扩展能力。
- **允许 `PENDING`/`REJECTED` 签发受限 Token**：会迫使移动端所有业务接口重复校验 `ACTIVE` 状态，增加权限绕过风险，故统一收口为仅 `ACTIVE` 可签发 Token。
- **`dms-distributor` 直接依赖 `dms-settlement` 做建户与清退校验**：会与后续 `dms-settlement -> dms-distributor` 状态校验形成模块循环依赖，违反 `001` 架构红线，故采用 Outbox + 装配层 SPI 解耦。
- **归因快照在 `dms-distributor` 侧过滤掉 `FROZEN` 祖先或按深度截断**：会破坏上级拓扑 `level` 语义并导致跨层等级极差计算缺失高阶节点，故改为返回完整祖先链并透出节点 `status`。

## 影响

- **Schema 变更**：`V1__init_schema.sql` 需为 `dst_distributor` 增加 `password_hash` 列，并新增 `cmn_event_consume_log` 表（核心表总数由 25 张变为 26 张），同步重生成 [db-schema.md](../generated/db-schema.md) 并更新 `SourceArchitectureGuardTest` / Schema 门禁基线。
- **公共组件重构**：`PasswordService` / `PasswordPolicy` 从 `dms-tenant-iam` 下沉至 `dms-common`；`LoginAttemptService` 保留在 `dms-tenant-iam` 并通过 `LoginAttemptFacade` 对外暴露，`dms-tenant-iam` 复用共享密码实现并保持全部既有单测与集成测试通过。
- **Facade 契约更新**：`AttributionSnapshotFacade.AttributionNode` 签名调整（`tierId` 可空、新增 `status`），下游 `dms-order` 与 `dms-commission` 实现时直接对接新契约。

## 验证方式

- **单元测试**：密码策略与登录防爆破、邀请码校验与 `REJECTED` 重申、物化路径防环/深度上限/子树批量重写、清退上移与 `direct_active_count` 守恒、晋升规则 `ALL/ANY` 与跳级、`AttributionSnapshotFacade` 冻结与非活跃直推处理、消费幂等防重。
- **集成测试**：
  1. 分销商注册 → 人工审核/自动通过 → 登录 → 改密踢下线 → 租户重置密码踢下线全链路；
  2. 并发移线（锁竞争与防环）与清退子树上移后 `ancestor_path`、`depth`、`direct_active_count` 与 `dst_reparent_log` 一致性；
  3. 跨租户隔离（租户 A 无法查看/操作租户 B 的分销商与等级）及 `pii:decrypt` 权限门禁与审计日志验证；
  4. 订单结算事件重复投递幂等与自动跳级验证；
  5. `make generate-db-schema` 无漂移且 `make verify` 全绿。
