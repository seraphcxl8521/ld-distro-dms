# 006 四通道 API 契约、租户上下文解析与开放回调验签协议

- **状态**：Accepted
- **最近更新**：2026-12-28
- **关联文档**：[ARCHITECTURE.md](../../ARCHITECTURE.md)、[SECURITY.md](../SECURITY.md)、[FRONTEND.md](../FRONTEND.md)、[002-saas-shared-db-tenant-isolation.md](002-saas-shared-db-tenant-isolation.md)

## 背景与问题

`dms-app` 对外暴露四条逻辑隔离的 HTTP 通道（`/api/platform/**`、`/api/tenant/**`、`/api/distributor/**`、`/api/open/**`），分别服务平台超管、租户运营/财务、分销商移动端与外部商城/ERP。若在业务编码前未锁定统一的租户解析来源、开放接口验签规范、错误码语义与分页/金额传输格式，极易引发两类问题：
1. **越权与串租风险**：如果接口信任前端传入的 `X-Tenant-Id` 或共用一套全局开放密钥，攻击者可篡改请求头读写跨租户数据。
2. **前后端及外部对接碎片化**：分页字段、排序白名单、金额单位（元 vs 分）与状态码口径不统一，导致前端重复适配、监控难以区分 4xx 业务错误与 5xx 系统故障。

## 约束

- 严格遵守 [SECURITY.md](../SECURITY.md) 的默认拒绝、租户强隔离、防重放幂等与 `pageSize <= 100` 红线。
- 复用 `dms-common` 既有 `ApiResponse<T>(code, message, data, traceId)` 与 5 位整型 `ErrorCode` 编码体系。
- 金额在全链路保持整数分（`BIGINT` / `Long`），避免 JSON 浮点序列化精度损失。

## 决策

### 1. 四通道认证与 `tenant_id` 权威解析来源

| 通道前缀 | 认证体系（Sa-Token / 过滤器） | `tenant_id` 权威来源 | 安全红线 |
| --- | --- | --- | --- |
| `/api/platform/**` | Sa-Token 独立 `platform` 账号体系 | 默认不绑定业务租户；操作具体租户时通过路径/参数显式传入 `tenantId` 并经平台白名单放行 | 严禁被 `tenant`/`distributor` Token 访问 |
| `/api/tenant/**` | Sa-Token 独立 `tenant` 账号体系 + RBAC | 仅登录接口通过 `tenantCode` 定位租户并签发强绑定单一 `tenant_id` 的 Token；后续请求一律从 Token/Session 读取 | **严禁信任前端传入的 `X-Tenant-Id`** |
| `/api/distributor/**` | Sa-Token 独立 `distributor` 账号体系 | 仅 `POST /api/distributor/v1/auth/login` 与 `/api/distributor/v1/auth/register` 在白名单内无需 Token；登录通过 `tenantCode` 或小程序 `appId` 定位租户并签发强绑定单一 `tenant_id` 的 Token；`/logout`、`/change-password` 及 `/portal/**` 均需有效 `distributor` Token，后续请求一律从 Token/Session 读取 | 账号冻结/清退时立即踢下线失效 Token；严禁信任 `X-Tenant-Id` |
| `/api/open/**` | 开放回调验签过滤器（无 Sa-Token） | 按请求头 `X-App-Key` 唯一反查 `int_channel_config.tenant_id` | 密钥按租户隔离（AES-GCM 加密存储），严禁全局共享密钥 |

- 前端认证头统一使用 `Authorization: Bearer <token>`；请求链路由 `TraceIdFilter` 透传或生成 `X-Trace-Id` 并回传响应头与响应体 `traceId`。

### 2. `/api/open/**` 开放回调防重放验签与幂等协议

1. **密钥归属**：以租户级 `int_channel_config`（`channel_type = MALL_WEBHOOK`、`status = ACTIVE`）为唯一权威来源，移除或不再依赖全局单套开放密钥。
2. **必填请求头**：
   - `X-App-Key`：租户渠道唯一标识；
   - `X-Timestamp`：Unix 秒级时间戳，允许服务端时钟偏差 **±300 秒**，超窗直接拒绝（`401`）；
   - `X-Nonce`：单次请求随机串（建议 UUID/16+ 位随机字符串），在时间窗内配合 Redis 防重放；
   - `X-Event-Id`：上游事件全局唯一幂等键；
   - `X-Signature`：小写十六进制 HMAC-SHA256 签名。
