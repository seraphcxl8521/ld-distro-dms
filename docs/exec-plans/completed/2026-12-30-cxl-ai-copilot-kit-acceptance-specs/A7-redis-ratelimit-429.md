# A7：真实 Redis 三类限流（`429 + Retry-After`）黑盒验收

## 任务元数据

- **任务编号**：A7（阶段 1 并行，优先级 P1）
- **关联 Issue / PR**：Issue #24 / Draft PR #25
- **预估完成时长**：4 分钟
- **难度评分**：2 / 4
- **委派智能体**：`codex`
- **工作树**：主工作树（只读，不开新工作树）
- **目标实例**：**独占低限流后端实例 `http://127.0.0.1:18805`（连隔离 Redis DB 1，阈值均为 3 次/分钟）**
- **专属凭据**：读取 `/private/tmp/dms-aiacc/creds.env` 中的 `acc_ai_a7`（归属 `DEMO_TENANT`）
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-acceptance.md](../2026-12-30-cxl-ai-copilot-kit-acceptance.md)

## 环境与防冲突禁令

- **只验不改源码、不提交 Git commit**；仅允许回写本 Spec 文件底部「已完成记录」。
- **绝对不动环境**：严禁 `docker`、`kill`/`pkill`、启停服务或 `FLUSHDB`；**仅向 `:18805` 发请求，绝不向主实例 `:18803` 发高频压测请求**！

## 大范围黑盒验收清单

1. **应用内帮助助手限流（Redis DB 1）**：
   - 使用 `acc_ai_a7` 向 `http://127.0.0.1:18805/api/assistant/chat/stream` 连续发 4 次请求；
   - 验证前 3 次返回 `200`（`text/event-stream`），第 4 次返回 HTTP `429 Too Many Requests`、`Retry-After` 为正整数秒、响应体为结构化中文提示（无堆栈）。
2. **外部 Agent 工具限流（Redis DB 1）**：
   - 使用 `acc_ai_a7` 在 `:18805` 签发 Agent Token，连续 4 次调用 `POST /mcp`（`tools/call` `dms_workbench_overview`）或 `/api/agent/tools/dms_workbench_overview`；
   - 验证前 3 次成功，第 4 次返回 HTTP `429` 且携带正整数 `Retry-After` 响应头。
3. **受控 DCR IP 限流（Redis DB 1）**：
   - 连续向 `http://127.0.0.1:18805/oauth/register` 发送合规 localhost DCR 注册请求直至超限（≤ 4 次，按 `:18805` 阈值 3/min）；
   - 验证超限返回 HTTP `429`、`error: "rate_limited"` 且携带 `Retry-After` 响应头。
4. **验证 Redis DB 1 真实写入**：
   - 通过只读 `redis-cli -p 18802 -n 1 KEYS '*'`（或只读查询）确认存在对应限流键且带合法 TTL，且未污染 Redis DB 0 的主实例限流键。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新用例，将已完成断言、证据、发现缺陷与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Completed
