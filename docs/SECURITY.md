# Security

> 职责：记录安全、隐私、权限、接口风控与数据保护约束；安全基线优先于实现便利。
> 当前状态：系统级安全设计基线已确认（基线日期：2026-12-26）；IAM、分销商、订单、分润（`dms-commission`）、结算与集成模块的安全红线和回归测试已随代码落地；Issue #9 / [ADR 013](design-docs/013-document-query-time-fields-and-controlled-export.md) 的双通道受控导出（白名单查询、93 天时间窗、限流、防公式注入、PII 脱敏与 `SECURITY_AUDIT` 审计）与 Issue #11 的 `frontend-admin` 双通道 RBAC、会话隔离、受控导出与 PII 明文保护已落地；Issue #24 接入 `cxl-ai-copilot-kit` 后的应用内帮助助手双通道鉴权、外部智能体 OAuth 2.1 委托授权与 `token_version` 秒级熔断、PII 二次脱敏、`cmn_audit_log`（`channel='agent'`）审计与生产 Fail-Fast 校验已落地，详见 [ADR 015](design-docs/015-cxl-ai-copilot-kit-integration.md)。日志已对齐实际实现：生产 profile 启用 Spring Boot 3.5 原生 JSON 结构化日志（`logging.structured.format.console: logstash`），`SECURITY_AUDIT` 由 `SecurityAuditLogger` 输出单行 JSON。实测证据见 [QUALITY_SCORE.md](QUALITY_SCORE.md)。

## 1. 仓库级安全红线

- 严禁在源码、测试、配置、文档或前端环境变量中硬编码密码、Token、私钥、数据库连接串、第三方 `AppSecret` 或 `.env` 真实值；仓库仅保留 `.env.example` 占位模板，真实 `.env` 必须加入 `.gitignore`。
- **生产强校验（Fail-Fast）**：生产环境启动时，JWT/Sa-Token 签名密钥、PII/渠道密钥加密主密钥必须从外部环境变量或 KMS 注入；缺失或检测到开发默认值时直接拒绝启动。Issue #24 起，`ProductionSecurityValidator` 在 `prod` profile 启用外部智能体 OAuth 时还要求注入非占位且至少 32 字节的 OAuth JWT 签名密钥与公开 Issuer，否则启动 Fail-Fast；应用内帮助助手的 `DMS_AI_API_KEY` 允许留空，此时自动降级为离线知识检索。
- **前端零私钥**：`frontend-admin` 与 `frontend-mobile` 仅允许接触公开配置（API 基址、公开 AppId），所有高危签名与外部打款/渠道密钥调用必须经后端中转。
- 认证与授权默认拒绝、最小权限；所有权限、租户边界与状态机校验必须在服务端权威裁决，前端隐藏菜单或按钮不算授权。

## 2. 四通道认证、鉴权与多租户隔离

| 通道前缀 | 目标主体 | 认证与隔离机制 |
| --- | --- | --- |
| `/api/platform/**` | 平台超级管理员 | Sa-Token 独立 `platform` 账号体系；跨租户查询须显式标注白名单 |
| `/api/tenant/**` | 租户运营 / 财务 | Sa-Token 独立 `tenant` 账号体系 + RBAC 权限校验；强制绑定 `TenantContext` |
| `/api/distributor/**` | 分销商（H5 / 小程序） | Sa-Token 独立 `distributor` 账号体系；账号被冻结/清退时立即踢下线失效 Token |
| `/api/open/**` | 外部商城 / ERP 回调 | 自定义过滤器校验 `AppKey` + 请求体 HMAC 签名 + ±300s 时间窗 + Redis Nonce 防重放（Fail-Closed）+ `int_callback_log` 幂等去重（验签失败不落回调日志） |

