# R5：五类秒级熔断（租户停用 suggestions 403、撤销、改密、停用、RBAC 实时回收）复验

## 任务元数据

- **任务编号**：R5（阶段 1 并行，优先级 P0）
- **关联 Issue / PR**：Issue #24 / Draft PR #25
- **对应闭环缺陷 / 回归范围**：**High D1**（租户停用后 `/api/assistant/suggestions` 返回 `403` 而非 `500`）+ 5 类秒级熔断与权限实时回收完整复验
- **预估完成时长**：5 分钟
- **难度评分**：3 / 4
- **委派智能体**：`codex`
- **工作树**：主工作树（只读，不开新工作树）
- **目标实例**：主后端 `http://127.0.0.1:18803`（Redis DB 0）
- **专属凭据**：读取 `/private/tmp/dms-airetest/creds.env` 中的 `R5` **独占临时租户** `ACC_AI_RETEST_T5`（含专属租户管理员、普通测试运营账号与 SQL 实查的专属临时角色 ID）及平台超管账号
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-retest-acceptance.md](../2026-12-30-cxl-ai-copilot-kit-retest-acceptance.md)

## 环境与防冲突禁令

- **只验不改源码、不提交 Git commit**；仅允许回写本 Spec 文件底部「已完成记录」。
- **绝对不动环境**：严禁 `docker`、`kill`/`pkill`、启停服务或操作 `DEMO_TENANT` / `DEMO_TENANT_B`；**所有停用租户、停用账号、改密、修改角色权限动作严格限定在专属临时租户 `ACC_AI_RETEST_T5` 与其下属专属账号内**，互不影响并行任务 `R2`–`R8`。

## 大范围黑盒复验清单

1. **熔断 1：单应用撤销立即失效**：
   - 为 `ACC_AI_RETEST_T5` 下专属账号签发 Agent Token，确认调 `/mcp` 或 `/api/agent/tools` 返回 `200`；
   - 使用字符串 `grant.id` 撤销该授权 → 同一 Agent Token 再次调用立即返回 `401`（非 `500`）。
2. **熔断 2：改密递增 `token_version` 秒级熔断**：
   - 重新签发 Agent Token 后通过业务改密 API 修改该专属账号密码 → 原未过期 Agent Token 再次调用立即返回 `401`（无需等待 JWT 过期）。
3. **熔断 3：账号停用秒级熔断**：
   - 租户管理员停用该专属测试运营账号 → 其已签发 Agent Token 立即返回 `401`/`403`（非 `500`），恢复启用后可重新签发使用。
4. **熔断 4（含 High D1 闭环）：租户停用秒级熔断与 `403` 语义状态码**：
   - 平台超管停用临时租户 `ACC_AI_RETEST_T5`；
   - 立即验证：该租户 Agent Token 调 `/mcp` & `/api/agent/tools` 返回 `403`（非 `500`）；
   - **重点闭环 D1**：使用该租户管理员会话 Token 调 `GET /api/assistant/suggestions` 与 `POST /api/assistant/chat/stream` → **必须返回 HTTP `403`（非空 JSON，绝非首轮的 `500`）**；
   - 恢复启用 `ACC_AI_RETEST_T5` 后验证恢复可用。
5. **熔断 5：临时角色 RBAC 权限实时回收**：
   - 使用 `R0` 实查写入 `creds.env` 的临时角色 ID，先赋予某读权限（如订单读）签发 Agent Token 确认对应工具 `200`；
   - 移出该权限后不重新登录、不重新授权，立即用原 Agent Token 再次调用该工具 → 立即被拒返回 `403`（非 `500`），且工具列表自动裁剪该工具。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新用例，先将 `ACC_AI_RETEST_T5` 恢复启用态并将已完成断言、证据与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Completed
