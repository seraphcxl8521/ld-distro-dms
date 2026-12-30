# R6：真实 Redis 三类 429 限流（Agent 工具 `429 + Retry-After`、助手 429、DCR 429 与 DB 隔离）复验

## 任务元数据

- **任务编号**：R6（阶段 1 并行，优先级 P0）
- **关联 Issue / PR**：Issue #24 / Draft PR #25
- **对应闭环缺陷 / 回归范围**：**High D1 / D-A7-01**（Agent 工具限流返回 `429 + Retry-After` + JSON，绝非 `500`）+ 三类真实 Redis 限流与 DB 1 / DB 0 物理隔离复验
- **预估完成时长**：4 分钟
- **难度评分**：2 / 4
- **委派智能体**：`codex`
- **工作树**：主工作树（只读，不开新工作树）
- **目标实例**：**独占**低限流后端 `http://127.0.0.1:18805`（连 Redis `127.0.0.1:18802` **DB 1**，三类限流阈值均为 `3/min`）+ 只读核验 Redis DB 0 / DB 1 键空间
- **专属凭据**：读取 `/private/tmp/dms-airetest/creds.env` 中的 `R6` 专属租户运营账号（`retest_r6`）
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-retest-acceptance.md](../2026-12-30-cxl-ai-copilot-kit-retest-acceptance.md)

## 环境与防冲突禁令

- **只验不改源码、不提交 Git commit**；仅允许回写本 Spec 文件底部「已完成记录」。
- **绝对不动环境**：严禁 `docker`、`kill`/`pkill`、启停服务或执行 `FLUSHDB` / `FLUSHALL`；全部高频触发请求严格打向 `:18805`，绝不打向 `:18803`。

## 大范围黑盒复验清单

1. **High D1 / D-A7-01 重点闭环：Agent 工具调用真实 Redis 429 限流**：
   - 在 `:18805` 完成 DCR（`retest-r6-*`）→ 授权 → PKCE S256 换取 Agent Token；
   - 连续调用 `POST /api/agent/tools/{name}`（或 `POST /mcp` `tools/call`）超过阈值（3 次/分钟）：
     - 前 3 次返回 `200`；
     - 第 4 次**必须返回 HTTP `429`**、包含正整数 `Retry-After` 响应头、`Content-Type: application/json`、非空 JSON（`code=42900`），**绝非首轮的 HTTP `500`**；
     - 同时核验该授权记录 `GET /api/agent/grants` 中 `id` 为 JSON 字符串，撤销返回 `200 REVOKED`。
2. **应用内帮助助手真实 Redis 429 限流回归**：
   - 使用 `retest_r6` 连续调用 `:18805` 的 `POST /api/assistant/chat/stream`（携带 `Accept: text/event-stream`）超过阈值（3 次/分钟）：
     - 前 3 次返回 `200` SSE；
     - 第 4 次返回 HTTP `429` + `Retry-After` + 非空 JSON（`Content-Type: application/json`，非 406/空体/500）。
3. **OAuth DCR 动态客户端注册真实 Redis 429 限流回归**：
   - 连续调用 `:18805` 的 `POST /oauth/register` 超过阈值（3 次/分钟），第 4 次返回 HTTP `429` + `Retry-After` + 非空 JSON。
4. **Redis DB 1 真实写入与 DB 0 零污染校验**：
   - 只读检查隔离 Redis `:18802` **DB 1** 存在对应限流计数键且带合理 TTL，同时确认 `:18803` 所用 **DB 0** 未被本任务高频触发限流污染。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新用例，将已完成断言、HTTP/Redis 证据与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Completed
