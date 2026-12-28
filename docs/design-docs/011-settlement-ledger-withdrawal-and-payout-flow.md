# 011 结算账户四桶账本、提现审批、两阶段非事务打款与人工核销设计

- **状态**：Accepted
- **最近更新**：2026-12-28
- **关联文档**：[ARCHITECTURE.md](../../ARCHITECTURE.md)、[GLOSSARY.md](../../GLOSSARY.md)、[core-business-flows.md](../product-specs/core-business-flows.md)、[SECURITY.md](../SECURITY.md)、[001-modular-monolith-and-module-boundaries.md](001-modular-monolith-and-module-boundaries.md)、[003-order-item-commission-and-negative-balance-reversal.md](003-order-item-commission-and-negative-balance-reversal.md)、[005-database-schema-design.md](005-database-schema-design.md)、[006-api-contract-and-auth.md](006-api-contract-and-auth.md)、[009-distributor-hierarchy-auth-and-upgrade.md](009-distributor-hierarchy-auth-and-upgrade.md)

## 背景与问题

`dms-settlement` 作为资金核心域模块，负责分销商结算账户（四资金桶）、Append-Only 资金流水账本、负余额（待抵扣欠款）自动抵扣、提现审批与外部打款执行单编排。在进入编码前，需一次性锁定以下高风险资金与边界取舍：

1. **模块单向依赖与外部打款解耦**：提现需读取租户提现规则与分销商状态，打款需外呼三方渠道，同时 `dms-distributor` 清退需校验结算账户未结资金，必须杜绝循环依赖与跨表直查。
2. **四桶账本守恒与跨桶冲正语义**：复合资金变动（如结算同时抵扣欠款）如何记入 `stl_ledger_entry` 才能保证任意资金桶流水求和与账户余额严格一致；已结算分润逆向冲正时是否允许跨桶挪用其他订单的冻结资金。
3. **严禁事务内同步外呼与崩溃兜底**：三方打款和超时查单均为外部网络调用，如何在不持有数据库事务的前提下保证打款单不丢、不重、不因超时误退资损。
4. **清退守卫与人工核销闭环**：清退前除可提现余额与欠款外，还需如何约束冻结余额与在途打款；人工核销如何在账本中留痕守恒。
5. **收款信息 PII 保护与默认通道 Fail-Closed**：如何在 `dms-integration` 尚未落地真实通道前既能端到端验收，又不突破生产零假打款红线。

## 约束

- 严格遵守 [001-modular-monolith-and-module-boundaries.md](001-modular-monolith-and-module-boundaries.md)：`dms-settlement` 仅单向依赖 `dms-common`、`dms-tenant-iam`（`TenantQueryFacade`）与 `dms-distributor`（`DistributorStatusFacade`），**严禁依赖 `dms-commission`、`dms-order` 或 `dms-integration`**。
- 严格遵守 [SECURITY.md](../SECURITY.md)：
  - 资金并发变更采用「Redisson 短 TTL 分布式锁 + `stl_account.version` 乐观锁」双重保护，并发冲突返回 `409 Conflict`；
  - 严禁在 `@Transactional` 内发起同步外部 HTTP 打款/查单请求；
  - 提现收款信息使用 `PiiCryptoService` AES-GCM 加密落库，常规列表/详情仅返回脱敏摘要，明文查看强校验 `PII_DECRYPT` 并记录审计日志。
- 金额统一使用 `BIGINT`（单位：分）与 `Money` 值对象；`stl_account` 四余额列受数据库 `CHECK (>= 0)` 约束。

## 决策

### 1. 模块边界、账户初始化与账户止付语义

- **出站端口反转**：在 `dms-settlement` 定义 `PayoutChannelPort` SPI（`submitPayout` / `queryPayout`），由 `dms-integration` 后续提供真实三方渠道实现。
- **读写分离的账户初始化**：
  - **写路径**（`DistributorActivated` 消费入口、首次分润冻结入账、人工核销）调用 `ensureAccountExists(tenantId, distributorId)`，基于 `uk_tenant_dist (tenant_id, distributor_id)` 唯一键冲突重查实现幂等建户；
  - **读路径**（分销商/租户查询账户、`SettlementAccountFacade`）若记录不存在，直接返回四桶全 `0`、`NORMAL` 状态的默认视图，**严禁在 GET/只读查询路径触发写库**。
