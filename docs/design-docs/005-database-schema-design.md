# 005 MySQL 数据库表结构与索引设计

- **状态**：Accepted
- **最近更新**：2026-12-30
- **关联文档**：[ARCHITECTURE.md](../../ARCHITECTURE.md)、[GLOSSARY.md](../../GLOSSARY.md)、[core-business-flows.md](../product-specs/core-business-flows.md)、[SECURITY.md](../SECURITY.md)、[RELIABILITY.md](../RELIABILITY.md)、[002-saas-shared-db-tenant-isolation.md](002-saas-shared-db-tenant-isolation.md)、[003-order-item-commission-and-negative-balance-reversal.md](003-order-item-commission-and-negative-balance-reversal.md)、[004-tech-stack-and-infrastructure.md](004-tech-stack-and-infrastructure.md)、[013-document-query-time-fields-and-controlled-export.md](013-document-query-time-fields-and-controlled-export.md)、[015-cxl-ai-copilot-kit-integration.md](015-cxl-ai-copilot-kit-integration.md)

> 后续变更（2026-12-30）：Issue #24 已将 `V1__init_schema.sql` 压平扩展为 31 张核心表（新增 4 张 AI 表 `ai_assistant_session`/`ai_assistant_message`/`agt_oauth_client`/`agt_oauth_grant` 与 `tnt_user.token_version`），实际结构以 [docs/generated/db-schema.md](../generated/db-schema.md) 与 [015](015-cxl-ai-copilot-kit-integration.md) 为准；本文件保留原 26 张核心表设计基线。

> 说明：本文档是数据库模型设计依据，后续由 Flyway 迁移脚本落地执行；实际数据库结构快照将通过脚本自动生成至 [docs/generated/db-schema.md](../generated/db-schema.md)（严禁手工修改生成物）。

## 1. 背景与全局表设计强约束

为支撑 8 模块 Java 单体架构、SaaS 共享库表多租户隔离以及正逆向分润账务的资金一致性，全库遵循以下硬约束（并在自动化 Schema 门禁测试中强制校验）：

1. **存储引擎与字符集**：MySQL 8.0 InnoDB，`utf8mb4` / `utf8mb4_0900_ai_ci`。
2. **0 物理外键 & 0 自增主键**：
   - 严禁在 DB 层建 `FOREIGN KEY`，引用完整性由应用层与事务保证。
   - 严禁使用 `AUTO_INCREMENT`，所有业务主键统一 `id BIGINT NOT NULL`（应用层雪花算法生成）。
3. **金额与时间口径**：
   - 所有金额字段统一 `BIGINT NOT NULL DEFAULT 0`（单位：**分**），严禁使用 `FLOAT`/`DOUBLE`。
   - **全表强制非空时间戳**：全库每一张业务表（含明细、关联、流水、审计与 Outbox 表，零例外；仅第三方框架表 `shedlock` 按框架原样豁免）均必须包含非空 `created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)` 与 `updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3)`，同时配 MyBatis-Plus 自动填充双兜底。
   - **半开区间时间查询**：所有列表、对账与统计的时间范围过滤统一使用左闭右开 **`[from, to)`**（禁止 `BETWEEN` 漏掉 `23:59:59.001–999` 毫秒边界数据）。
4. **全表/列中文注释与预留扩展列**：
   - 所有表与字段必须具备清晰的中文业务注释（含枚举值含义与单位说明）。
   - 所有业务表统一预留可空扩展列 `extra_json JSON NULL`（默认 `NULL`，用于低频扩展缓冲，不替代正式业务列）。
5. **多租户隔离与按模块表前缀**：
   - 除平台元表（`tnt_tenant`）与基础设施锁表（`shedlock`）外，所有业务表强制包含 `tenant_id BIGINT NOT NULL`，核心唯一索引与高频查询索引均以 `tenant_id` 为前导列。
   - 表前缀按模块归属严格隔离（严禁跨模块直查表）：`cmn_*`、`tnt_*`、`dst_*`、`ord_*`、`cms_*`、`stl_*`、`int_*`。
