# R3：外部 Agent OAuth 2.1 异常语义状态码、19 位字符串 `grant.id` 无损撤销与 PKCE 轮换复验

## 任务元数据

- **任务编号**：R3（阶段 1 并行，优先级 P0）
- **关联 Issue / PR**：Issue #24 / Draft PR #25
- **对应闭环缺陷 / 回归范围**：**High D1**（OAuth/授权管理 `AiException` 语义状态码）+ **High D-A7-02**（后端 `GrantView.id` 19 位雪花 ID JSON 字符串序列化与精确撤销）+ OAuth 2.1 主链路大范围回归
- **预估完成时长**：5 分钟
- **难度评分**：3 / 4
- **委派智能体**：`codex`
- **工作树**：主工作树（只读，不开新工作树）
- **目标实例**：主后端 `http://127.0.0.1:18803`（Redis DB 0）+ 只读核验隔离 MySQL `127.0.0.1:18801`
- **专属凭据**：读取 `/private/tmp/dms-airetest/creds.env` 中的 `R3` 专属租户运营账号（`retest_r3`）、平台超管账号与演示分销商账号
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-retest-acceptance.md](../2026-12-30-cxl-ai-copilot-kit-retest-acceptance.md)

## 环境与防冲突禁令

- **只验不改源码、不提交 Git commit**；仅允许回写本 Spec 文件底部「已完成记录」。
- **绝对不动环境**：严禁 `docker`、`kill`/`pkill`、启停服务、修改演示账号密码或清库；DCR 客户端使用唯一前缀 `retest-r3-*`，测试结束后经撤销 API 清理本任务产生的授权记录。

## 大范围黑盒复验清单

1. **High D1 闭环：OAuth 2.1 与授权管理异常语义状态码（0 处 500）**：
   - 匿名 / 平台超管 Token / 分销商 Token 分别调用 `GET /oauth/authorize/consent-context`、`POST /oauth/authorize/decision`、`GET /api/agent/grants` → 必须返回语义 `401` 或 `403`（非空 JSON），绝非 `500`；
   - 非法 `code_challenge_method=plain`、未登记 `redirect_uri`、非法 `scope`、DCR 非法/非白名单回调地址 → 返回语义 `400`（非空 JSON），绝非 `500`；
   - 使用不存在的 `grantId`（如 `999999999999999999`）调用 `DELETE /api/agent/grants/{id}` → 返回 `404`（非空 JSON），绝非 `500`。
2. **High D-A7-02 闭环：19 位雪花 `grant.id` JSON 字符串序列化与无损撤销**：
   - 完成受控 DCR（`retest-r3-*`）→ 租户运营 `retest_r3` 授权（`dms:l1:read` + 指定业务域）→ PKCE S256 `/oauth/token` 换取 `access_token` 与 `refresh_token`；
   - 请求 `GET /api/agent/grants`，直接检查**原始 HTTP 响应文本**（非 JS 转换后），断言 `id` 为 JSON 字符串（如 `"id":"2138..."` 而非裸数字），长度 18–19 位且与隔离库 `agt_oauth_grant.id` 逐位完全一致；
   - 直接拿原生 `JSON.parse` 解析后的 `grant.id` 调用 `DELETE /api/agent/grants/{id}` → 返回 `200` 且状态变为 `REVOKED`，原 `access_token` 调 `POST /mcp` 立即 `401`。
3. **OAuth 2.1 发现、PKCE S256 与 Refresh Token 轮换回归**：
   - 验证 `/.well-known/oauth-authorization-server` 与 `/.well-known/oauth-protected-resource` 返回完整元数据（`S256`、`dms:l1:read`）；
   - 验证 `refresh_token` 换新成功、旧 `refresh_token` 重放被拒；授权码重放被拒；跨租户撤销他人 `grantId` 被拒（`403`/`404`，非 `500`）。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新用例，将已完成断言、原始响应片段、DB 证据与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Completed