- **账户止付（`stl_account.status`）独立语义**：
  - `stl_account.status`（`NORMAL` / `FROZEN`）定义为财务侧独立的**账户止付（Account Freeze）**风控开关，与分销商推广状态解耦，不做异步镜像冗余；
  - 发起提现时同步双校验「分销商状态为 `ACTIVE`（经 `DistributorStatusFacade`）」AND「`stl_account.status == NORMAL`」。

### 2. 四桶分账本守恒、跨桶冲正与人工核销

- **分桶原子流水不变量**：
  - `stl_ledger_entry` 对每次复合资金变动在同事务内为**每个受影响的资金桶各写一条原子流水**（例如结算 100 元同时抵扣 60 元欠款并入可提现 40 元，分别写入 `FROZEN -100`、`ARREARS -60`、`WITHDRAWABLE +40`）；
  - 幂等键按 `{bizKey}:{bucket}` 派生并受 `uk_tenant_idem (tenant_id, idempotency_key)` 保护，保证任意资金桶在任意时刻满足 `SUM(delta_amount) == stl_account.<bucket>_amount` 且每条流水 `balance_before + delta_amount == balance_after`。
- **逆向冲正严格按原分润状态分桶**：
  - 原分润处于冻结状态：直接扣减 `FROZEN`（`REV_DEDUCT_FROZEN`）；
  - 原分润已结算至可提现：优先扣减 `WITHDRAWABLE`（`REV_DEDUCT_WITHDRAWABLE`），不足部分直接记入 `ARREARS`（`REV_TO_ARREARS`），**严禁跨桶挪用其他未过售后期订单的 `FROZEN` 余额**；后续新订单结算时自动优先触发 `ARREARS_OFFSET` 抵扣欠款。
- **清退守卫收紧与人工核销（`MANUAL_CLEARANCE`）**：
  - 扩展 `SettlementAccountFacade` 返回四桶快照，更新 `dms-app` 的 `DistributorWiringConfig`：
    - 四桶任意一桶 `> 0` 且未确认人工核销时一律拒绝清退（`409`）；
    - **当 `pending_withdraw_amount > 0`（存在在途打款）时，即使勾选人工核销也强制拒绝清退（`42216 SETTLEMENT_PENDING_WITHDRAW_BLOCKED`）**，必须等待在途打款收敛至终态（`PAID` 或 `TERMINATED`）。
  - 在 `stl_ledger_entry.biz_type` 中新增 `MANUAL_CLEARANCE`（同步更新 `V1__init_schema.sql` 注释与 `docs/generated/db-schema.md`）：必填核销原因；当存在待核销非零桶且 `pending_withdraw_amount > 0` 时返回 `42216`（三桶全零时幂等返回空操作），同事务将 `frozen`、`withdrawable`、`arrears` 所有非零桶归零并逐桶记账；权限复用 `TenantPermission.WITHDRAWAL_APPROVE`（注解权限串 `withdrawal:approve`）。

### 3. 提现申请规则与收款 PII 安全

- **提现前置校验与费率规则**（读取 `TenantQueryFacade.getTenantSetting`）：
  - 账户状态为 `NORMAL`、分销商状态为 `ACTIVE`、`arrears_amount == 0`；
  - 金额满足 `applyAmount > 0`、`applyAmount >= withdrawMinAmount`、`applyAmount <= withdrawableAmount`；
  - 手续费 `feeAmount = applyAmount * withdrawFeeRateBps / 10000` 采用 `RoundingMode.HALF_UP` 取整到分，强制 `actualAmount = applyAmount - feeAmount >= 1`；
  - **并发在途限制**：一期限制同一分销商同一时间最多存在 **1 笔非终态提现单**（`PENDING_REVIEW` / `APPROVED` / `PAYING` / `PAY_FAILED`）；
  - **自动免审**：当 `withdrawAutoApproveLimit > 0 && applyAmount <= withdrawAutoApproveLimit` 时，落库即进入 `APPROVED`（冻结 `WITHDRAWABLE -> PENDING_WITHDRAW`），**不在申请事务内同步外呼打款**；申请/审批事务提交后由 Controller 触发两阶段打款编排（阶段 2 外呼始终在事务与账户锁之外执行）。