6. **软删除与不可变账本分离**：
   - **主数据与配置表（支持软删除）**：统一采用 `deleted_at DATETIME(3) NULL` + `delete_token BIGINT NOT NULL DEFAULT 0`（未删为 `0`，软删时置为该行 `id`），所有业务唯一索引必须追加 `delete_token`（如 `(tenant_id, username, delete_token)`），彻底避免软删后无法重建同名记录。
   - **不可变单据、流水、审计与事件表（只追加）**：不设软删除列，**严禁 `DELETE` 及篡改业务金额**，仅通过状态机或新增红字/冲正记录演进。
7. **PII 与密钥字段保护**：手机号、收款信息、外部渠道密钥落库采用 AEAD（AES-GCM）密文存储；需精确查重的手机号配套带盐 HMAC 盲索引 `mobile_hash` 建唯一索引，列表展示使用脱敏字段（详见 [SECURITY.md](../SECURITY.md)）。
8. **迁移基线分界（V1 压平铁律）**：首次生产发布前，所有表结构压平为单一 `V1__init_schema.sql`，并与 `db/demo/` 演示种子数据目录物理隔离（生产 Profile 严禁加载演示数据）；**一旦发布生产环境，严禁修改任何已发布迁移脚本，一律追加 `V2+` 增量迁移**。

---

## 2. 核心领域 ER 关系图

```mermaid
erDiagram
    tnt_tenant ||--o{ dst_tier : "defines"
    tnt_tenant ||--o{ dst_distributor : "owns"
    dst_tier ||--o{ dst_distributor : "assigns"
    dst_distributor ||--o{ dst_distributor : "parent_id"
    dst_distributor ||--o{ ord_distribution_order : "direct_attribution"
    ord_distribution_order ||--|| ord_attribution_snapshot : "freezes"
    ord_distribution_order ||--|{ ord_order_item : "contains"
    ord_distribution_order ||--o{ ord_reverse_order : "has_after_sales"
    ord_order_item ||--o{ cms_commission_record : "generates"
    cms_commission_record ||--o{ cms_commission_reversal : "reverses"
    ord_reverse_order ||--o{ cms_commission_reversal : "triggers"
    dst_distributor ||--|| stl_account : "has_ledger"
    stl_account ||--o{ stl_ledger_entry : "appends"
    stl_account ||--o{ stl_withdrawal_request : "requests"
    stl_withdrawal_request ||--o{ stl_payout_order : "executes"
```

---

## 3. 分模块表结构清单（共 27 张核心表）

> 注：下方各表均默认隐含全局规范要求的 `created_at`、`updated_at`（`DATETIME(3) NOT NULL`）、`created_by`/`updated_by`（审计操作人 ID，视表按需）及 `extra_json`（可空），表中聚焦列出业务核心字段、软删除标识与关键索引。

### 3.1 `dms-common`（基础设施，4 张）

| 表名 | 职责 | 核心字段 | 核心索引 / 约束 |
| --- | --- | --- | --- |
| `cmn_outbox_event` | 本地事务事件表（不可删） | `id`, `tenant_id`, `aggregate_type`, `aggregate_id`, `event_type`, `payload_json`, `status` (`NEW`/`SENT`/`FAILED`), `retry_count`, `next_retry_at` | `idx_status_retry (status, next_retry_at)`、`idx_tenant_agg (tenant_id, aggregate_type, aggregate_id)` |
| `cmn_event_consume_log` | 通用事件消费幂等表（只追加不可删） | `id`, `tenant_id`, `consumer_group`, `event_key`, `consumed_at`, `extra_json` | `uk_tenant_consumer_event (tenant_id, consumer_group, event_key)` |
| `cmn_audit_log` | 用户操作审计日志表（只追加不可删） | `id`, `tenant_id`, `channel` (`platform`/`tenant`/`distributor`/`open`), `operator_id`, `action`, `target_type`, `target_id`, `result` (`SUCCESS`/`FAIL`), `client_ip`, `detail`, `trace_id` | `idx_tenant_created (tenant_id, created_at)`、`idx_tenant_operator (tenant_id, operator_id, created_at)`、`idx_tenant_action (tenant_id, action, created_at)`、`idx_created (created_at)` |
| `shedlock` | ShedLock 分布式定时任务锁（框架表豁免） | `name VARCHAR(64) PK`, `lock_until TIMESTAMP(3)`, `locked_at TIMESTAMP(3)`, `locked_by VARCHAR(255)` | `PRIMARY KEY (name)` |