- 断言统计（PASS / FAIL）：58 PASS / 0 FAIL（脱敏证据：`/private/tmp/dms-airetest/R3/evidence.json`）
- 已完成检查与证据：
  - **前置身份**：`source /private/tmp/dms-airetest/creds.env` 后，`retest_r3` 租户登录、平台超管登录、`DEMO_TENANT` 演示分销商 T1 登录均 HTTP `200`、`code=0`；跨租户拒绝用例另用 `DEMO_TENANT_B` 的 `retest_r4_t2` 仅发起一次只读拒绝请求。
  - **High D1 语义状态码（0 处 500）**：
    - 匿名调用 `GET /api/agent/oauth/consent-context`、`POST /oauth/authorize/decision`、`GET /api/agent/grants` 均 HTTP `401`、`{"code":40100,"message":"Unauthenticated principal"}`；
    - 平台超管 Token 调用上述三端点均 HTTP `403`、`code=40300`（授权与授权管理拒绝信息符合 TENANT 通道约束）；
    - 分销商 Token 调用上述三端点均 HTTP `401`、`code=40100`；
    - `code_challenge_method=plain` → `400 code=40000`（`code_challenge_method must be S256`）；未登记 `redirect_uri` → `400 code=40000`（`redirect_uri is not allowed for this client`）；非法 `scope=dms:l1:write` → `400 code=40000`（`Requested scope is not allowed`）；
    - DCR 非白名单外域、非法 `ftp` scheme、空 `redirect_uris` 均 HTTP `400`、`{"error":"invalid_redirect_uri",...}`，恶意客户端按 `client_name` 查库计数 `0`；
    - 不存在 `grantId=999999999999999999`：实际撤销端点 `POST /api/agent/grants/999999999999999999/revoke` 返回 `404 code=40400`；规格字面 `DELETE /api/agent/grants/999999999999999999` 亦返回 `404` 非空 JSON，均非 `500`。
  - **High D-A7-02 19 位字符串 `grant.id` 与无损撤销**：
    - 受控 DCR `retest-r3-1798620735811` 返回 `201`、`client_id=dcr_2138196457875595266`；只读核验 `agt_oauth_client` 为 `dcr_registered=1`、`status=ACTIVE`、`tenant_id=NULL`、回调即为登记值；
    - R3 授权 `dms:l1:read` + `resourceScopes.domains=["distributor","order"]`，PKCE S256 换取 Bearer Token（`expires_in=3600`、`scope=dms:l1:read`、`Cache-Control: no-store`）；`agt_oauth_grant` 的 `refresh_token_hash` 为 64 位非明文哈希；
    - `GET /api/agent/grants` 原始文本包含 `"id":"2138196458353745921"`，未出现裸数字 `"id":2138196458353745921`；原生 `JSON.parse` 后 `typeof grant.id === "string"`、19 位，与真库 `agt_oauth_grant.id=2138196458353745921` 逐位一致；
    - 用解析后的字符串 ID 调 `POST /api/agent/grants/{id}/revoke` 返回 `200`、`data.status=REVOKED`；真库同 ID 行 `status=REVOKED`、`revoked_at=2026-12-30 16:52:16.314`；旧 `access_token` 调 `POST /mcp` 由撤销前 `200` 立即变为 `401 invalid_token`。
  - **OAuth 2.1 发现、PKCE 与轮换回归**：
    - `GET /.well-known/oauth-protected-resource` `200`：`resource=http://127.0.0.1:18804/mcp`、`authorization_servers` 非空、`scopes_supported=["dms:l1:read"]`；
    - `GET /.well-known/oauth-authorization-server` `200`：4 个端点齐全、`code_challenge_methods_supported=["S256"]`、`scopes_supported=["dms:l1:read"]`、`grant_types_supported=["authorization_code","refresh_token"]`；
    - `GET /oauth/authorize` → `302` 至 `/oauth/consent?...&code_challenge_method=S256`；`consent-context` 返回租户名「领克汽车示范4S店」、5 个业务域；错误 `code_verifier` → `400 invalid_grant`；正确 verifier 成功换码后同授权码重放 → `400 invalid_grant`；
    - 另取新 grant 执行 `refresh_token` 轮换 → `200` 且 `access_token`/`refresh_token` 均变化；旧 `refresh_token` 重放 → `400 invalid_grant`（invalid or already rotated）；轮换后新 access token `/mcp ping` `200`；
    - 用 `DEMO_TENANT_B` 运营 Token 尝试撤销租户 1 的 `grantId` → `404 code=40400`，随后真库该 grant 仍为 `ACTIVE`；租户 1 自己撤销成功后才变 `REVOKED`。
  - **清理与残留**：本任务两轮 `retest-r3-*` 测试共 2 个 DCR 客户端（`dcr_2138195784983404546`、`dcr_2138196457875595266`），每个客户端 2 条 grant 全部 `REVOKED`（`active_grants=0`、`revoked_grants=2`）；未创建任何 `ai_assistant_session`（`tenant_id=1,user_id=920102` 计数 `0`）。DCR 客户端无公开删除 API，客户端行留待 R9 环境销毁。
- 发现缺陷与观察项（含定级）：
  - **产品缺陷：无（0 Blocker / 0 High / 0 Medium / 0 Low）**；首轮 D1、D-A7-02 修复已在真实隔离环境闭环。
  - **Observation（验收 Spec 路径笔误，非产品缺陷）**：Spec 写的 `GET /oauth/authorize/consent-context` 返回通用 `404`；实际控制器路径为 `GET /api/agent/oauth/consent-context`（前端、ADR 015 与实现一致），已按实际路径验证 `PASS`。Spec 写的 `DELETE /api/agent/grants/{id}` 未实现（对不存在 ID 返回通用 `404`）；实际撤销接口为 `POST /api/agent/grants/{id}/revoke`，已按实际接口完成撤销与 `PASS` 验证。
  - **Observation（已知能力缺口，非本轮新增）**：受控 DCR 客户端无删除 API，两个 `retest-r3-*` 客户端行无法通过文档化 API 清理，仅其名下的 grant 可撤销且已全部撤销。
- 剩余未完成项：无 R3 清单内未执行项；仅保留上述 2 个无删除 API 的 DCR 客户端行，由协调者在 R9 销毁隔离环境时统一清除。
