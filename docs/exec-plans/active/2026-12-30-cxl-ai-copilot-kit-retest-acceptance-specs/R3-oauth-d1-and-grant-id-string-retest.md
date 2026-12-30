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

- 状态：Pending
- 断言统计（PASS / FAIL）：待执行
- 已完成检查与证据：待执行
- 发现缺陷与观察项（含定级）：待执行
- 剩余未完成项：待执行