---

### 3.2 `dms-tenant-iam`（租户与权限，5 张）

| 表名 | 职责 | 核心字段 | 核心索引 / 约束 |
| --- | --- | --- | --- |
| `tnt_tenant` | 平台租户主表（平台表，无 `tenant_id`，软删） | `id`, `tenant_code`, `tenant_name`, `status` (`ACTIVE`/`SUSPENDED`), `contact_name`, `contact_phone_encrypted`, `contact_phone_masked`, `deleted_at`, `delete_token` | `uk_tenant_code (tenant_code, delete_token)` |
| `tnt_tenant_setting` | 租户业务规则总配置（1:1，软删） | `id`, `tenant_id`, `auto_approve_distributor` (0/1), `self_purchase_commission` (0/1), `settlement_window_days` (默认 7/15), `max_commission_depth` (默认 2), `withdraw_min_amount` (分), `withdraw_fee_rate_bps` (万分比，默认 0), `withdraw_auto_approve_limit` (分，默认 0 关闭), `deleted_at`, `delete_token` | `uk_tenant (tenant_id, delete_token)` |
| `tnt_user` | 平台超管与租户运营账号（软删） | `id`, `tenant_id` (`0` 表示平台超管), `account_type` (`PLATFORM`/`TENANT`), `username`, `password_hash`, `mobile_encrypted`, `mobile_hash`, `mobile_masked`, `status`, `deleted_at`, `delete_token` | `uk_tenant_username (tenant_id, username, delete_token)`、`idx_tenant_mobile_hash (tenant_id, mobile_hash)` |
| `tnt_role` | RBAC 角色表（软删） | `id`, `tenant_id`, `role_code`, `role_name`, `permission_codes_json`, `deleted_at`, `delete_token` | `uk_tenant_role (tenant_id, role_code, delete_token)` |
| `tnt_user_role` | 账号与角色关联 | `id`, `tenant_id`, `user_id`, `role_id` | `uk_tenant_user_role (tenant_id, user_id, role_id)` |

---

### 3.3 `dms-distributor`（分销商网络，4 张）

| 表名 | 职责 | 核心字段 | 核心索引 / 约束 |
| --- | --- | --- | --- |
| `dst_tier` | 分销商等级与晋升规则（软删） | `id`, `tenant_id`, `tier_code`, `tier_name`, `tier_level` (整数，越大越高), `upgrade_rule_json` (累计结算业绩/有效单数/直推人数), `deleted_at`, `delete_token` | `uk_tenant_tier_level (tenant_id, tier_level, delete_token)`、`uk_tenant_tier_code (tenant_id, tier_code, delete_token)` |
| `dst_distributor` | 分销商主表与物化路径树（软删） | `id`, `tenant_id`, `distributor_no`, `invite_code`, `password_hash` (`VARCHAR(128) NULL`，BCrypt，可为空以兼容微信/外部导入), `mobile_encrypted` (AES-GCM 密文), `mobile_hash` (带盐 HMAC 盲索引), `mobile_masked` (脱敏展示), `wx_openid`, `nickname`, `parent_id` (`0` 为根节点), `ancestor_path` (`VARCHAR(1024)`, 如 `/0/101/205/`), `depth` (层级深度), `tier_id`, `tier_level`, `status` (`PENDING`/`ACTIVE`/`REJECTED`/`FROZEN`/`TERMINATED`), `settled_sales_amount` (累计结算业绩，分), `settled_order_count`, `direct_active_count`, `deleted_at`, `delete_token` | `uk_tenant_invite (tenant_id, invite_code, delete_token)`、`uk_tenant_mobile_hash (tenant_id, mobile_hash, delete_token)`、`idx_tenant_parent (tenant_id, parent_id)`、`idx_tenant_path (tenant_id, ancestor_path(255))` |
| `dst_reparent_log` | 移线审计日志（不可删） | `id`, `tenant_id`, `distributor_id`, `old_parent_id`, `new_parent_id`, `old_ancestor_path`, `new_ancestor_path`, `affected_subtree_count`, `reason`, `operator_id` | `idx_tenant_dist (tenant_id, distributor_id, created_at)` |
| `dst_tier_change_log` | 晋升与人工调级日志（不可删） | `id`, `tenant_id`, `distributor_id`, `old_tier_id`, `new_tier_id`, `change_type` (`AUTO_UPGRADE`/`MANUAL_ADJUST`), `trigger_order_id`, `reason`, `operator_id` | `idx_tenant_dist (tenant_id, distributor_id, created_at)` |

