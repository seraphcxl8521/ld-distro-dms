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

- 状态：Completed
- 断言统计（PASS / FAIL）：运行期黑盒 **84 PASS / 1 FAIL（85 项）**；静态与边界审计 **8/8 PASS**；合计 **92 PASS / 1 FAIL（93 项）**。执行脚本 `/private/tmp/dms-aif1/F1/f1a_acceptance.py`，完整输出 `/private/tmp/dms-aif1/F1/run2.log`，结构化证据 `/private/tmp/dms-aif1/F1/evidence.json`。
- 已完成检查与证据：
  - **静态与边界审计（8/8 PASS）**：
    1. `git diff --name-only 842ccc7..39ac6ae` 共 18 个文件，全部限定在 `dms-assistant/`、`dms-agent/`、`dms-app/`、`AGENTS.md` 与 `docs/`（PLANS/QUALITY_SCORE/SECURITY/exec-plans）；`git status --porcelain` 执行前为空（收尾仅回写本 Spec「已完成记录」）；当前分支 HEAD `6e904e0`（协调员在执行中追加 plan 文档提交 `07b6a61`、`6e904e0`，F1 代码提交 `26c923a` 未变）。
    2. 只读核实 `cxl-ai-copilot-kit` worktree `git status --porcelain` 为空（HEAD `de87cdf`），零脏改动。
    3. `DmsPrincipalResolver.resolveTenant()` 在租户非 ACTIVE 时抛 `BusinessException(ErrorCode.TENANT_SUSPENDED)`（`ErrorCode.TENANT_SUSPENDED = 40302 / HTTP 403 / 租户已停用`，`DmsPrincipalResolver.java:54`）。
    4. `GlobalExceptionHandler.handleBusinessException` 先调用 `clearProducibleMediaTypes(request)` 移除 `HandlerMapping.PRODUCIBLE_MEDIA_TYPES_ATTRIBUTE`，再经 `jsonResponse` 显式返回 `Content-Type: application/json`（`GlobalExceptionHandler.java:43-49,146-155`）。
    5. `DmsAgentTokenAuthenticator.rejectSuspendedTenant()` 仅在 `verifyToken` 经 `tokenCodec.parseAndVerify` 验签且 `act=AGENT`、`scope` 含 `dms:l1:read`、`aud=TENANT`、正整数 `tid/sub` 与 `tv` 合法后才查询租户状态；非法/畸形/验签异常 Token 均被捕获后返回，不抛异常；仅租户存在且非 ACTIVE 时抛 `TENANT_SUSPENDED`（`DmsAgentTokenAuthenticator.java:73-114`）。
    6. `DmsAgentWebMvcConfig` 拦截模式为 `{"/mcp", "/mcp/**", "/api/agent/tools/**"}`，注册宿主 `DmsAgentTenantInterceptor`（`DmsAgentWebMvcConfig.java:13,21-27`）。
    7. 敏感明文扫描（`rg` 覆盖 `dms-assistant/src`、`dms-agent/src`、`dms-app/src`、F1 相关文档）JWT/密码/密钥/Token 字面量 0 命中。
    8. 文档一致性：`docs/QUALITY_SCORE.md` F1 记录（`26c923a`、`make verify` 1431/1431）、`docs/SECURITY.md` 停用租户 Fail-Closed 口径（F1）与 `docs/exec-plans/tech-debt-tracker.md` `TD-007 Resolved` 均与实现一致。
  - **基线（B1–B13，13/13 PASS）**：`f1_admin` 登录 `200 code=0`；`GET /api/assistant/suggestions?currentPath=/tenant/orders` `200 code=0 mode=offline`；DCR `POST /oauth/register` → `201`，`client_id=dcr_2138208402322321410`（`client_name=f1a-1798623583-857808`），真库 `agt_oauth_client` 行 `tenant_id=NULL, dcr_registered=1, status=ACTIVE`；`consent-context` `200` `workspaceName=F1验收临时租户`、5 域 `distributor/order/commission/settlement/system`；`authorize/decision` `200 approved=true`；PKCE S256 `/oauth/token` `200`，Agent Token 脱敏 `eyJ...(500)`，claims `act=AGENT aud=TENANT tid=930 sub=930301 tv=1 gid=2138208402938884098`、域全 5 域；`/mcp` `tools/list` `200 tools=13`；`GET /api/agent/tools` `200 tools=13`；`GET /api/agent/grants` 返回 `"id":"2138208402938884098"`（19 位 JSON 字符串、`status=ACTIVE`）；平台超管登录 `200`；`PATCH /api/platform/v1/tenants/930/status {"status":"SUSPENDED"}` `200 data.status=SUSPENDED`；真库 `tnt_tenant 930=SUSPENDED`；真库 3 个 `f1_*` 账号 `token_version` 全部 `1→2`（`930301/930302/930303`）。
  - **停用租户 `403/40302`（T1–T5、T1L–T5L，10/10 PASS）**：5 个入口全部 HTTP `403`、`Content-Type: application/json`、非空体 87 字节、`code=40302`、`message=租户已停用`，无 `401/500/406/空体`；traceId 分别为 `29bb8a26e0f94ff991d6efcb5eb60f76`（suggestions）、`5a3d7ed562424679994bf90a7bb3426e`（chat/stream，`Accept: text/event-stream`）、`9fa373d10f1842dda9c5547c5de82582`（`/mcp` tools/list）、`d8e78212f8da4ff3991fb001a65354e4`（`GET /api/agent/tools`）、`83333db9c4f7490482b474c53fe5bd9f`（`POST /api/agent/tools/dms_search_orders` `{}`）；`/private/tmp/dms-aif1/logs/main.log` 共 55 行，全文件 `ERROR|Unhandled exception|level_value:40000` 0 命中，上述 5 个 traceId 无 ERROR 堆栈（403 BusinessException 不落 ERROR 日志，traceId 命中 0 行）。
  - **无效凭据不过度拦截与跨通道（I1–I23，23/23 PASS）**：停用租户下 `/mcp` 与 `/api/agent/tools` 对无 Authorization、畸形 `Basic`/`Bearer`、随机字符串、篡改签名的无效签名 JWT 均 `401 application/json {"error":"invalid_token"}`（绝非 403）；`POST /api/agent/tools/dms_search_orders` 随机 Token 亦 `401 invalid_token`；`/api/assistant/suggestions` 匿名/随机/畸形 Bearer 均 `401 code=40100 Unauthenticated principal`（非 403/500）；`DEMO_TENANT` 的 `f1_user_t1` 登录 `200`（userId 930101、tenant 1），在租户 930 停用期间仍成功签发 Agent Token（`tid=1 sub=930101 tv=1 gid=2138208405933617153`、5 域）并 `/mcp` `tools/list` `200 tools=13`、`GET /api/agent/tools` `200 tools=13`（未被误拦）；其自行撤销 grant `200 REVOKED` 后同一 Token `/mcp` → `401 invalid_token`（非 403）；演示分销商 T1 登录 `200`、`/api/assistant/suggestions` → `401 code=40100`（非 500）；平台超管 Token 调 `/mcp` 与 `/api/agent/tools` 均 `401 invalid_token`。
  - **恢复与账号停用（D1–D12，12/12 PASS）**：`PATCH` 租户 930 `ACTIVE` `200`、真库 `ACTIVE`；`f1_admin` 重新登录 `200`；`f1_member` 登录 `200` 并签发 Agent Token（`sub=930302 tv=2 gid=2138208407451955202`），停用前 `/mcp tools/list` `200 tools=13`；管理员 `PATCH /api/tenant/v1/users/930302/status {"status":"DISABLED"}` `200`，真库 `status=DISABLED`、`token_version 2→3`；其 Agent Token `/mcp` → `401 invalid_token`、`GET /api/agent/tools` → `401 invalid_token`，其会话 `suggestions` → `401 code=40100`（非 403/500）；恢复 `ACTIVE` `200`（真库 `ACTIVE`），重新登录 `200`；被 `kickout` 的旧会话 `suggestions` 仍 `401 code=40100`。
  - **RBAC 与恢复基线（RB1–RB12，11 PASS / 1 FAIL）**：`f1_low` 登录 `200`，`consent-context` 域选项仅 `["distributor"]`，签发 `domains=["distributor"]` Agent Token `200`（`sub=930303 tv=2 gid=2138208409049985025`）；`POST /api/agent/tools/dms_search_orders` → `403 code=40300 "Agent tool is not permitted: dms_search_orders"`（非 500）；`POST /api/agent/tools/dms_search_distributors` → `200 code=0`；`f1_admin` 重新登录 `200` 并重签 Agent Token `200`（`tv=2 gid=2138208409603633154`），`suggestions` `200 code=0`、`/mcp tools/list` `200 tools=13`、`GET /api/agent/tools` `200 tools=13`；停用前旧 Agent Token `/mcp` 与 `GET /api/agent/tools` 均 `401 invalid_token`；**RB12 停用前旧 `f1_admin` 会话 Token 在租户恢复 `ACTIVE` 后 `GET /api/assistant/suggestions?currentPath=/tenant/orders` 实测 `200 code=0 mode=offline`（FAIL，Spec 字面预期 401）**，详见观察项 O-F1A-01。
  - **恢复后撤销授权仍 `401`（F1–F5，5/5 PASS）**：撤销重签管理员 grant `2138208409603633154` `200 REVOKED`，同 Token `/mcp` 与 `GET /api/agent/tools` 均 `401 invalid_token`；撤销 `f1_low` grant `2138208409049985025` `200 REVOKED`，同 Token `POST dms_search_distributors` → `401 invalid_token`。
  - **清理与零残留（C1–C10，10/10 PASS）**：剩余 2 个 ACTIVE grant（`2138208407451955202`、`2138208402938884098`）经 `POST /api/agent/grants/{id}/revoke` 全部 `200 REVOKED`；`f1_admin`/`f1_member`/`f1_low` `GET /api/assistant/sessions` 均 `listed=0, deleted=[]`（本轮未创建助手会话）。终态真库/API：`tnt_tenant` 1/2/930 均 `ACTIVE`（`DEMO_TENANT`/`DEMO_TENANT_B` 未改动）；`f1_admin/f1_member/f1_low` 均 `ACTIVE`（`token_version` 2/3/2），`f1_user_t1` `ACTIVE tv=1` 不变；角色 `9300202` 权限维持 `["distributor:read"]`；租户 930 `agt_oauth_grant` 4 行全部 `REVOKED`、`ACTIVE=0`；本任务 DCR 客户端关联 5 条 grant（tenant 1 一条 + tenant 930 四条）全部 `REVOKED`、`ACTIVE=0`，`revoked_at` 均非空；`ai_assistant_session` tenant 930 0 行、tenant 1/user 930101 0 行；清理后三账号重新登录均 `200`。`agt_oauth_client` 仅余 `dcr_2138208402322321410`（`f1a-1798623583-857808`，`status=ACTIVE`，见 O-F1A-02）。