- **多租户防串读/串写**：MyBatis-Plus `TenantLineInnerInterceptor` 强制注入 `tenant_id`；所有 Outbox 异步事件消费者与定时任务必须显式恢复并清理 `TenantContext`。
- **CORS 白名单**：全局 CORS 通过 `dms.cors.allowed-origin-patterns` 显式配置，默认仅放行本地开发来源 `http://localhost:*` / `http://127.0.0.1:*`；生产 profile 默认空白名单（拒绝全部跨域），仅允许通过环境变量配置可信域名，禁止 `*` 通配与携带凭证（`allowCredentials`）。预检 `OPTIONS` 不进入三通道鉴权与 `/api/open/**` 验签。
- **前端双通道会话与 RBAC（Issue #11 落地）**：`frontend-admin` 平台端与租户端会话分别存储于独立 `localStorage` 键 `dms_platform_token` / `dms_tenant_token`，互不覆盖、互不踢线；请求拦截器显式删除 `X-Tenant-Id` 请求头，租户上下文只允许来自服务端 Token-Session。路由守卫按 `meta.permission` 校验租户权限，未授权直访统一跳转 `/403`；菜单/按钮隐藏仅改善体验，服务端仍是权限裁决权威（无权限接口返回 `403`/`40300`）。角色权限分组勾选复用 `rolePermission` 纯函数，避免跨权限组覆盖；分销商清退等写操作经高危确认弹窗二次确认（原因、确认词与勾选校验），取消不发送请求；PII 明文查看使用 30 秒倒计时并随按钮/抽屉关闭销毁明文 DOM，重开恢复脱敏；8 类单据受控导出在前端预检时间范围（必填 `from`/`to`、≤ 93 天）并与后端限流/权限校验形成双层防护。
- **AI 应用通道边界（Issue #24 落地，详见 [ADR 015](design-docs/015-cxl-ai-copilot-kit-integration.md)）**：
  - 应用内帮助助手 `/api/assistant/**` 仅接受 `TENANT` 与 `PLATFORM` 双通道登录态，显式拒绝分销商与匿名请求；`tenantId` 只从服务端 Token-Session 读取，绝不信任 `X-Tenant-Id`；会话与消息按 `(tenant_id, user_id)` 与 `audience` 本人隔离，异步 SSE 工作线程按主体绑定并清理 `TenantContext`；一期固定 `assistant-tools: []` 的 L0 只读边界，未配置 `DMS_AI_API_KEY` 自动降级为离线知识检索，并按分钟/天限流。
  - 外部智能体 OAuth 2.1 委托授权与 `/mcp`、`/api/agent/tools/**` 仅面向**租户运营账号**；平台超级管理员与分销商不得进入授权确认或授权管理接口，平台端登录态不用于授权。Scope 固定 `dms:l1:read` 并叠加 5 个只读业务域 `resourceScopes.domains`（`distributor`/`order`/`commission`/`settlement`/`system`）裁剪，按用户实时 RBAC 权限过滤；PKCE 授权码流程、受控 DCR（分钟级限流与回调主机白名单，回调仅允许 HTTP/HTTPS）与授权撤销均受服务端校验；授权确认与授权撤销接口启用同源校验（Origin/Referer 必须与请求 Host、端口一致，反向代理需透传含端口的 Host），Agent JWT 校验 `iss` 并容忍 30 秒时钟偏移。
  - 一期外部智能体仅开放 13 个 L1 只读 `AiTool`，不开放写操作（L2/L3）与高危动作（L4），物理级永不注册 `pii:decrypt`；工具执行强制分页 ≤ 50、`PiiSanitizer` 二次脱敏与 Redisson 限流；薄 REST `GET /api/agent/tools`、`POST /api/agent/tools/{name}` 复用同一鉴权与执行管线。
  - **秒级熔断**：Agent Access Token 携带 `tnt_user.token_version`（`tv` claim）；每次调用实时校验 JWT 验签/过期/`act`/Scope/`aud=TENANT` → 租户 `ACTIVE` → 用户 `ACTIVE` 且 `token_version == tv` → 授权 `ACTIVE`、未撤销、未过期 → 注入用户当前 RBAC 权限与授权业务域子集。修改密码、用户停用/删除、强制踢下线或租户停用后，既有未过期 Access Token 在下一次调用立即失效；权限调整因每次调用实时注入当前 RBAC 权限而在下一次调用立即按新权限裁剪。
  - **停用租户 Fail-Closed 口径（F1）**：租户 `SUSPENDED` 时，应用内帮助助手 `/api/assistant/**` 与外部智能体 `/mcp`、`/api/agent/tools/**` 统一返回 HTTP `403` + `application/json` 非空错误体（`code=40302` / `租户已停用`，与 `/api/tenant/**` 一致）；无效、过期、已撤销授权、停用账号或 `token_version` 不匹配的凭据仍返回 `401`，不被提升为 `403`。