> **物化路径要点**：防环校验只需检查新上级的 `ancestor_path` 是否包含 `/{B.id}/`；移线时事务内更新 B 及子树 `ancestor_path` 与 `depth`，`dst_reparent_log.affected_subtree_count` 记录受影响子树节点总数（含被移线节点 B 本身及其所有受影响后代）；清退 B 时事务内将其直属下级 `parent_id` 改为 `B.parent_id` 并批量替换子树 `ancestor_path` 中的 `/{B.id}/` 为 `/`。

---

### 3.4 `dms-order`（正逆向分销订单，4 张）

| 表名 | 职责 | 核心字段 | 核心索引 / 约束 |
| --- | --- | --- | --- |
| `ord_distribution_order` | 正向分销订单主表（不可删） | `id`, `tenant_id`, `order_no`, `external_order_no`, `channel_code`, `distributor_id` (冗余直推分销商 ID), `buyer_external_id`, `is_self_purchase` (0/1), `total_paid_amount` (分), `freight_amount` (分), `commissionable_amount` (分，不含运费), `refunded_amount` (累计已退，分), `order_status` (`PAID`/`SHIPPED`/`RECEIVED`/`SETTLED`/`CLOSED`), `settlement_hold` (0/1，结算挂起标识), `paid_at` (NOT NULL，支付时间), `shipped_at`, `received_at`, `expected_settle_at` (`received_at + T+N`), `settled_at`, `closed_at` | `uk_tenant_ext_order (tenant_id, channel_code, external_order_no)`、`uk_tenant_order_no (tenant_id, order_no)`、`idx_tenant_dist_time (tenant_id, distributor_id, created_at)`、`idx_tenant_paid_at (tenant_id, paid_at)`、`idx_tenant_settled_at (tenant_id, settled_at)`、`idx_settle_scan (order_status, settlement_hold, expected_settle_at)` |
| `ord_order_item` | 订单行 SKU 明细（不可删） | `id`, `tenant_id`, `order_id`, `external_item_id`, `external_sku_id`, `external_category_id`, `sku_name`, `quantity`, `paid_amount` (扣除优惠后实付，不含运费，分), `commissionable_amount` (分), `refunded_quantity`, `refunded_amount` (累计已退，分) | `idx_tenant_order (tenant_id, order_id)`、`uk_tenant_order_ext_item (tenant_id, order_id, external_item_id)` |
| `ord_attribution_snapshot` | 下单时刻归因快照（1:1，不可删） | `id`, `tenant_id`, `order_id`, `direct_distributor_id`, `self_purchase_enabled` (下单时租户开关), `rule_version`, `chain_json` (有序上级链 `[{distributorId, level, tierId, tierLevel}]`) | `uk_tenant_order (tenant_id, order_id)` |
| `ord_reverse_order` | 逆向售后单（三态，不可删） | `id`, `tenant_id`, `reverse_no`, `external_reverse_no`, `order_id`, `reverse_type` (`REFUND_ONLY`/`RETURN_REFUND`), `status` (`PROCESSING`/`REFUNDED`/`CLOSED`), `refund_amount` (分), `has_item_detail` (0/1，无行明细时按实付占比分摊), `items_json` (关联 `order_item_id` 与行退款额/数量), `applied_at` (NOT NULL，售后申请时间), `refunded_at`, `closed_at` | `uk_tenant_ext_reverse (tenant_id, external_reverse_no)`、`uk_tenant_reverse_no (tenant_id, reverse_no)`、`idx_tenant_order_status (tenant_id, order_id, status)`、`idx_tenant_applied_at (tenant_id, applied_at)`、`idx_tenant_refunded_at (tenant_id, refunded_at)` |

---

