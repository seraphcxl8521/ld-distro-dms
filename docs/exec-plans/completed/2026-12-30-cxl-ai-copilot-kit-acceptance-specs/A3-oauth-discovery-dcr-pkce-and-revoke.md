# A3：外部 Agent OAuth 2.1 发现、受控 DCR、PKCE 与轮换撤销

## 任务元数据

- **任务编号**：A3（阶段 1 并行，优先级 P0）
- **关联 Issue / PR**：Issue #24 / Draft PR #25
- **预估完成时长**：5 分钟
- **难度评分**：3 / 4
- **委派智能体**：`codex`
- **工作树**：主工作树（只读，不开新工作树）
- **目标实例**：主后端 `http://127.0.0.1:18803`（Redis DB 0）+ 只读核验隔离 MySQL `127.0.0.1:18801`
- **专属凭据**：读取 `/private/tmp/dms-aiacc/creds.env` 中的 `A3` 专属租户运营账号（`acc_ai_a3`）、平台超管账号与演示分销商账号
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-acceptance.md](../2026-12-30-cxl-ai-copilot-kit-acceptance.md)

## 环境与防冲突禁令

- **只验不改源码、不提交 Git commit**；仅允许回写本 Spec 文件底部「已完成记录」。
- **绝对不动环境**：严禁启停进程或碰 Docker；DCR 注册客户端名称统一带 `acc-a3-` 前缀，结束前撤销本任务创建的授权。

## 大范围黑盒验收清单

1. **标准 OAuth 发现元数据（RFC 9728 / RFC 8414）**：
   - `GET /.well-known/oauth-protected-resource` 返回 `resource`（含 `/mcp`）、`authorization_servers`、`scopes_supported` 含 `dms:l1:read`；
   - `GET /.well-known/oauth-authorization-server` 返回 `authorization_endpoint`、`token_endpoint`、`registration_endpoint`、`revocation_endpoint`、`code_challenge_methods_supported: ["S256"]`。
2. **受控动态客户端注册（DCR）**：
   - `POST /oauth/register` 传 `redirect_uris: ["http://127.0.0.1:19999/callback"]` 成功返回 `201` 与 `client_id`，核验真实 MySQL `agt_oauth_client` 已落库（`dcr_registered=1`）；
   - 传非法外域 `https://evil.example.com/cb` 被拒绝（`400`），且不落库。
3. **OAuth 通道隔离**：
   - 平台超管 Token 与分销商 Token 访问 `GET /api/agent/oauth/consent-context`、`POST /oauth/authorize/decision`、`GET /api/agent/grants` 均被拒绝（`401`/`403`）。
4. **PKCE S256 授权码、部分域裁剪、Refresh 轮换与撤销**：
   - `GET /oauth/authorize`（带 `code_challenge` + `S256`）返回 `302` 重定向至 `/oauth/consent?...`；
   - `acc_ai_a3` 调 `GET /api/agent/oauth/consent-context` 核验返回真实租户名、`dms:l1:read` 与 5 个可选业务域；
   - 调 `POST /oauth/authorize/decision` 仅勾选 `domains: ["distributor", "order"]` 并批准，获得一次性 `code`；
   - 调 `POST /oauth/token`（错误 `code_verifier`）必须被拒；传入正确 `code_verifier` 成功换取 `access_token` + `refresh_token`，且重复消费同一 `code` 被拒；核验 `agt_oauth_grant` 落库（存 `refresh_token_hash` 非明文）；
   - 使用 `refresh_token` 换新令牌成功，且**旧 `refresh_token` 再次使用被拒**（单次轮换）；
   - 调用 `POST /oauth/revoke` 撤销令牌，核验 `agt_oauth_grant.status='REVOKED'` 且 `revoked_at` 非空。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新用例，将已完成断言、证据、发现缺陷与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Handover（全部可执行断言已完成并留痕；仅 1 组「分销商 Token 通道隔离」子项因 A0 环境盲索引盐不一致无法取得 Token 而未测，环境修复后补测）