3. **签名原文拼接规范**：
   ```text
   canonical = HTTP_METHOD + "\n"
             + REQUEST_PATH + "\n"
             + X_TIMESTAMP + "\n"
             + X_NONCE + "\n"
             + LOWER_HEX(SHA256(RAW_REQUEST_BODY_BYTES))
   signature = LOWER_HEX(HMAC_SHA256(channel_secret, canonical))
   ```
   - `HTTP_METHOD` 全大写（如 `POST`）；`REQUEST_PATH` 为不含域名的规范路径（如 `/api/open/v1/orders/paid`）；空请求体使用空字节数组的 SHA-256。
   - 签名比对必须使用常量时间比较（`MessageDigest.isEqual`）。
4. **幂等与防重行为**：
   - 验签通过后按 `(tenant_id, channel_code, event_id)` 落盘 `int_callback_log` 唯一键；
   - 若 `X-Event-Id` 已处理成功，直接返回 `HTTP 200` 与幂等成功响应体，不重复创建订单或触发分润；
   - `/api/open/v1/**` 的订单与逆向回调可选传入业务时间字段（ISO-8601 本地时间 `LocalDateTime`，如 `2026-12-28T12:00:00`），缺省回退服务端当前时间，保持对既有调用方的向后兼容（详见 [013-document-query-time-fields-and-controlled-export.md](013-document-query-time-fields-and-controlled-export.md)）。

### 3. 语义化 HTTP 状态码与业务错误码

采用 **语义化 HTTP 状态码 + 统一 `ApiResponse<T>`**，便于网关监控区分客户端/业务错误（4xx）与服务端故障（5xx）：

| HTTP 状态码 | 业务错误码段 | 语义与典型场景 |
| --- | --- | --- |
| `200 OK` | `0` | 成功（含幂等重放成功） |
| `400 Bad Request` | `40000`–`40099` | 参数缺失、格式错误、非法枚举、`pageSize > 100`、非法 `sortBy` |
| `401 Unauthorized` | `40100`–`40199` | 未登录、Token 过期/被踢、`X-Signature` 无效、`X-Timestamp` 超窗 |
| `403 Forbidden` | `40300`–`40399` | 无 RBAC 权限、跨通道访问、分销商账号已冻结/清退（含细分错误码：`40303 DISTRIBUTOR_PENDING` 入驻审核中、`40304 DISTRIBUTOR_REJECTED` 入驻申请已拒绝、`40305 DISTRIBUTOR_NOT_ACTIVE` 当前状态不可用） |
| `404 Not Found` | `40400`–`40499` | 目标租户/分销商/订单/提现单在当前租户下不存在 |
| `405 Method Not Allowed` | `40500` | 只读端点收到不支持的写方法（`GlobalExceptionHandler` 捕获 `HttpRequestMethodNotSupportedException`，如只读订单接口的 `POST/PUT/DELETE`） |
| `409 Conflict` | `40900`–`40999` | 乐观锁 `version` 冲突、分布式锁争用失败、唯一键重复、订单域 `40904 ORDER_IDEMPOTENCY_CONFLICT`（外部订单号重复且核心字段不一致）、分润域 `40905 COMMISSION_OVERRIDE_EXISTS`（同一分润规则下已存在相同维度与目标的覆盖配置） |
| `422 Unprocessable Entity` | `42200`–`42299` | 语义合法但业务规则拒绝（如 `42204 DISTRIBUTOR_TREE_CYCLE` 移线成环、`42205 DISTRIBUTOR_TREE_DEPTH_EXCEEDED` 关系树深度超上限；订单域 `42206 ORDER_AMOUNT_INVALID` 金额校验未通过、`42207 ORDER_STATE_INVALID` 当前状态不允许该操作、`42208 REVERSE_AMOUNT_EXCEEDED` 超出剩余可退金额、`42209 REVERSE_QUANTITY_EXCEEDED` 超出剩余可退数量；结算域 `42210 SETTLEMENT_ACCOUNT_FROZEN` 结算账户已止付冻结禁止提现、`42211 SETTLEMENT_HAS_ARREARS` 存在待抵扣欠款禁止提现、`42212 SETTLEMENT_INSUFFICIENT_BALANCE` 可提现余额不足、`42213 WITHDRAWAL_IN_PROGRESS_EXISTS` 存在未终结提现单、`42214 WITHDRAWAL_AMOUNT_INVALID` 提现金额低于门槛或实到金额不足1分、`42215 WITHDRAWAL_STATE_INVALID` 提现单当前状态不允许该操作、`42216 SETTLEMENT_PENDING_WITHDRAW_BLOCKED` 存在在途打款金额禁止核销或清退；分润域 `42217 COMMISSION_RULE_INVALID` 分润规则或覆盖配置校验未通过、`42218 COMMISSION_RULE_ACTIVE_DELETE_FORBIDDEN` 启用态分润规则禁止直接删除，请先停用；导出行数预检 `42219 EXPORT_ROW_LIMIT_EXCEEDED` 导出数据量超出单次上限，须返回 JSON 且不输出残缺 CSV） |
| `429 Too Many Requests` | `42900`–`42999` | 导出或高频接口限流（当前导出限流返回 `42900 TOO_MANY_REQUESTS`，须同时返回 `Retry-After` 秒级响应头） |
| `500 Internal Server Error` | `50000` | 未预期服务端异常（响应体严禁泄露堆栈、SQL 或敏感字段） |