- 断言统计（PASS / FAIL）：PASS 44 / FAIL 0（44 条互不重叠断言：Agent/OAuth 链路 22 + 助手 7 + DCR 6 + Redis 隔离 9；DCR 第 1 次计入第 1 组，不重复计数；清单 1/2/3/4 全部通过，High D1 / D-A7-01 与三类真实 Redis 429 限流复测闭环）
- 已完成检查与证据：
  - **执行方式**：全程只读验收（未改源码/配置/测试/计划，未执行 `kill`/启停/`FLUSHDB`/清库，未改演示基线），仅使用独占 `http://127.0.0.1:18805`（Redis DB 1）、`retest_r6` 账号与文档化只读辅助脚本；原始响应/头部与 Redis 快照落盘于 `/private/tmp/dms-airetest/R6/`（Token 未写入仓库与报告）。
  - **1. High D1 / D-A7-01 Agent 工具真实 Redis 429（含 `/mcp` 补验与授权字符串 ID）**：
    - DCR `POST /oauth/register`（`client_name=retest-r6-1798620970-1`）→ `201`，`client_id=dcr_2138197443855806466`；`GET /api/agent/oauth/consent-context` → `200`，默认 `resourceScopes.domains` 为 5 域；`POST /oauth/authorize/decision`（PKCE S256 + 5 域）→ `200 approved=true` 返回 code 且回显 state；`POST /oauth/token`（`authorization_code` + `code_verifier`）→ `200`，`token_type=Bearer`、`scope=dms:l1:read`、返回 `access_token`/`refresh_token`；`GET /api/agent/tools` → `200`，13 个工具可见（`dms_workbench_overview` 等）。
    - `POST /api/agent/tools/dms_workbench_overview`（`{}`）连续 4 次（08:56:45Z）：#1/#2/#3 均 `200 code=0`，`data.success=true`（`pendingDistributorCount=2, processingReverseOrderCount=2, settlementHoldOrderCount=2, arrearsAccountCount=0, pendingWithdrawCount=2, failedPayoutCount=3, stuckPayingPayoutCount=2`）；#4 `HTTP 429`，`Retry-After: 60`，`Content-Type: application/json`，body `{"code":42900,"message":"Agent tool per-minute rate limit exceeded; retry after 60 seconds","traceId":"b5e16f5d66b64ee282fb719850eaf799"}`（非首轮 `500`）。
    - 补验 `POST /mcp` `tools/call`（第二个 DCR 客户端 `dcr_2138197444006801410`，仅授 `order` 域）：#1/#2/#3 均 `200` JSON-RPC（仅返回 `processingReverseOrderCount=2, settlementHoldOrderCount=2`），#4 `429` + `Retry-After: 60` + `application/json` + `code=42900`。
    - `GET /api/agent/grants` 原始响应文本：`"id":"2138197556665806850"`（JSON 字符串，19 位，JQ `type=string`）；`POST /api/agent/grants/2138197556665806850/revoke` → `200`，`status=REVOKED`、`revokedAt=2026-12-30 16:57:08`；旧 `access_token` 再调 `GET /api/agent/tools` → `401 invalid_token`。
  - **2. 应用内帮助助手真实 Redis 429（SSE 端点）**：
    - `retest_r6` 租户 Token 连续 4 次 `POST /api/assistant/chat/stream`（`Accept: text/event-stream`，问题「如何创建订单？」、`currentPath=/orders`，08:57:20Z）：#1/#2/#3 均 `HTTP 200`、`Content-Type: text/event-stream`，完整事件 `meta,delta,references,routes,done`（`meta.mode=offline`，sessionId 依次 `2138197734894366721`/`2138197735393488897`/`2138197735674507266`，响应 5056/5055/5055 字节）；#4 `HTTP 429`、`Retry-After: 60`、`Content-Type: application/json`、非空 JSON `{"code":429,"message":"提问过于频繁，请稍后再试"}`（61 字节；非 406/空体/500）。
  - **3. OAuth DCR 真实 Redis 429**：
    - `POST /oauth/register` 连续 4 次（08:56:11Z，同一 IP 127.0.0.1，合法 payload）：#1/#2/#3 均 `201 application/json` 返回各自 `client_id`（`dcr_2138197443855806466`/`dcr_2138197444006801410`/`dcr_2138197444115853314`）；#4 `HTTP 429`、`Retry-After: 60`、`Content-Type: application/json`、非空 JSON `{"error":"rate_limited","error_description":"Too many client registration requests; retry after 60 seconds"}`。
  - **4. Redis DB 1 真实写入与 DB 0 零污染**：
    - DB 1（只读 `redis-inspect.sh 1`）：5 个限流键均为 `zset`、元素数 3、TTL 为正——`cxl:ai:rate:agent:dcr:ip:127.0.0.1`（08:56:19Z TTL 111，08:57:29Z TTL 41）、`cxl:ai:rate:agent:min:1:920106:dcr_2138197443855806466`（TTL 75）、`cxl:ai:rate:agent:day:1:920106:dcr_2138197443855806466`（TTL 172755）、`cxl:ai:rate:assistant:1:920106:minute`（TTL 110）、`cxl:ai:rate:assistant:1:920106:day`（TTL 172790）；补验客户端 2 后 DB 1 亦出现 `cxl:ai:rate:agent:{min,day}:1:920106:dcr_2138197444006801410`。
    - DB 0（只读 `redis-inspect.sh 0`）：触发前基线（08:56:00Z）`DBSIZE=198`，触发后（08:57:31Z）仍为 `198`；`SCAN 0 MATCH '*920106*'` 0 键（retest_r6 的 agent/assistant 限流键均未落入 DB 0）；`SCAN 0 MATCH '*dcr_213819744*'` 0 键（R6 三个客户端未产生 DB 0 键）；DB 0 原有 `cxl:ai:rate:agent:dcr:ip:127.0.0.1` 仅 1 个元素、score `1798621038117`（08:57:18Z，晚于 R6 的 08:56:11Z 调用，来自其他并行任务对 `:18803` 的流量），未见 R6 的 3 个时间点。
  - **5. 清理**：两个授权均经 `POST /api/agent/grants/{id}/revoke` 撤销（`2138197556665806850`、`2138197873444810754` 均 `200 REVOKED`）；3 个助手会话经 `DELETE /api/assistant/sessions/{id}` 均 `200 code=0`，`GET /api/assistant/sessions` 返回 `count=0`（DB 中 3 行 `deleted_at` 已置时间、`delete_token=id`，属软删除）。DCR 客户端 3 条 `retest-r6-*` 无文档化删除 API（kit 仅提供注册），保留于隔离库 `agt_oauth_client`，由 R9 销毁环境时一并清理。
- 发现缺陷与观察项（含定级）：**无 Blocker / High / Medium / Low 产品缺陷**；High D1 / D-A7-01 与三类真实 Redis 429 限流复测闭环通过。非缺陷观察：① 三类 429 的 JSON 形状符合各自契约（Agent/MCP 为 DMS `code=42900`，助手为 kit `code=429`，DCR 为 OAuth `error=rate_limited`），均携带正整数 `Retry-After`；② 低限流实例 `:18805` 全量使用 Redis DB 1，故 DB 1 还含登录会话类键（基线 8 键），限流键 `cxl:ai:rate:*` 仍可清晰区分；③ DCR 客户端无删除/停用 API，仅能撤销授权，需在 R9 环境销毁时兜底清理。
- 剩余未完成项：无（R6 清单 1/2/3/4 全部执行完毕）。未在本子任务验证且不属清单：60 秒窗口滑出后的配额恢复、真实外网 LLM 在线模式限流。