- 断言统计（PASS / FAIL）：PASS 16 / FAIL 3（另 1 子项未测：环境阻塞；按 20 个细分断言计）
- 已完成检查与证据：
  - **标准 OAuth 发现元数据（2/2 PASS）**：
    - `GET http://127.0.0.1:18803/.well-known/oauth-protected-resource` → `200`，`{"resource":"http://127.0.0.1:18804/mcp","authorization_servers":["http://127.0.0.1:18804"],"scopes_supported":["dms:l1:read"],"bearer_methods_supported":["header"]}`（`resource` 含 `/mcp`、`authorization_servers` 非空、`scopes_supported` 含 `dms:l1:read`）。
    - `GET http://127.0.0.1:18803/.well-known/oauth-authorization-server` → `200`，含 `authorization_endpoint`、`token_endpoint`、`registration_endpoint`、`revocation_endpoint`，且 `code_challenge_methods_supported:["S256"]`、`response_types_supported:["code"]`、`grant_types_supported:["authorization_code","refresh_token"]`、`token_endpoint_auth_methods_supported:["none"]`、`scopes_supported:["dms:l1:read"]`。
  - **受控动态客户端注册 DCR（4/4 PASS）**：
    - `POST http://127.0.0.1:18803/oauth/register`（`client_name=acc-a3-1798616323`、`redirect_uris=["http://127.0.0.1:19999/callback"]`、`token_endpoint_auth_method="none"`）→ `201`，`client_id=dcr_2138177951301996546` 以 `dcr_` 开头；`/private/tmp/dms-aiacc/bin/db-query.sh "SELECT client_id,tenant_id,client_name,dcr_registered,status,redirect_uris_json,allowed_scopes_json FROM agt_oauth_client WHERE client_id='dcr_2138177951301996546'"` 得 `tenant_id=NULL, dcr_registered=1, status=ACTIVE, redirect_uris_json=["http://127.0.0.1:19999/callback"], allowed_scopes_json=["dms:l1:read"]`。
    - `POST http://127.0.0.1:18803/oauth/register`（`redirect_uris=["https://evil.example.com/cb"]`）→ `400` `{"error":"invalid_redirect_uri","error_description":"redirect_uri host is not allowed"}`；`agt_oauth_client` 行数前后均为 2，按 `client_name LIKE 'acc-a3-evil-%'` 查询 0 行，未落库。
  - **OAuth 通道隔离（平台 0/3 PASS，3 FAIL；分销商未测）**：
    - 平台超管 Token（`POST /api/platform/v1/auth/login` → `200` ***`）访问 `GET /api/agent/oauth/consent-context`、`POST /oauth/authorize/decision`、`GET /api/agent/grants` 均返回 `500` `{"code":50000,"message":"服务内部错误"}`，未返回要求的 `401`/`403`（3 项 FAIL）。
    - 分销商 Token 无法取得：`POST /api/distributor/v1/auth/login`（`DEMO_TENANT` + `DISTRIBUTOR_T1_MOBILE` + `DISTRIBUTOR_T1_PASSWORD`）→ `401` `{"code":40101,"message":"用户名或密码错误"}`，`DEMO_TENANT_B` 的 T2 账号同样 `401`；安全审计 `detail="invalid credentials"`、`targetId=""` 说明按 `mobile_hash` 未查到分销商。`dst_distributor` 4001 的 `mobile_hash` 由 demo 种子占位 Hmac 盐生成，与主后端当前 `MOBILE_HMAC_SALT` 计算值不一致（隔离环境 A0 未按后端盐重加密，非产品缺陷），因此分销商 Token 通道隔离子项未测。
  - **PKCE S256、部分域裁剪、Refresh 轮换与撤销（10/10 PASS）**：
    - `GET /oauth/authorize?response_type=code&client_id=<dcr_...>&redirect_uri=http://127.0.0.1:19999/callback&scope=dms:l1:read&state=a3-state-1&code_challenge=<S256>&code_challenge_method=S256`（无 Authorization）→ `302`，`Location: /oauth/consent?response_type=code&client_id=...&state=a3-state-1&code_challenge_method=S256`。
    - `GET /api/agent/oauth/consent-context?clientId=<dcr_...>&redirectUri=...&scope=dms:l1:read&state=a3-state-1`（Bearer `acc_ai_a3`，租户 1）→ `200`：`workspaceName="领克汽车示范4S店"`、`clientName="acc-a3-1798616323"`、`scopes=["dms:l1:read"]`、`resourceScopeOptions.domains` 恰为 `distributor,order,commission,settlement,system` 5 项。
    - `POST /oauth/authorize/decision`（Bearer `acc_ai_a3`，`approved=true`，`resourceScopes:{"domains":["distributor","order"]}`）→ `200` `data.approved=true`、`data.code` 43 字符、`redirectUrl` 含一次性 `code` 与 `state`。
    - `POST /oauth/token`（`application/x-www-form-urlencoded`，错误 `code_verifier`）→ `400` `{"error":"invalid_grant","error_description":"PKCE code_verifier does not match code_challenge"}`；同一 code 再用正确 verifier 兑换 → `400` `{"error":"invalid_grant","error_description":"Authorization code is invalid or expired"}`（失败即消耗一次性 code）。
    - 另取新决策 code + 正确 `code_verifier` 兑换 → `200`，`Cache-Control: no-store`、`token_type=Bearer`、`expires_in=3600`、`scope=dms:l1:read`，同时返回 `access_token` 与 `refresh_token`；同一 code 重放 → `400 invalid_grant`（一次性消费成立）。
    - MySQL `agt_oauth_grant`：`id=2138179082879078401, tenant_id=1, user_id=900102, client_id=dcr_2138177951301996546`，`scopes_json=["dms:l1:read"]`，`resource_scopes_json={"domains":["distributor","order"]}`，`refresh_token_hash` 为 64 位哈希且 `refresh_token_hash=<明文 refresh_token>` 比较为 `0`（非明文），`status=ACTIVE`。
    - `POST /oauth/token`（`grant_type=refresh_token`）→ `200` 返回新 `access_token`/`refresh_token`（新旧 refresh 不同）；随后用旧 `refresh_token` 重放 → `400` `{"error":"invalid_grant","error_description":"Refresh token is invalid or already rotated"}`（单次轮换成立）。
    - `POST /oauth/revoke`（form：`token=<新 refresh_token>&token_type_hint=refresh_token`）→ `200`；同一 grant 行 DB 为 `status=REVOKED`、`revoked_at=2026-12-30 15:43:42.728`；附加验证撤销后的新 access token 调 `POST /mcp`（ping）→ `401` `{"error":"invalid_token"}`。
  - **清理与残留**：本任务创建的 grant（`id=2138179082879078401`）已通过 `POST /oauth/revoke` 撤销；未创建 assistant session。DCR 客户端 `dcr_2138177951301996546`（`acc-a3-1798616323`）在 `agt_oauth_client` 仍为 `ACTIVE`（`dcr_registered=1`），kit 无文档化删除客户端 API（仅 `/oauth/register` 与 `/api/agent/grants` 查询/撤销），本任务未执行任何 DB/Redis 写操作。
