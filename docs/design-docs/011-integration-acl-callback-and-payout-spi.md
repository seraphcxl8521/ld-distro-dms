# 011 外部集成防腐层（ACL）：开放回调验签幂等、渠道配置治理与打款通道 SPI 设计

- **状态**：Accepted
- **最近更新**：2026-12-28
- **关联文档**：[ARCHITECTURE.md](../../ARCHITECTURE.md)、[GLOSSARY.md](../../GLOSSARY.md)、[SECURITY.md](../SECURITY.md)、[core-business-flows.md](../product-specs/core-business-flows.md)、[001-modular-monolith-and-module-boundaries.md](001-modular-monolith-and-module-boundaries.md)、[005-database-schema-design.md](005-database-schema-design.md)、[006-api-contract-and-auth.md](006-api-contract-and-auth.md)、[010-order-lifecycle-snapshot-and-reverse-flow.md](010-order-lifecycle-snapshot-and-reverse-flow.md)

## 背景与问题

`dms-integration` 作为系统与外部商城、ERP 及三方支付打款通道之间的防腐层（ACL），需要同时承接入站业务回调、租户级渠道密钥治理与出站打款抽象。在进入编码前，需明确以下核心边界与取舍：

1. **交付边界与出站打款解耦**：`dms-order` 已实现并暴露 7 个写侧命令（本决策立项时 `dms-settlement` 尚未实现，后续已在主线独立实现并通过自身验收）；需避免在 `dms-integration` 过早绑定真实三方支付网关，同时为未来结算打款锁定稳定的三态 SPI 契约与安全护栏。当前 `dms-integration` 的 `PayoutGatewayFacade` 与 `dms-settlement` 的 `PayoutChannelPort` 均装配于 `dms-app`，两者保持独立、无直接模块依赖。
2. **开放回调安全防线**：`/api/open/**` 不走 Sa-Token 会话，仅凭请求头 `X-App-Key` 反查租户与渠道密钥；必须杜绝跨租户 `app_key` 碰撞、未授权流量打爆 Redis Nonce、伪造 `channelCode` 串渠道以及超大报文 OOM 攻击。
3. **回调日志留痕与重试语义**：下游 `dms-order` 业务校验失败（如乱序先推发货后推支付）会触发事务回滚；回调日志必须可靠留痕 `FAILED` 状态，同时允许上游按原 `X-Event-Id` 退避重试并在成功后幂等回放。
4. **渠道密钥生命周期**：入站商城回调（`MALL_WEBHOOK`）与出站打款通道（`PAYOUT_*`）的密钥来源不同，需明确生成、加密存储、一次性展示、轮换生效与审计口径。

## 约束

- **模块单向依赖**：`dms-integration` 仅单向依赖 `dms-common`、`dms-tenant-iam`（校验租户活跃状态与权限点）与 `dms-order`（调用 `OrderCommandFacade`），严禁循环依赖，严禁跨模块直查对方数据库表。
- **安全红线**：遵循 [SECURITY.md](../SECURITY.md)，所有渠道密钥经 `PiiCryptoService`（AES-256-GCM）加密存储，列表/详情永不回显明文；出站打款调用严禁包裹在数据库 `@Transactional` 内；Redis 防重放故障时采取 Fail-Closed 策略。
- **V1 Schema 压平窗口**：当前处于未上线阶段，允许在 `V1__init_schema.sql` 补充 `int_channel_config` 唯一约束并同步重生成 [db-schema.md](../generated/db-schema.md)。

## 决策

### 1. 本次交付范围

- **入站开放回调**：完整实现 `/api/open/v1/**` 验签防重放过滤器、回调日志幂等管道与 `OrderCommandFacade` 路由适配。
- **租户后台治理**：实现 `/api/tenant/v1/integration/channels/**` 渠道配置管理与 `/api/tenant/v1/integration/callbacks/**` 回调日志只读查询，复用现有 `tenant:setting:read` / `tenant:setting:write` 权限点（不扩张内置角色权限矩阵）。
- **出站打款 SPI 骨架**：定义 `PayoutGatewayFacade` 与 `PayoutChannelAdapter` 三态 SPI 契约，并提供仅供非生产环境测试的 `SimulatedPayoutChannelAdapter`，本次不接入真实三方支付 HTTP 网关。

### 2. Schema 补齐：`int_channel_config.app_key` 全局唯一约束

在 `V1__init_schema.sql` 中为 `int_channel_config` 增加唯一索引：

```sql
UNIQUE KEY uk_channel_app_key (channel_type, app_key, delete_token)
```

- 确保 `MALL_WEBHOOK` 类型的 `app_key` 在全平台活跃记录中全局唯一，彻底杜绝跨租户 `X-App-Key` 碰撞与反查歧义；
- 结合 `delete_token` 保持软删除后可重建语义，并同步重生成 `docs/generated/db-schema.md`。

### 3. 开放回调 7 端点契约与统一验签防重放管道