### 3.5 `dms-commission`（分润规则与核算，4 张）

| 表名 | 职责 | 核心字段 | 核心索引 / 约束 |
| --- | --- | --- | --- |
| `cms_rule` | 租户分润规则方案（软删） | `id`, `tenant_id`, `rule_name`, `version`, `strategy_type` (`MULTI_LEVEL_RATE`/`TIER_DIFF`/`HYBRID`), `rule_config_json` (各层级比例与各等级极差费率，万分比), `is_default` (0/1), `status` (`ACTIVE`/`INACTIVE`), `deleted_at`, `delete_token` | `idx_tenant_status (tenant_id, status, delete_token)` |
| `cms_rule_item_override` | 外部 SKU/类目分润覆盖（软删） | `id`, `tenant_id`, `rule_id`, `scope_type` (`SKU`/`CATEGORY`), `external_target_id`, `participate` (0/1，是否参与分润), `override_config_json`, `deleted_at`, `delete_token` | `uk_tenant_rule_target (tenant_id, rule_id, scope_type, external_target_id, delete_token)` |
| `cms_commission_record` | 正向分润明细（不可删） | `id`, `tenant_id`, `order_id`, `order_item_id`, `beneficiary_distributor_id`, `commission_type` (`DIRECT`/`INDIRECT`/`TIER_DIFF`), `depth_level`, `commissionable_amount` (分), `rate_bps` (万分比), `commission_amount` (分), `reversed_amount` (累计已冲正，分), `status` (`PENDING`/`SETTLED`/`FULLY_REVERSED`), `settled_at`, `reversed_at` (全额冲正时间) | `uk_idempotent_item_ben (tenant_id, order_item_id, beneficiary_distributor_id, commission_type)`、`idx_tenant_ben_status (tenant_id, beneficiary_distributor_id, status)`、`idx_tenant_order (tenant_id, order_id)`、`idx_tenant_settled_at (tenant_id, settled_at)`、`idx_tenant_created_at (tenant_id, created_at)` |
| `cms_commission_reversal` | 分润冲正流水（Append-Only，不可删） | `id`, `tenant_id`, `reverse_order_id`, `order_id`, `order_item_id`, `commission_record_id`, `beneficiary_distributor_id`, `reversal_amount` (分), `source_status` (`FROZEN`/`SETTLED`，标识扣冻结还是扣可提现) | `uk_idempotent_rev (tenant_id, reverse_order_id, commission_record_id)`、`idx_tenant_order (tenant_id, order_id)` |

---

### 3.6 `dms-settlement`（结算账户与打款，4 张）