### 4. 分页、排序、时间范围与金额传输契约

- **分页请求**：`pageNo`（默认 `1`，最小 `1`）、`pageSize`（默认 `20`，最大 `100`）；
- **分页响应**：`data` 统一结构为 `{ "items": [...], "total": 0, "pageNo": 1, "pageSize": 20 }`；
- **排序与时间范围**：统一使用 `timeField`（缺省 `createdAt`）、`from` + `to`（左闭右开 `[from, to)`，ISO-8601 或约定毫秒时间戳，同一接口保持一致）、`sortBy`（缺省 `createdAt`）与 `sortDir`（`ASC`/`DESC`，缺省 `DESC`）；`timeField` 与 `sortBy` 必须经服务端枚举白名单映射至物理列，非法参数返回 `400`，严禁透传前端列名；
- **受控导出**：租户端导出需对应域读权限 AND `export:execute`，分销商端仅 `ACTIVE` 且只能导出本人数据；导出强制同时传入 `from`/`to` 且跨度不超过 93 天，超行数上限返回 `422`/`42219` 且不输出残缺 CSV，触发限流返回 `429`/`42900` + `Retry-After`；响应为同步流式 UTF-8 BOM CSV（`text/csv; charset=UTF-8`），执行 RFC-4180 转义、公式注入前置单引号、金额元/比例百分比格式化、PII 脱敏与结构化导出审计（详见 [013-document-query-time-fields-and-controlled-export.md](013-document-query-time-fields-and-controlled-export.md)）；
- **金额单位**：API 请求与响应中的金额字段一律采用 **整型分（`Long`）**，比例字段一律采用 **整型万分比（`Integer`，`10000 = 100%`）**；前端负责格式化展示元/百分比。

## 备选方案

- **所有错误一律返回 HTTP 200，仅靠 `code` 区分**：会掩盖网关/APM 层面的 4xx/5xx 指标，不利于告警与重试策略区分，故放弃。
- **已认证请求靠前端请求头 `X-Tenant-Id` 指定租户**：增加水平越权风险与每接口手工校验负担，故放弃。
- **金额按字符串元（`"12.34"`）传输**：增加前后端与数据库（`BIGINT` 分）反复换算和舍入歧义，故放弃。

## 影响

- **正向影响**：四通道认证边界、租户上下文防串租、开放回调验签与前后端数据契约完全明确，可直接作为 OpenAPI 定义、前端 Axios/uni.request 封装与集成测试的依据。
- **代价**：`dms-common` 的 `ErrorCode` 需补充 `42200`（`UNPROCESSABLE_ENTITY`）及细分业务码（当前已含分销商错误码 `40303`/`40304`/`40305`/`42204`/`42205`、订单域错误码 `40904`/`42206`–`42209`、结算域错误码 `42210`–`42216`、分润域错误码 `40905`/`42217`/`42218` 与导出错误码 `42219`/`42900`，与 `ErrorCode.java` 保持一致）；`GlobalExceptionHandler` 需将 `HttpRequestMethodNotSupportedException` 映射为 HTTP `405` / `40500`，并将导出限流映射为 HTTP `429` + `Retry-After`；前端请求拦截器需统一处理 `401/403/405/409/422/429` 状态码。

## 验证方式

- 针对四通道与开放回调编写集成测试：
  1. 租户 A 的 Token 携带伪造 `X-Tenant-Id: B` 请求时，上下文仍严格锁定租户 A，无法读取或修改租户 B 数据；
  2. 分销商 Token 请求 `/api/tenant/**` 或 `/api/platform/**` 返回 `403`；被冻结分销商的旧 Token 立即返回 `401`/`403`；
  3. `/api/open/**` 篡改请求体、过期时间戳（> 300s）返回 `401`，重复 `X-Event-Id` 返回 `200` 且仅落单一次；
  4. 列表接口传入 `pageSize=101` 或非法 `sortBy` 返回 `400`；只读订单端点收到 `POST/PUT/DELETE` 返回 HTTP `405`（`code=40500`）而非 `500`。