- **收款信息（`payee_info`）结构与脱敏**：
  - 按渠道强校验结构化字段：`WECHAT`（`openId` + `realName`）、`ALIPAY`（`account` + `realName`）、`BANK`（`bankName` + `cardNo` + `accountName`）；
  - 序列化后经 `PiiCryptoService.encrypt` 落 `payee_info_encrypted`，同步生成 `payee_info_masked`；
  - 所有常规列表/详情接口仅返回 `payee_info_masked`；明文查看走独立端点 `GET /api/tenant/v1/settlement/withdrawals/{id}/payee-plaintext`，强校验 `TenantPermission.PII_DECRYPT`（注解权限串 `pii:decrypt`）并输出结构化审计日志（严禁打印明文值）。
  - **通道异常文案防 PII 泄露**：`PayoutChannelPort.submitPayout` / `queryPayout` 抛出的 `RuntimeException` 严禁将 `ex.getMessage()` / `getLocalizedMessage()` 写入日志、落库 `fail_message` 或响应体；仅记录 `errorType=ex.getClass().getSimpleName()`，并以固定安全文案返回（`CHANNEL_EXCEPTION` +「打款通道调用异常」/「打款查单调用异常」；空响应为 `CHANNEL_EMPTY_RESPONSE` +「打款通道返回空结果」/「打款查单返回空结果」），防止卡号、姓名、openId 等 PII 经异常文本透传泄露。

### 4. 打款执行单两阶段非事务外呼与超时查单退避

```mermaid
stateDiagram-v2
    [*] --> PENDING_REVIEW: 提现申请(人工审)
    [*] --> APPROVED: 提现申请(命中免审阈值)
    PENDING_REVIEW --> APPROVED: 财务审批通过
    PENDING_REVIEW --> REJECTED: 财务驳回(退回可提现)
    APPROVED --> PAYING: 阶段1短事务创建打款单(INIT)
    PAYING --> PAID: 通道明确成功(核销在途余额)
    PAYING --> PAY_FAILED: 通道明确失败(保持冻结)
    PAY_FAILED --> PAYING: 财务原单重试(attempt_no+1)
    PAY_FAILED --> TERMINATED: 财务终止(退回可提现)
```

- **两阶段非事务外呼编排**（自动免审后 / 人工审批通过后 / `PAY_FAILED` 原单重试后）：
  1. **阶段 1（短事务）**：加 Redisson 账户锁 + 乐观锁，将提现单推进至 `PAYING`，插入 `stl_payout_order(status=INIT, attempt_no=N, payout_no=...)`，立即提交；
  2. **阶段 2（事务外）**：调用 `PayoutChannelPort.submitPayout(...)`；
  3. **阶段 3（短事务回写）**：
     - `SUCCESS` → 打款单与提现单置 `PAID`，扣减 `pending_withdraw_amount`，写 `WITHDRAW_SUCCESS` 流水；
     - `FAILED` → 置 `PAY_FAILED`，**保持 `pending_withdraw_amount` 冻结不变**，等待财务人工选择原单重试或终止退回；
     - `UNKNOWN` / 超时 / 异常 → 打款单置 `PAYING` 并设置 `next_query_at`，严禁自动重试或退回。
- **超时查单与崩溃兜底（`PayoutQueryScheduler`）**：
  - 使用 ShedLock 分布式锁，单批扫描上限 200 条，覆盖到期 `PAYING` 单以及滞留超阈值（如 2 分钟）的 `INIT` 单（进程崩溃兜底，先按 `payout_no` 查单定终态）；
  - 查单仍返回处理中/未知时，按阶梯退避推进 `next_query_at`（`1m → 2m → 5m → 15m → 30m → 60m` 封顶），超过 24 小时持续输出 `WARN` 告警；**严禁定时任务自动判 `PAY_FAILED` 或自动退款**。
- **默认打款通道装配（`dms-integration` 落地前）**：
  - 默认 Fail-Closed（未开启模拟开关且无真实 `PayoutChannelPort` 实现时，`submitPayout` 返回 `FAILED` + `CHANNEL_NOT_CONFIGURED`「打款通道未配置」，`queryPayout` 返回 `UNKNOWN` + `CHANNEL_NOT_CONFIGURED`，绝不假成功）；
  - 仅非生产环境允许通过 `dms.settlement.payout.mock-enabled=true` 显式启用可控模拟适配器，`dms.settlement.payout.mock-behavior` 仅接受 `SUCCESS`/`FAILED`/`UNKNOWN`（默认 `SUCCESS`），非法值启动失败；**`prod`/`production` Profile 检测到模拟适配器开启时 Fail-Fast 拒绝启动**。

