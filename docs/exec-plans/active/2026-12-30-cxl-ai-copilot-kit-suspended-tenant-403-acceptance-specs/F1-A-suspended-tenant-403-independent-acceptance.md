# F1-A：停用租户 AI 接口 `403/40302` 修复独立集成验收

## 任务元数据

- **任务编号**：F1-A（阶段 1，优先级 P0）
- **关联 Issue / PR**：Issue #24 / Draft PR #25
- **验收对象**：F1 修复（提交 `26c923a` 代码+测试、`39ac6ae` 文档）——租户 `SUSPENDED` 时 `/api/assistant/suggestions`、`/api/assistant/chat/stream`、`/mcp`、`/api/agent/tools/**` 返回 HTTP `403` 非空 JSON（`code=40302`「租户已停用」）而非 `401`，其余无效/过期/撤销凭据仍 `401`
- **预估完成时长**：6 分钟
- **难度评分**：3 / 4
- **委派智能体**：`codex`
- **工作树**：主工作树（只读，不开新工作树）
- **目标实例**：主后端 `http://127.0.0.1:18803`（Redis DB 0，真实 MySQL 8.0 `127.0.0.1:18801`、Redis 7 `127.0.0.1:18802`）
- **专属凭据**：读取 `/private/tmp/dms-aif1/creds.env`（平台超管、`ACC_AI_F1_T` 临时租户 930 下 `f1_admin`/`f1_member`/`f1_low`、`DEMO_TENANT` 下 `f1_user_t1` 与演示分销商 T1）
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-suspended-tenant-403-acceptance.md](../2026-12-30-cxl-ai-copilot-kit-suspended-tenant-403-acceptance.md)

## 环境与防冲突禁令

- **只验不改源码、不提交 Git commit**；仅允许回写本 Spec 文件底部「已完成记录」。
- **绝对不动环境**：严禁 `docker`、`kill`/`pkill`/启停服务、`FLUSHDB`/清库；仅允许通过既有业务 API 操作临时租户 `ACC_AI_F1_T`（930）及其 `f1_*` 账号、临时角色 `9300202`、演示分销商账号；严禁修改 `DEMO_TENANT`/`DEMO_TENANT_B` 业务基线与其他演示账号。
- 严禁修改 `cxl-ai-copilot-kit`；仅只读核对工作区无因 F1 产生的脏改动。
- 全程禁止把真实密码、Token、JWT 明文写入仓库文件或报告；Token 仅内存或 600 临时文件传递，报告中用 `eyJ...` 掩码。

## 大范围验收清单

1. **静态与边界审计**：
   - `git diff 842ccc7..39ac6ae --stat` 全部修改限定在 `dms-assistant`、`dms-agent`、`dms-app` 与 `docs/AGENTS/PLANS`；`cxl-ai-copilot-kit` 工作区零脏改动；
   - `DmsPrincipalResolver` 租户停用时抛 `BusinessException(ErrorCode.TENANT_SUSPENDED)`；`GlobalExceptionHandler.handleBusinessException` 清除 `HandlerMapping.PRODUCIBLE_MEDIA_TYPES_ATTRIBUTE` 并返回 `application/json`；
   - `DmsAgentTokenAuthenticator.rejectSuspendedTenant()` 仅在 `tokenCodec.parseAndVerify` 验签且 `act/scope/audience` 合法后才查询租户状态，非法 Token 不抛异常；`DmsAgentWebMvcConfig` 拦截模式为 `/mcp`、`/mcp/**`、`/api/agent/tools/**`；
   - 源码/文档无敏感明文、密钥硬编码或真实 Token；`docs/QUALITY_SCORE.md`/`docs/SECURITY.md`/`docs/exec-plans/tech-debt-tracker.md` F1 记录与实际实现一致（TD-007 Resolved）。