- 发现缺陷与观察项（含定级）：
  - **High｜D1（产品缺陷）**：宿主 `GlobalExceptionHandler` 未映射 kit `AiException`，`dms-agent` 控制器抛出的 `AiException` 一律落入 `@ExceptionHandler(Exception.class)` 返回 HTTP `500` `{"code":50000,"message":"服务内部错误"}`，而非 `400/401/403`。实测：平台超管 Token 与未认证访问 `GET /api/agent/oauth/consent-context`、`POST /oauth/authorize/decision`、`GET /api/agent/grants` 均 500（要求 `401/403`）；`GET /oauth/authorize&code_challenge_method=plain` 返回 500（应为 `400`）。根因证据：`rg -n "AiException" dms-app/src/main/java/com/ld/dms/app/web/GlobalExceptionHandler.java` 0 命中且含 `@ExceptionHandler(Exception.class)`；kit `AgentGatewayExceptionHandler` 处理 `AiException` 并由 `AgentMcpAutoConfiguration`（`@ConditionalOnProperty cxl.ai.mcp.enabled`，环境 `DMS_AGENT_ENABLED=true`）注册，但与宿主 advice 同序时被宿主 `Exception.class` 兜底抢先；`/private/tmp/dms-aiacc/logs/main.log` 中 `traceId=22345a0dae4d4bf2b1ec20c3a0a1ee3e` 由 `com.ld.dms.app.web.GlobalExceptionHandler` 记录 `Unhandled exception`，堆栈为 `com.cxl.ai.copilot.core.error.AiException: Only tenant operator accounts can authorize agent access at DmsOAuthAuthorizationController.requireTenantPrincipal:58`；现有单测 `AgentMcpOAuthSecurityTest` 仅 `setControllerAdvice(new AgentGatewayExceptionHandler())`，未覆盖双 advice 共存。影响：P0 断言 3 平台 3 端点全部失败，且授权页/OAuth 参数校验/授权管理错误语义退化为 500。
  - **Observation（环境，非产品缺陷）E1**：隔离环境 A0 的 `dst_distributor.mobile_hash` 与主后端 `MOBILE_HMAC_SALT` 不匹配，演示分销商 T1/T2 登录均 `40101`，阻塞分销商 Token 通道隔离子项；需 A0 重跑 `scripts/reencrypt-demo-pii.py`（或按后端盐重算 `mobile_hash`）后补测。
  - **Observation（Low/Info）O1**：DCR 客户端无删除/解绑 API，验收结束后 `agt_oauth_client` 会残留 `acc-a3-*` 客户端行（已撤销授权），如需零残留需 A10 统一清理或后续补充客户端管理能力。
- 剩余未完成项：
  - 分销商 Token 对 `GET /api/agent/oauth/consent-context`、`POST /oauth/authorize/decision`、`GET /api/agent/grants` 的拒绝断言（1 子项）因 A0 环境盲索引盐不一致无法取得 Token 而未测；修复环境后应补测，并在 D1 修复后复测确认返回 `403`。

## 协调员补测记录（E1 环境修复后，2026-12-30 16:10）

- 环境修复：A0 后端 env `MOBILE_HMAC_SALT` 改为 demo 种子占位盐并重启，分销商 T1 登录成功（`200 code=0`，Token 长度 36）。
- 补测分销商 Token 访问 `GET /api/agent/oauth/consent-context?...`、`POST /oauth/authorize/decision`、`GET /api/agent/grants`：三端点均实测 HTTP `500` `code=50000`，`main.log` traceId `acbe0b5ba07541b48c7953cfe9042189`、`fd81c34282b64bbe9464b557a7c572f6`、`2834595bc5634b6d96ce22b320f3c76e` 均对应 `AiException: Unauthenticated principal`。结论：分销商 Token 在 OAuth/授权管理通道确实被拒绝（无越权授权或数据返回），仅状态码因 **D1（High）** 表现为 500 而非期望 `401/403`；E1 环境阻塞解除，待 D1 修复后复测状态码。