- 断言统计（PASS / FAIL）：37 PASS / 4 FAIL（共 41 项）。执行脚本 `python3 /private/tmp/dms-airetest/R5/r5_retest.py`，完整日志 `/private/tmp/dms-airetest/R5/run4.log`，结构化证据 `/private/tmp/dms-airetest/R5/evidence.json`。4 项 FAIL 全部是「租户停用后实测状态码 401、R5 字面要求 403」，其余 37 项 PASS（其中 F4-3a/F4-4a 单独断言「非 500 的语义化 401 JSON」通过）。
- 已完成检查与证据：
  - **前置与基线（2/2 PASS）**：`GET http://127.0.0.1:18803/actuator/health` → `200`；`/private/tmp/dms-airetest/bin/db-query.sh "SELECT id,status FROM tnt_tenant WHERE id=920"` → `920 ACC_AI_RETEST_T5 ACTIVE`。
  - **熔断 1｜单应用撤销（10/10 PASS）**：`retest_r5_admin` 租户登录 `200 code=0`；`POST /oauth/register` → `201`、`client_id=dcr_2138197000811470850`（`r5-retest-1798620865`）。经受控 `GET /api/agent/oauth/consent-context`（200）→ `POST /oauth/authorize/decision`（200）→ `POST /oauth/token`（PKCE S256）签出 Agent Token（`eyJ...`，`act=AGENT`、`tv=3`、`gid=2138197000886968322`、剩余 `3600s`）。撤销前 `/mcp` `tools/list` → `200`、`tools=13` 含 `dms_search_orders`；`GET /api/agent/tools` → `200`、`tools=13`。`GET /api/agent/grants` 原始响应含 `"id":"2138197000886968322"`（JSON 字符串）且状态 `ACTIVE`。按精确字符串 `POST /api/agent/grants/2138197000886968322/revoke` → `200`、`code=0`、`data.status=REVOKED`、`data.id=2138197000886968322`、`revokedAt=2026-12-30 16:54:25`；真库 `agt_oauth_grant` 该行 `status=REVOKED`、`revoked_at=2026-12-30 16:54:25.482`、`expires_at > NOW(3)=1`；`cmn_audit_log` 行 `channel=agent`、`action=AGENT_GRANT_REVOKED`、`target_type=OAUTH_GRANT`、`target_id=2138197000886968322`、`result=SUCCESS`。同一未过期 Token 下一次 `/mcp` → `401 {"error":"invalid_token",...}`（含 `WWW-Authenticate`）、`GET /api/agent/tools` → `401 invalid_token`。
  - **熔断 2｜改密递增 `token_version`（6/6 PASS）**：`retest_r5_pwd` 登录 `200`，签发 Token `tv=9`（与真库 `token_version=9` 一致），`/mcp tools/list` → `200`、`tools=13`。调用 `POST /api/tenant/v1/auth/change-password` → `200 code=0`，真库 `token_version 9→10`、`status=ACTIVE`；原未过期 Token（`exp_in=3600s`）`/mcp` → `401 invalid_token`、`/api/agent/tools` → `401 invalid_token`。随后用新密码登录并改回原密码（均 `200`），原密码登录 `200`，真库 `token_version=11`、`status=ACTIVE`。
  - **熔断 3｜账号停用（5/5 PASS）**：`retest_r5_disable` Token `tv=6`，`/mcp tools/list` → `200 tools=13`。管理员 `PATCH /api/tenant/v1/users/920303/status {"status":"DISABLED"}` → `200 code=0`；真库 `status=DISABLED`、`token_version 6→7`。原 Token `/mcp` → `401 invalid_token`、`/api/agent/tools` → `401 invalid_token`。恢复 `ACTIVE`（`200`；真库 `ACTIVE`），重新登录签发新 Token（`tv=7`）→ `/mcp 200 tools=13`、`/api/agent/tools 200`；旧 Token 仍 `401`。
  - **熔断 4｜租户停用 + D1（7 PASS / 4 FAIL）**：停用前管理员 Agent Token `/mcp 200 tools=13`、`/api/agent/tools 200`，租户会话 `GET /api/assistant/suggestions?currentPath=/tenant/orders` → `200 code=0 data.mode=offline`。平台超管登录 `200`，`PATCH /api/platform/v1/tenants/920/status {"status":"SUSPENDED"}` → `200 data.status=SUSPENDED`；真库 `tnt_tenant 920=SUSPENDED`，4 账号 `token_version` 全部 +1（`920301:3→4`、`920302:11→12`、`920303:7→8`、`920304:3→4`）。停用后：
    - Agent Token `/mcp tools/list` → **HTTP `401`** `{"error":"invalid_token",...}`（F4-3a 非 500 语义化 PASS；F4-3b 要求 403 → **FAIL**）；
    - Agent Token `GET /api/agent/tools` → **HTTP `401`** `{"error":"invalid_token",...}`（F4-4a PASS；F4-4b 要求 403 → **FAIL**）；
    - D1：租户管理员会话 `GET /api/assistant/suggestions?currentPath=/tenant/orders` → **HTTP `401`**、`Content-Type: application/json`、非空 `{"code":40100,"message":"Unauthenticated principal","traceId":"648e7e1fdf094803979f72082fb36373"}`；`POST /api/assistant/chat/stream`（`Accept: text/event-stream`）→ **HTTP `401`**、`application/json`、非空 `{"code":40100,"message":"Unauthenticated principal","traceId":"535f83da2dbd43f294515e5f9d7a0df4"}`。两项均非首轮 `500`、非空 JSON、`/private/tmp/dms-airetest/logs/main.log` 对应 traceId 0 条 ERROR/Unhandled 堆栈（F4-7 PASS），但未返回 R5 要求的 `403`（F4-5/F4-6 **FAIL**）。
    - 恢复 `PATCH ... {"status":"ACTIVE"}` → `200`；真库 `ACTIVE`；重新登录管理员 → suggestions `200 code=0 mode=offline`；重新签发 Agent Token（`tv=4`）→ `/mcp 200 tools=13`、`/api/agent/tools 200`；旧 Token 仍 `401`（F4-8 PASS）。
  - **熔断 5｜临时角色 RBAC 实时回收（6/6 PASS）**：真库角色 `9200202 T5_TEMP_RBAC` 初始 `["order:read","distributor:read"]`；为 `retest_r5_rbac` 以 `domains=["distributor","order"]` 签发 Token（请求全 5 域会被拒 `403 "Requested resource scope is outside the current user's permitted scope"`，域裁剪有效）。`/mcp tools/list 200 tools=7` 与 `GET /api/agent/tools 200 tools=7` 均含 `dms_search_orders`、`dms_search_distributors`。管理员 `PUT /api/tenant/v1/roles/9200202` 传 `{"roleName":"AI复测临时只读角色","permissionCodes":["distributor:read"]}` → `200`；真库权限变 `["distributor:read"]`。不重新登录、不重新授权，同一 Token 立即 `/mcp tools/list 200 tools=4`、`GET /api/agent/tools 200 tools=4`，`dms_search_orders` 被裁剪、`dms_search_distributors` 保留。直接 `POST /mcp` `tools/call dms_search_orders` → HTTP `200` JSON-RPC `result.isError=true`、文本 `Agent tool is not permitted: dms_search_orders`（0 业务数据）；薄 REST `POST /api/agent/tools/dms_search_orders` → `403 application/json` `{"code":40300,"message":"Agent tool is not permitted: dms_search_orders","traceId":"bd28ea52227f4e00a5f775f56e8e061a"}`（非 500）。恢复角色 `["order:read","distributor:read"]` → `200`，同一 Token `/mcp tools/list` 重新含 `dms_search_orders`（`tools=7`）。
  - **清理与隔离（C-0 PASS + 终态复核）**：仅操作租户 920 及 `retest_r5_*` 账号，未动 `DEMO_TENANT`/`DEMO_TENANT_B`（终态均 `ACTIVE`）。清理后真库：`agt_oauth_grant` tenant 920 共 25 行全部 `REVOKED`、`ACTIVE=0`；`ai_assistant_session` tenant 920 `0` 行；`tnt_tenant 920=ACTIVE`；4 账号均 `ACTIVE` 且原密码登录均 `200`（`token_version`：admin 4、pwd 12、disable 8、rbac 4，含脚本重跑累计）；角色 `9200202` 权限恢复 `["order:read","distributor:read"]`。证据与脚本仅存 `/private/tmp/dms-airetest/R5/`。