### 5. 双端 REST API 契约与错误码

- **分销商端 `/api/distributor/v1/settlement`**：
  - `GET /account`、`GET /ledger`、`POST /withdrawals`、`GET /withdrawals`、`GET /withdrawals/{id}`。
- **租户端 `/api/tenant/v1/settlement`**：
  - `GET /accounts`、`GET /accounts/{distributorId}`（`SETTLEMENT_READ` / `settlement:read`）；
  - `POST /accounts/{distributorId}/freeze`、`/unfreeze`、`/manual-clearance`（`WITHDRAWAL_APPROVE` / `withdrawal:approve`）；
  - `GET /ledger`、`GET /withdrawals`、`GET /withdrawals/{id}`（`SETTLEMENT_READ` / `settlement:read`）；
  - `GET /withdrawals/{id}/payee-plaintext`（`PII_DECRYPT` / `pii:decrypt` + 审计日志）；
  - `POST /withdrawals/{id}/approve`、`/reject`、`/terminate`（`WITHDRAWAL_APPROVE` / `withdrawal:approve`）；
  - `POST /withdrawals/{id}/retry-payout`（`PAYOUT_RETRY` / `payout:retry`）。
- **新增结算域 `422` 错误码（`42210`–`42216`，与 `ErrorCode.java` 保持一致）**：`42210 SETTLEMENT_ACCOUNT_FROZEN` 账户已止付冻结禁止提现、`42211 SETTLEMENT_HAS_ARREARS` 存在待抵扣欠款禁止提现、`42212 SETTLEMENT_INSUFFICIENT_BALANCE` 可提现余额不足、`42213 WITHDRAWAL_IN_PROGRESS_EXISTS` 存在未终结提现单、`42214 WITHDRAWAL_AMOUNT_INVALID` 提现金额低于门槛或实到金额不足 1 分、`42215 WITHDRAWAL_STATE_INVALID` 提现单当前状态不允许该操作、`42216 SETTLEMENT_PENDING_WITHDRAW_BLOCKED` 存在在途打款禁止核销或清退。

## 备选方案

- **已结算分润冲正时跨桶先扣其他订单的 `FROZEN`**：会混用未过售后期的他单冻结资金，导致按单对账困难，故放弃。
- **在 `@Transactional` 内同步调用三方打款接口**：外呼超时会长期占用数据库连接池并拖垮系统，违反安全红线，故放弃。
- **查单超时 24 小时后自动判失败并退回可提现余额**：若三方通道实际延迟入账，自动退回将造成直接资损，故放弃。
- **一期支持同一分销商并发多笔未终结提现单**：增加财务审批冲突与刷单风险，且当前 `tnt_tenant_setting` 无日频次限制字段，故一期限制单笔在途。

## 影响

- **正向影响**：四桶账本严格可对账；外部打款完全脱离数据库事务且具备崩溃兜底与防资损退避；清退前彻底杜绝在途打款悬空与未结资金泄漏；PII 加密与明文审计全闭环。
- **代价**：需在 `V1__init_schema.sql` 更新 `stl_ledger_entry.biz_type` 注释并重新生成 `docs/generated/db-schema.md`；`dms-settlement` 需在 `dms-app` 维护 `PayoutQueryScheduler` 与 Fail-Closed 默认通道装配。

## 验证方式

1. 领域与服务单测覆盖：四桶流水守恒、结算自动抵扣欠款、严禁跨桶扣冻结、手续费 `HALF_UP` 与 1 分兜底、单笔在途限制、两阶段外呼三态（`SUCCESS`/`FAILED`/`UNKNOWN`）、`INIT` 崩溃兜底查单、人工核销与清退守卫。
2. 真实 MySQL + Redis 集成测试覆盖：多租户隔离、Redisson 锁 + 乐观锁并发提现冲突返回 `409`、ShedLock 定时查单跨租户恢复 `TenantContext`、PII 加解密与脱敏。
3. `make verify` 与 `make verify-integration` 全绿，以及独立 HTTP/DB 验收验证双端 API 权限与状态机闭环。