- 断言统计（PASS / FAIL）：20 PASS / 2 FAIL（共 22 条断言，含 1 条登录前置；大范围清单 21 条中 19 PASS / 2 FAIL；2 条 FAIL 同源于缺陷 D-A7-01）
- 已完成检查与证据：
  - **登录前置（1/1 PASS）**：`POST http://127.0.0.1:18805/api/tenant/v1/auth/login`（`tenantCode=DEMO_TENANT`、`username=acc_ai_a7`）→ `200`、`code=0`，Token 仅内存使用（`eyJ... len=497`），未落盘、未写入报告。
  - **清单 1｜应用内帮助助手限流（6/6 PASS）**：
    - 连续 4 次 `POST http://127.0.0.1:18805/api/assistant/chat/stream`（JSON `{"question":"清退分销商前需要满足哪些前置条件？","currentPath":"/tenant/distributors"}`，`Accept: text/event-stream`）：第 1–3 次均 `200`、`Content-Type: text/event-stream`、`Cache-Control: no-cache`、`X-Accel-Buffering: no`，SSE 事件完整（`meta`/`delta`/`references`/`routes`/`done`，`meta.mode=offline`、`done.fallbackMode=OFFLINE_SEARCH`，分别创建 sessionId `2138182000814432258`/`2138182001137393666`/`2138182001259028482`）。
    - 第 4 次 → `429`、`Content-Type: application/json`、`Retry-After: 60`（正整数秒）、响应体 `{"code":429,"message":"提问过于频繁，请稍后再试"}`（结构化中文提示，无堆栈/无 `Exception`/`java.` 文本）。
  - **清单 2｜外部 Agent 工具限流（3/5 PASS，2 FAIL）**：
    - 在 `:18805` 经受控 DCR + PKCE S256 为 `acc_ai_a7` 签发 Agent Token：`POST /oauth/register` → `201` `client_id=dcr_2138182003171631106`（`client_name=acc-a7-1`）；`GET /oauth/authorize?...code_challenge_method=S256` → `302`；`GET /api/agent/oauth/consent-context` → `200 code=0`（`workspaceName=领克汽车示范4S店`，5 域可选）；`POST /oauth/authorize/decision`（全 5 域）→ `200 approved=true`；`POST /oauth/token` → `200`、`token_type=Bearer`、`expires_in=3600`、`scope=dms:l1:read`、含 `access_token`/`refresh_token`（未落盘）。
    - 连续 4 次 `POST /mcp` `tools/call` `dms_workbench_overview`：第 1–3 次均 `200`、JSON-RPC `result.isError=false`、工具 `success=true`（`data` 含 `pendingDistributorCount=2, processingReverseOrderCount=2, settlementHoldOrderCount=2, arrearsAccountCount=0, pendingWithdrawCount=2, failedPayoutCount=3, stuckPayingPayoutCount=2`）。
    - 第 4 次（FAIL）→ HTTP `500`、`Content-Type: application/json`、无 `Retry-After`，响应体 `{"code":50000,"message":"服务内部错误","traceId":"049c189ef2634abd8888dc06f2ebc664"}`（预期 `429` + 正整数 `Retry-After`）。
    - 补充诊断（同限流键）：薄 REST `POST /api/agent/tools/dms_workbench_overview` → 同样 `500 code=50000`（traceId `79e652e9a6334376a9771f3068c2ef3e`，无 `Retry-After`）。日志实证：`/private/tmp/dms-aiacc/logs/lowlimit.log` 两条 `Unhandled exception` 均记 `com.ld.dms.app.web.GlobalExceptionHandler`，堆栈首行为 `com.cxl.ai.copilot.mcp.gateway.AgentRateLimitException: Agent tool per-minute rate limit exceeded; retry after 60 seconds`（`AgentToolExecutionService.java:76`）；同期审计 `AGENT_TOOL_DMS_WORKBENCH_OVERVIEW result=FAIL`、`operatorId=900105`，证明限流实际已生效、仅错误映射失效。
  - **清单 3｜受控 DCR IP 限流（4/4 PASS）**：
    - 连续 4 次 `POST http://127.0.0.1:18805/oauth/register`（`redirect_uris=["http://127.0.0.1:19999/callback"]`、`token_endpoint_auth_method=none`、`client_name=acc-a7-1..4`）：第 1–3 次均 `201` 且返回 `dcr_...` id（`dcr_2138182003171631106`、`dcr_2138182003205185537`、`dcr_2138182003230351362`）。
    - 第 4 次 → `429`、`Retry-After: 60`（正整数秒）、`Content-Type: application/json`、响应体 `{"error":"rate_limited","error_description":"Too many client registration requests; retry after 60 seconds"}`。
  - **清单 4｜Redis DB 1 真实写入与 DB 0 未污染（6/6 PASS）**：
    - 只读查询 `/private/tmp/dms-aiacc/bin/redis-inspect.sh 1 KEYS 'cxl:*'`（各阶段后即时抓取）确认 5 个真实限流键，`TYPE` 均为 `zset`、`TTL` 合法且窗口计数符合预期：
      - `cxl:ai:rate:assistant:1:900105:minute`：`TTL=120`、`ZRANGE 0 -1 WITHSCORES` 3 个成员（助手 3 次成功请求后）；
      - `cxl:ai:rate:assistant:1:900105:day`：`TTL=172800`、3 个成员；
      - `cxl:ai:rate:agent:min:1:900105:dcr_2138182003171631106`：`TTL=119`、3 个成员（3 次成功工具调用后）；
      - `cxl:ai:rate:agent:day:1:900105:dcr_2138182003171631106`：`TTL=172799`、3 个成员；
      - `cxl:ai:rate:agent:dcr:ip:127.0.0.1`：`TTL=120`、3 个成员（3 次成功 DCR 后）。
    - DB 0 核验：`/private/tmp/dms-aiacc/bin/redis-inspect.sh 0 KEYS 'cxl:*900105*'` 为空；A7 DCR 阶段结束时 `redis-inspect.sh 0 EXISTS 'cxl:ai:rate:agent:dcr:ip:127.0.0.1'` = `0`（与基线一致），全部 A7 请求均发往 `:18805`，确认 `900105` 限流键只写 DB 1、未污染 DB 0。注：A7 结束后 15:56 再查发现 DB 0 出现 `cxl:ai:rate:agent:dcr:ip:127.0.0.1`（当时 `TTL=97s`，晚于 A7 结束），系并发任务经 `:18803` 写入，非 A7 请求产生。
  - **清理与残留**：3 个 A7 助手会话均经 `DELETE /api/assistant/sessions/{id}` 返回 `200 code=0`；真库复核 `ai_assistant_session` 共 3 行、`deleted_at IS NOT NULL AND delete_token = id` 3/3；`GET /api/assistant/sessions` 不再含这 3 个 ID。A7 grant `2138182004555751426` 经 `POST /api/agent/grants/2138182004555751426/revoke` 返回 `200 code=0 status=REVOKED`；真库 `agt_oauth_grant` 为 `REVOKED`、`revoked_at=2026-12-30 15:55:47.400`，`status='ACTIVE'` 计数为 0。3 个 DCR 客户端（`acc-a7-1..3`）仍为 `ACTIVE`（无删除 API，见观察项）。脚本与脱敏证据位于 `/private/tmp/dms-aiacc/A7/`（`run-a7.cjs`、`cleanup-a7.cjs`、`a7-evidence.json`），未写入仓库其他文件。