| 表名 | 职责 | 核心字段 | 核心索引 / 约束 |
| --- | --- | --- | --- |
| `stl_account` | 分销商结算账户（4 非负余额列 + 乐观锁，不可删） | `id`, `tenant_id`, `distributor_id`, `frozen_amount` (分，>=0), `withdrawable_amount` (分，>=0), `pending_withdraw_amount` (分，>=0), `arrears_amount` (待抵扣欠款，分，>=0), `version` (`INT NOT NULL DEFAULT 0`), `status` (`NORMAL`/`FROZEN`) | `uk_tenant_dist (tenant_id, distributor_id)` |
| `stl_ledger_entry` | 资金流水账本（Append-Only，不可删） | `id`, `tenant_id`, `account_id`, `distributor_id`, `idempotency_key`, `biz_type` (`COMM_FREEZE`/`COMM_SETTLE`/`ARREARS_OFFSET`/`REV_DEDUCT_FROZEN`/`REV_DEDUCT_WITHDRAWABLE`/`REV_TO_ARREARS`/`WITHDRAW_FREEZE`/`WITHDRAW_SUCCESS`/`WITHDRAW_REFUND`/`MANUAL_CLEARANCE`), `biz_no`, `bucket` (`FROZEN`/`WITHDRAWABLE`/`PENDING_WITHDRAW`/`ARREARS`), `delta_amount` (有符号变动额，分), `balance_before` (分), `balance_after` (分) | `uk_tenant_idem (tenant_id, idempotency_key)`、`idx_tenant_dist_time (tenant_id, distributor_id, created_at)`、`idx_tenant_biz (tenant_id, biz_type, biz_no)` |
| `stl_withdrawal_request` | 提现申请单（不可删） | `id`, `tenant_id`, `withdraw_no`, `distributor_id`, `account_id`, `apply_amount` (分), `fee_amount` (手续费，分), `actual_amount` (实到，分), `payout_channel` (`WECHAT`/`ALIPAY`/`BANK`), `payee_info_encrypted` (AES-GCM 收款信息密文), `payee_info_masked` (脱敏展示), `status` (`PENDING_REVIEW`/`APPROVED`/`REJECTED`/`PAYING`/`PAID`/`PAY_FAILED`/`TERMINATED`), `reviewer_id`, `reviewed_at`, `paid_at`, `terminated_at`, `reject_or_terminate_reason` | `uk_tenant_withdraw_no (tenant_id, withdraw_no)`、`idx_tenant_dist_status (tenant_id, distributor_id, status)`、`idx_tenant_reviewed_at (tenant_id, reviewed_at)`、`idx_tenant_paid_at (tenant_id, paid_at)`、`idx_tenant_created_at (tenant_id, created_at)` |
| `stl_payout_order` | 打款执行单（支持失败重试，不可删） | `id`, `tenant_id`, `payout_no`, `withdrawal_id`, `attempt_no` (第几次打款尝试), `payout_channel`, `amount` (分), `channel_trade_no`, `status` (`INIT`/`PAYING`/`PAID`/`PAY_FAILED`), `fail_code`, `fail_message`, `next_query_at` (超时查单时间), `paid_at`, `failed_at` | `uk_tenant_payout_no (tenant_id, payout_no)`、`uk_withdraw_attempt (tenant_id, withdrawal_id, attempt_no)`、`idx_paying_query (status, next_query_at)`、`idx_tenant_created_at (tenant_id, created_at)`、`idx_tenant_paid_at (tenant_id, paid_at)` |

---

### 3.7 `dms-integration`（外部集成防腐层，2 张）

| 表名 | 职责 | 核心字段 | 核心索引 / 约束 |
| --- | --- | --- | --- |
| `int_channel_config` | 外部商城/打款通道配置（软删） | `id`, `tenant_id`, `channel_type` (`MALL_WEBHOOK`/`PAYOUT_WECHAT`/`PAYOUT_ALIPAY`/`PAYOUT_BANK`), `channel_code`, `app_key`, `secret_encrypted` (AES-GCM 密文，严禁明文落库), `extra_config_json`, `status`, `deleted_at`, `delete_token` | `uk_tenant_channel (tenant_id, channel_type, channel_code, delete_token)` |
| `int_callback_log` | 外部回调原始日志与防重（不可删） | `id`, `tenant_id`, `channel_code`, `event_id` (外部事件唯一号), `event_type`, `payload_json` (脱敏后原文), `process_status` (`RECEIVED`/`PROCESSED`/`FAILED`), `error_message` | `uk_tenant_event (tenant_id, channel_code, event_id)`、`idx_status_time (process_status, created_at)` |

---

## 4. 关键约束与自动化门禁验证

1. **五层防重与幂等**：正向单 `(tenant_id, channel_code, external_order_no)`、逆向单 `(tenant_id, external_reverse_no)`、分润明细 `(tenant_id, order_item_id, beneficiary_distributor_id, commission_type)`、冲正流水 `(tenant_id, reverse_order_id, commission_record_id)`、资金流水 `(tenant_id, idempotency_key)` 共同兜底。
2. **资金守恒验证**：任一时刻对任意 `stl_account`，按 `bucket` 分组求和 `stl_ledger_entry.delta_amount` 必须严格等于 `stl_account` 对应的四个余额列，且四列均 `>= 0`。
3. **Schema 自动化门禁（Integration Test）**：
   - 在 Testcontainers MySQL 8.0 空库执行完整 Flyway 迁移，自动校验全库满足：合法模块前缀、全表非空 `created_at`/`updated_at`（`shedlock` 除外）、表/列中文注释、0 物理外键、0 自增主键、软删表包含 `delete_token` 唯一键。
   - 自动比对迁移产出的物理结构与 [docs/generated/db-schema.md](../generated/db-schema.md)，发生漂移直接失败。