#### 3.1 端点列表（按业务事件拆分强类型 REST 端点）

所有端点均在 `/api/open/v1/**` 下，统一通过 OpenAuth 过滤器鉴权并路由至 `OrderCommandFacade`：

| 端点 | `event_type` | 下游调用 |
| --- | --- | --- |
| `POST /api/open/v1/orders/paid` | `ORDER_PAID` | `OrderCommandFacade.createPaidOrder` |
| `POST /api/open/v1/orders/shipped` | `ORDER_SHIPPED` | `OrderCommandFacade.markShipped` |
| `POST /api/open/v1/orders/received` | `ORDER_RECEIVED` | `OrderCommandFacade.markReceived` |
| `POST /api/open/v1/orders/completed` | `ORDER_COMPLETED` | `OrderCommandFacade.markCompleted` |
| `POST /api/open/v1/orders/reverse/apply` | `REVERSE_APPLIED` | `OrderCommandFacade.applyReverseOrder` |
| `POST /api/open/v1/orders/reverse/refund` | `REVERSE_REFUNDED` | `OrderCommandFacade.refundReverseOrder` |
| `POST /api/open/v1/orders/reverse/close` | `REVERSE_CLOSED` | `OrderCommandFacade.closeReverseOrder` |

#### 3.2 验签与防重放执行顺序

1. **请求体上限保护**：缓存原始请求体字节流用于计算 `SHA256(RAW_REQUEST_BODY_BYTES)`，单次请求体上限 **1 MB**，超限直接返回 `400`。
2. **必填头与时间窗校验**：校验 `X-App-Key`、`X-Timestamp`（允许服务端时钟偏差 **±300s**）、`X-Nonce`、`X-Event-Id`、`X-Signature`，缺失或超窗直接返回 `401`。
3. **渠道反查**：在 `TenantContext.runIgnoreTenant(...)` 下按 `(channel_type = 'MALL_WEBHOOK', app_key)` 查询 `int_channel_config`；记录不存在或 `status != ACTIVE` 直接返回 `401`（不解密密钥）。
4. **签名比对**：解密 `secret_encrypted`（若密文损坏/格式非法，记录安全审计日志并返回 `401`，不泄露内部异常），按 [006-api-contract-and-auth.md](006-api-contract-and-auth.md) 规范拼接 canonical 原文，使用常量时间比较（`MessageDigest.isEqual`）校验 HMAC-SHA256，不匹配返回 `401`。
5. **Redis Nonce 防重放（Fail-Closed）**：验签通过后再执行 Redis `SETNX`，键为 `dms:open:nonce:{tenantId}:{channelCode}:{nonce}`，TTL 为 **600s**；已存在返回 `401`；Redis 不可用时 Fail-Closed 直接拒绝并返回 `500`。
6. **租户活跃校验与上下文绑定**：调用 `TenantQueryFacade.isTenantActive(tenantId)`，租户停用返回 `40302 TENANT_SUSPENDED`；校验通过后绑定 `TenantContext` 与回调鉴权上下文（含 `tenantId`、`channelCode`、`eventId`），在 `finally` 中无条件清理。
7. **`channelCode` 权威归属**：传给 `OrderCommandFacade` 的 `channelCode` 一律取自验签上下文（`int_channel_config.channel_code`），严禁信任请求体中的同名字段。

### 4. `int_callback_log` 幂等状态机、独立事务留痕与脱敏

- **落库门槛**：验签失败的请求只写 `SecurityAuditLogger` 安全日志，**不写** `int_callback_log`。
- **唯一键与重试语义**：按 `(tenant_id, channel_code, event_id)` 唯一去重：
  - `PROCESSED`：直接返回 `HTTP 200` 与 `extra_json` 中缓存的首次结果摘要（`idempotentReplay = true`），不重复调用下游；
  - `FAILED`：允许上游携带原 `X-Event-Id`（配合新的 `X-Timestamp` 与 `X-Nonce`）原地重跑（抢占更新为 `RECEIVED` 后执行）；
  - `RECEIVED`（并发处理中）：返回 `409 Conflict`，提示上游稍后重试。
- **独立事务留痕**：`RECEIVED` 占位、`PROCESSED` 完结与 `FAILED` 落盘均使用独立事务（`REQUIRES_NEW`），确保下游 `dms-order` 抛出业务异常并回滚时，失败状态与截断后的 `error_message`（<= 500 字符，不含堆栈）仍可靠入库。
- **下游异常透传**：`dms-order` 抛出 `BusinessException`（如 `404`、`40904`、`42206`–`42209`）时，先将回调日志置为 `FAILED`，再按原语义化 HTTP 状态码返回给上游。
- **敏感字段脱敏**：写入 `int_callback_log.payload_json` 前对 JSON 树递归脱敏常见敏感键名（`mobile`、`phone`、`idCard`、`bankCard`、`secret`、`token`、`password` 等）。
- **后台只读查询**：`/api/tenant/v1/integration/callbacks` 仅提供只读分页查询与详情排查（`pageSize <= 100`，`sortBy` 枚举白名单，时间区间 `[from, to)`），不提供后台重放，确保上游商城为唯一事实源。