2. **停用租户 `403/40302`（重点闭环）**：
   - 以 `f1_admin` 登录 `ACC_AI_F1_T`，记录基线：`GET /api/assistant/suggestions?currentPath=/tenant/orders` `200`；通过受控 DCR（`f1a-*`）→ consent-context → authorize/decision（domains 全 5 域）→ `/oauth/token` PKCE S256 取得 Agent Token，`/mcp` `tools/list` `200`、`GET /api/agent/tools` `200`；
   - 平台超管 `PATCH /api/platform/v1/tenants/930/status {"status":"SUSPENDED"}` → `200`；DB `tnt_tenant 930=SUSPENDED`；
   - 停用后逐一断言（必须是 HTTP `403`、`Content-Type: application/json`、非空 JSON 且 `code=40302`，不得为 `401`/`500`/空体/`406`，`main.log` 对应 traceId 无 `Unhandled exception`/ERROR 堆栈）：
     - 租户管理员会话 `GET /api/assistant/suggestions?currentPath=/tenant/orders` → **403** `code=40302`；
     - 同会话 `POST /api/assistant/chat/stream`（`Accept: text/event-stream`）→ **403**，`application/json` 非空 JSON `code=40302`；
     - Agent Token `POST /mcp`（`initialize` 或 `tools/list` JSON-RPC）→ **403** 非空 JSON `code=40302`；
     - Agent Token `GET /api/agent/tools` → **403** 非空 JSON `code=40302`；
     - Agent Token `POST /api/agent/tools/dms_search_orders`（body `{}`）→ **403** 非空 JSON `code=40302`。
3. **无效/撤销/停用账号等仍 `401`（防过度拦截）**：
   - 停用租户下：无 Authorization、畸形 Bearer、随机字符串、无效签名/过期 JWT（可构造或省略）调用 `/mcp` 与 `/api/agent/tools` → **401** `invalid_token`（绝非 403）；匿名/非法 token 调 `/api/assistant/suggestions` → `401`（非 403/500）；
   - 仅验签合法但租户停用的 Token 才 403；停用租户外的撤销授权 Token（恢复后场景见 5）仍 `401`；
   - 账号停用：`f1_member` 登录取得会话并在停用前签发 Agent Token，管理员 `PATCH /api/tenant/v1/users/930302/status {"status":"DISABLED"}`（该租户需先恢复 `ACTIVE`）后：其 Agent Token `/mcp` → `401 invalid_token`，会话 `suggestions` → `401`（非 403、非 500）；随后恢复 `ACTIVE` 并重新登录；
   - 跨通道：演示分销商 Token 调 `/api/assistant/suggestions` → `401/403` 非 500；平台超管 Token 调 `/mcp` 与 `/api/agent/tools` → `401 invalid_token`；`DEMO_TENANT` 的 `f1_user_t1` 正常签发 Agent Token 调 `/mcp` `tools/list` → `200`（未被误拦）。
4. **RBAC 越权仍 `403`（不被改写为其他语义）**：
   - 在租户 `ACC_AI_F1_T` 恢复 `ACTIVE` 后，为 `f1_low`（角色 9300202，仅 `distributor:read`）签发 `domains=["distributor"]` Agent Token：`POST /api/agent/tools/dms_search_orders` → `403` `code=40300` 非 500；`POST /api/agent/tools/dms_search_distributors` → `200`；
   - 恢复租户 `ACTIVE` 后 `f1_admin` 重新登录与重新签发 Agent Token：`suggestions` `200`、`/mcp` `tools/list` `200`、`GET /api/agent/tools` `200`；停用前旧 Agent Token 仍 `401`；停用前旧会话 Token 行为按 `token_version` 自增预期 `401`（如实记录）。
5. **清理与零残留**：
   - 全部 `f1a-*`/测试 grant 经 API 撤销（`POST /api/agent/grants/{id}/revoke`）；`f1_*` 自建会话经 `DELETE /api/assistant/sessions/{id}` 清理；`ACC_AI_F1_T` 恢复 `ACTIVE`、`f1_member` 恢复 `ACTIVE`、角色 `9300202` 权限维持 `["distributor:read"]`；DCR 客户端无删除 API 属已知观察项（如实记录，待协调员销毁环境）。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新用例，先将 `ACC_AI_F1_T`、`f1_member` 恢复 `ACTIVE`，将已完成断言、证据与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Pending
- 断言统计（PASS / FAIL）：待执行
- 已完成检查与证据：待执行
- 发现缺陷与观察项（含定级）：待执行
- 剩余未完成项：待执行
