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

- 状态：Pending
- 断言统计（PASS / FAIL）：
- 已完成检查与证据：
- 发现缺陷与观察项（含定级）：
- 剩余未完成项：