### 5. 渠道配置管理与密钥生命周期

| 渠道类型 | `app_key` 与 `secret` 来源 | 明文展示策略 | 轮换策略 |
| --- | --- | --- | --- |
| `MALL_WEBHOOK` | 服务端生成高熵 `appKey`（如 `ak_` + 24 位随机）与 32 字节随机 `secret` | **仅创建与轮换响应一次性返回明文 `secret`**；列表/详情永不回显 | `POST .../rotate-secret` 新密钥**立即生效、旧密钥立即作废**（平滑切换可新建第二条渠道编码） |
| `PAYOUT_WECHAT` / `PAYOUT_ALIPAY` / `PAYOUT_BANK` | 租户录入三方平台颁发的 `appKey`、`secret` 与 `extraConfigJson` | 永不回显明文（更新时 `secret` 留空保持原密文） | 通过更新接口替换密文 |

- 所有创建、更新、轮换、启停与软删除操作均记录 `SecurityAuditLogger` 审计日志（不含明文密钥）。

### 6. 出站打款 SPI 契约（`PayoutGatewayFacade`）

- 对外暴露 `PayoutGatewayFacade`，提供 `executePayout(PayoutExecuteCommand)` 与 `queryPayout(PayoutQueryCommand)`。
- 返回状态强制三态枚举 `PayoutGatewayStatus`：
  - `SUCCESS`：明确成功（附 `channelTradeNo`）；
  - `PENDING`：渠道受理中、网络超时或未知状态（调用方必须转定时查单，严禁直接重试或退回）；
  - `FAILED`：明确失败（附 `failureCode` / `failureReason`，调用方保持冻结交财务人工处置）。
- 内部按 `channel_type` 路由至 `PayoutChannelAdapter` SPI；实现层严禁声明 `@Transactional`。
- 内置 `SimulatedPayoutChannelAdapter` 供本地与集成测试模拟三态行为，并强制标注 **`@Profile("!prod")`**；生产环境不装配模拟适配器，未配置真实适配器时调用打款路由抛出 `422` 业务错误。

## 备选方案

- **统一单端点 `POST /api/open/v1/callbacks` 按 `eventType` 分发**：弱化 OpenAPI 强类型契约与 Bean Validation 校验，与 `006` 既有路径风格不符，故放弃。
- **先写 Redis Nonce 再验签**：攻击者可用伪造签名恶意消耗合法 `X-Nonce` 或打爆 Redis 内存，故改为验签通过后再写 Nonce。
- **允许租户后台一键重放 `FAILED` 回调日志**：`payload_json` 已做敏感字段脱敏，重放存在数据失真与偏离上游事实源风险，故改为只读排查、由上游按原 `X-Event-Id` 重试。
- **密钥轮换提供双密钥宽限期**：需改动表结构或引入多密文并发解密复杂度，一期通过“立即生效 + 新建第二渠道平滑迁移”满足需求，保持模型简洁。

## 影响

- **Schema 变更**：`V1__init_schema.sql` 中 `int_channel_config` 新增 `uk_channel_app_key (channel_type, app_key, delete_token)`，同步更新 [db-schema.md](../generated/db-schema.md)。
- **模块依赖**：`dms-integration/pom.xml` 新增对 `dms-tenant-iam` 与 `dms-order` 的单向依赖。
- **装配层**：`dms-app` 装配开放回调验签 Filter（仅拦截 `/api/open/**`）与 Open/Tenant 控制器，与 `IamChannelInterceptor`（拦截 `/api/platform/**`、`/api/tenant/**`、`/api/distributor/**`）互不干扰。

## 验证方式

1. `make generate-db-schema` 后运行 `SchemaGateTest` 与 `SourceArchitectureGuardTest`，确认无漂移、0 `${...}`、0 跨模块表访问。
2. 单元测试覆盖：canonical 签名比对、±300s 时间窗、Nonce 重放与 Redis 异常 Fail-Closed、1 MB 报文上限、JSON 敏感字段递归脱敏、回调状态机（`RECEIVED`/`PROCESSED`/`FAILED` 重试与 409 并发冲突）、`MALL_WEBHOOK` 密钥生成与一次性回显、`SimulatedPayoutChannelAdapter` 三态行为。
3. 真实 MySQL + Redis 集成测试（`make verify-integration`）验证：租户创建 `MALL_WEBHOOK` 渠道 → 签名推送正向订单与逆向退款回调直达 `dms-order` → 重复 `X-Event-Id` 幂等返回 `200` 且仅落单一次 → 篡改签名/过期时间戳/重放 Nonce 返回 `401` → 跨租户 `app_key` 唯一约束生效。
