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

- 状态：Pending
- 断言统计（PASS / FAIL）：待执行
- 已完成检查与证据：待执行
- 发现缺陷与观察项（含定级）：待执行
- 剩余未完成项：待执行