## 3. 数据分类、PII 加密与日志脱敏

- **敏感字段落库加密**：分销商手机号（`mobile_encrypted`）、提现收款信息（`payee_info_encrypted`）、外部渠道密钥（`secret_encrypted`）统一采用 **AEAD（AES-GCM）** 认证加密存储。
- **盲索引与默认脱敏**：需精确查重的手机号配套带盐 HMAC 盲索引 `mobile_hash` 建唯一索引；列表与常规详情默认返回脱敏字段（如 `138****1234`），明文查看需独立鉴权并记录审计日志。
- **全链路追踪与日志红线**：入口过滤器读取或生成 `X-Trace-Id` 回传响应头并写入 MDC（请求结束务必清理防线程池串染）；生产 profile 通过 Spring Boot 3.5 原生 `logging.structured.format.console: logstash` 输出 JSON 结构化日志（MDC 中 `traceId` 自动作为 JSON 字段），安全审计日志由 `dms-common` 的 `SecurityAuditLogger` 输出单行 JSON；严禁在日志或异常堆栈中打印密码、Token、`Authorization` 头、完整手机号、银行卡号或渠道密钥。
- **操作审计持久化与查询**：`SecurityAuditLogger` 通过 `SecurityAuditSink` 将审计事件写入 `cmn_audit_log`（位于 `V1__init_schema.sql`，只追加、独立事务写入，失败不影响主业务）；租户端「系统与集成 → 操作日志」页面按 `tenant_id` 隔离只读查询（需 `audit:read` 权限，租户管理员角色包含该权限）。覆盖登录/登出/改密、租户账号与角色、平台租户与管理员、分销商操作与 PII 解密、租户设置与品牌外观（`TENANT_BRANDING_UPDATE`，审计 detail 仅记录租户名称、主题色与是否配置标志图，不记录图片内容）、渠道配置、受控导出、提现审批/驳回/终止、打款重试、账户止付/解冻、人工核销，以及外部智能体工具调用与委托授权撤销；`detail` 严禁包含明文 PII、密码、Token 或密钥。
- **AI 审计与脱敏（Issue #24 落地）**：`DmsAiAuditSink` 将外部智能体工具调用与 `AGENT_GRANT_REVOKED` 写入 `cmn_audit_log`（`channel='agent'`），`detail` 经 `PiiSanitizer` 脱敏并截断，仅记录 `clientId`/`grantId`/`latencyMs`/`result` 等必要元数据；操作日志页面支持按 `agent`（外部智能体）通道筛选。外部智能体工具结果统一经 `PiiSanitizer` 二次脱敏，且永不提供明文隐私查看能力；应用内帮助助手不读取实时业务单据或敏感个人数据。

## 4. 持久层、外部依赖与并发安全

- **100% 参数化查询**：严禁在 Service 层拼接 SQL 字符串，严禁在 MyBatis XML/注解中使用 `${...}` 非参数化文本插值（由源码静态架构守卫门禁强制拦截）。
- **严禁事务内同步外部 HTTP 请求**：`dms-integration` 发起的三方打款、查单或回调通知严禁包裹在数据库 `@Transactional` 内，避免外呼超时拖垮数据库连接池；所有外部调用必须显式设置连接超时（如 3s）与读取超时（如 5–10s）。
- **资金并发双锁**：提现申请、打款确认、余额扣减与冲正统一采用「Redisson 短 TTL 分布式锁（带 owner token 安全释放）+ `stl_account.version` 乐观锁」双重保护，并发冲突明确返回 `409 Conflict`。