- 发现缺陷与观察项（含定级）：
  - **无 Blocker / High / Medium 真实产品缺陷**。F1 停用租户 403/40302 在 5 个入口全部实测通过；无效/撤销/停用账号/平台与分销商跨通道保持 401（或 401/403 非 500）；RBAC 越权保持 403/40300；恢复后重签 Token 与助手会话恢复 200。
  - **O-F1A-01（Observation / Low｜验收期望口径偏差，非 F1 引入缺陷）**：RB12 实测停用前签发的租户助手会话（Sa-Token）在租户恢复 `ACTIVE` 后 `GET /api/assistant/suggestions` 返回 `200 code=0 mode=offline`，未按 Spec 字面因 `token_version` 自增返回 401。根因：`PlatformTenantService.updateTenantStatus` 停用时仅 `incrementTenantTokenVersions`，未 `IamStpKit.TENANT.kickout`；`DmsPrincipalResolver` 校验租户 `ACTIVE` + 用户 `ACTIVE`，不校验 Sa-Token 会话的 `token_version`；`token_version` 用于 Agent Access Token 的 `tv` 熔断（`docs/SECURITY.md` 秒级熔断条款），且 ADR 008 明确「恢复 `ACTIVE` 后恢复访问」。停用期间同一会话仍 `403/40302`（T1），fail-closed 未受影响。影响：恢复后旧人类会话可继续使用（与既有 ADR 一致）；如需恢复后强制重新登录，应单独在租户停用流程增加全员 `kickout` 或会话 `token_version` 校验并同步 ADR/Spec，本次不计阻塞缺陷，按字面计 1 FAIL 供主任务裁决。
  - **O-F1A-02（Observation / Info）**：DCR 无客户端删除 API，本任务注册的 `dcr_2138208402322321410`（`f1a-1798623583-857808`）仍为 `agt_oauth_client.status=ACTIVE`（`tenant_id=NULL, dcr_registered=1`），关联 5 条 grant 已全部 `REVOKED`；待协调员销毁隔离环境，与 A6 `O-A6-01`、R5 `O-R5-01` 同类。
  - **O-F1A-03（执行说明，非产品缺陷）**：首轮 `run1` 因本地脚本函数名 `http` 与标准库 `http.client` 冲突，在发首个请求前即退出（0 断言、未产生 API 变更）；修正后 `run2` 完整执行 85 项，终态与清理均已复核。另：过期 JWT（签名有效、`exp` 已过）因无签名密钥未在真实环境构造，本轮以「篡改签名 JWT」覆盖 `parseAndVerify` 失败路径（`/mcp` 与 `/api/agent/tools` 均 `401 invalid_token`）；过期分支由仓内 `DmsAgentTokenAuthenticatorTest` 覆盖，真实环境未测。
- 剩余未完成项：验收清单项已全部执行，无跳过项；待主任务裁决 RB12 的 1 项字面 FAIL（O-F1A-01，Observation/Low）及是否要求在租户停用/恢复后强制失效旧人类会话。隔离环境残留仅已知 DCR 客户端 `dcr_2138208402322321410`、5 条 `REVOKED` grant 与正常递增的 `token_version`（无 ACTIVE grant、无助手会话、租户与账号均 ACTIVE）；`make verify` 与前端/浏览器验证不在本任务范围，未重跑。