- 发现缺陷与观察项（含定级）：
  - **Low｜D1 状态码语义未达 R5 字面要求（500 已闭环，403 未达成）**：租户 `SUSPENDED` 后 `/api/assistant/suggestions` 与 `/api/assistant/chat/stream` 实测 HTTP `401`、`code=40100`（`Unauthenticated principal`，`application/json` 非空、无 ERROR 堆栈）；`/mcp` 与 `/api/agent/tools` 实测 `401 invalid_token`，而 R5 字面要求 `403`。根因：`DmsPrincipalResolver.resolveTenant()` 对停用租户返回 `Optional.empty()` → kit `AssistantController.requirePrincipal()` 抛 `AiException.unauthorized` → 宿主 B1 映射 `401/40100`；`DmsAgentTokenAuthenticator` 对停用租户返回 `Optional.empty()` → kit 返回 `401 invalid_token`。影响：fail-closed、0 数据泄露，首轮 High D1 的 `500` 已消除并返回非空 JSON，但状态码与 `/api/tenant/**` 通道的 `403/40302` 不一致。补充：仓库单测 `dms-app/src/test/java/com/ld/dms/app/ai/AgentMcpOAuthSecurityTest.java` 的 `disabledAccountAndSuspendedTenantCutoffExistingUnexpiredTokens` 自身断言停用租户下 `/mcp`/`/api/agent/tools` 返回 `401 invalid_token`，即 R5 对 Agent 路径的 `403` 期待与既定单测/实现冲突；`/api/assistant/*` 的 `401` vs `403` 属真实口径偏差。最终按主计划 D1 口径（「AiException 映射 400/401/403/404 非 500」）或 R5 字面 `403` 的裁决权在主任务；R5 字面断言计 4 FAIL（F4-3b / F4-4b / F4-5 / F4-6）。
  - **Observation｜O-R5-01（非产品缺陷）**：DCR 无客户端删除/停用 API，本任务 4 次脚本执行各注册 1 个 `r5-retest-*` 客户端（`dcr_2138196348483952642`、`dcr_2138196494856773634`、`dcr_2138196945140473857`、`dcr_2138197000811470850`）仍为 `agt_oauth_client.status=ACTIVE`（`dcr_registered=1`），关联 grant 已全部 `REVOKED`；待 R9 销毁环境，与 A6 `O-A6-01` 同类。
  - **Observation｜O-R5-02（执行说明，非产品缺陷）**：本地脚本 run1–run3 因自身断言/解包/请求域写法错误中断（均已修正，未计入最终 41 项断言），`atexit` 清理均恢复租户、账号、角色并撤销已建 grant；最终完整结果为 run4。脚本重跑导致 `token_version` 累计值升高与多 4 行 DCR 客户端，终态已逐项核对。
- 剩余未完成项：R5 清单项已全部执行，无未测项。待主任务裁决 4 条 `403` 期待 FAIL 是否计入产品缺陷/验收阻塞（或按主计划口径视为「500→语义 401」已闭环、仅记 Low 观察项）；4 个 `r5-retest-*` DCR 客户端、tenant 920 的 25 行 `REVOKED` grant 等临时数据待 R9 统一销毁。