- 发现缺陷与观察项（含定级）：
  - **High｜D-A7-01（真实产品缺陷；与 A3 D1 / A4 D-A4-01 同根因）**：外部 Agent 限流触发时，`AgentToolExecutionService` 抛出的 `AgentRateLimitException`（含 `retryAfterSeconds`）被宿主 `com.ld.dms.app.web.GlobalExceptionHandler` 的 `@ExceptionHandler(Exception.class)` 兜底为 HTTP `500 {"code":50000,"message":"服务内部错误","traceId":"..."}`，未返回 `429` 与 `Retry-After`；`/mcp` 与薄 REST 两个入口均受影响（traceId `049c189ef2634abd8888dc06f2ebc664` / `79e652e9a6334376a9771f3068c2ef3e`）。根因同 A3：kit `AgentGatewayExceptionHandler` 被宿主泛型 advice 抢先（宿主未映射 `AiException` 或 `AgentRateLimitException`）。影响：Redis 限流实际生效，但客户端无法区分限流与服务故障、无法按 `Retry-After` 退避，违反 A7 清单 2 的 `429 + Retry-After` 契约。
  - **High｜D-A7-02（真实产品缺陷，超出 A7 限流清单，供主任务/A9 复核）**：`GET /api/agent/grants` 返回 19 位 `id` 为 JSON number（如 `2138182004555751426`），前端 `@cxl-ai/ai-assistant-core` 的 `parseResponseBody` 直接 `JSON.parse` 且 `AgentGrantView.id` 为 `number | string`，浏览器/Node 解析后精度丢失为 `2138182004555751400`；用该舍入 ID 调 `POST /api/agent/grants/{id}/revoke` 命中 `Agent grant not found` 并返回 `500`（traceId `2097dfafdcd24eb9be1e1a6f3d72da84`），改用真库精确 ID 后撤销成功。影响：`/tenant/profile/agent-grants` 的真实浏览器「撤销授权」对当前 19 位 grant 存在必然失败风险（A9 浏览器实测可进一步确认）。
  - **Observation｜O-A7-01（同 A3 O1 / A4）**：DCR 注册接口无客户端删除/解绑 API；为验证 IP 限流创建的 `acc-a7-1..3`（`dcr_2138182003171631106`、`dcr_2138182003205185537`、`dcr_2138182003230351362`）仍为 `ACTIVE`（对应 grant 已 `REVOKED`），需 A10 统一清理或后续补客户端管理能力。
  - **脚本问题说明（非产品缺陷）**：首次清理脚本用 JS `Number` 解析 19 位 grant id 导致向 `/revoke` 发送舍入 ID 并触发上述 `500`；随后用真库精确 ID 重试成功撤销（`200 REVOKED`）。此为脚本精度问题，但复现了 D-A7-02 的精度丢失路径。
- 剩余未完成项：无（A7 大范围清单 4 项全部执行）。修复 D-A7-01 后需复测清单 2（`/mcp` 第 4 次应返回 `429 + 正整数 Retry-After`，薄 REST 同步复核）；D-A7-02 建议由 A9/主任务在真实浏览器复核 `/tenant/profile/agent-grants` 撤销流程。