## 5. 列表查询与受控导出基线

- **分页与排序白名单**：所有列表接口强制限制单页上限（`pageSize <= 100`）；时间范围统一左闭右开 `[from, to)`；全仓统一 `timeField`、`from`、`to`、`sortBy`、`sortDir`（`ASC`/`DESC`），`timeField` 与 `sortBy` 必须经服务端枚举白名单校验，非法参数返回 `400`，禁止将前端字段名透传给数据库排序。
- **受控导出（8 类核心单据/流水：订单、订单行、逆向订单、正向分润、分润冲正、资金流水、提现申请、打款执行单）**：
  - 平台端不开放跨租户业务单据导出；租户端导出强制要求对应域读权限 AND `export:execute`；分销商端仅 `ACTIVE` 且只能访问本人归因/受益/账户数据（不开放逆向单与打款执行单导出）。
  - 导出强制同时传入 `from`/`to`，时间跨度不超过 **93 天**（缺失或超窗返回 `400`）；写出响应流前执行同条件 `COUNT(*)` 预检，超单次行数上限返回 `422`/`42219 EXPORT_ROW_LIMIT_EXCEEDED` 且不输出残缺 CSV。
  - 双通道上限与频次限流：租户端单次上限 **10,000 行**、每 **10 秒 1 次**（键前缀 `dms:export:rl:tenant:`）；分销商端单次上限 **2,000 行**、每 **60 秒 1 次**（键前缀 `dms:export:rl:distributor:`）；超频返回 `429`/`42900 TOO_MANY_REQUESTS` + `Retry-After` 秒级响应头。
  - 导出为同步流式 UTF-8 BOM CSV（`text/csv; charset=UTF-8`）；严格复用当前操作人的租户隔离与脱敏口径，仅输出脱敏列，严禁导出任何明文 PII（即使操作人持有 `pii:decrypt`）。
  - CSV/表格导出必须执行 **RFC-4180 转义** 与 **防 Excel 公式注入**（对以 `=`、`+`、`-`、`@`、`\t`、`\r` 开头的文本单元格自动加前置单引号 `'`；金额换算为元并保留 2 位小数、比例换算为百分比并保留 2 位小数）。
  - 导出审计使用结构化 JSON 日志（`SECURITY_AUDIT`），记录 `traceId`、`tenantId`、`channel`、`operatorId`、`documentType`、`filterSummary`（不含明文 PII）、`rowCount`、`durationMs` 与 `outcome`（`SUCCESS`/`REJECTED_LIMIT`/`RATE_LIMITED`/`ERROR`）。

## 6. 安全审查与回归门禁清单

凡涉及认证、权限、多租户隔离、防重幂等、导出或回调验签的改动，必须补充自动化回归测试证明：
1. 租户 A 凭据无法读取、修改或触发租户 B 的任何数据。
2. 分销商通道无法调用租户/平台接口；被冻结分销商的 Token 立即失效。
3. `/api/open/**` 篡改签名、过期时间戳与重复 `event_id` 均被拦截或幂等忽略。
4. 源码静态守卫测试确认 0 新增 `${...}` 与 0 跨模块直查表。
5. AI 相关改动确认：应用内帮助助手仅接受 `TENANT` / `PLATFORM` 且保持 `assistant-tools: []`；外部智能体仅租户运营账号可委托授权、仅开放 L1 只读且永不注册 `pii:decrypt`，并验证 `token_version` 熔断、PII 二次脱敏与 `cmn_audit_log`（`channel='agent'`）审计记录。

## 维护规则

- 发现实现违反本文件时，按待修复安全缺陷处理，严禁反向放宽安全基线。
- 安全策略变更时同步更新本文件与 [QUALITY_SCORE.md](QUALITY_SCORE.md)。
