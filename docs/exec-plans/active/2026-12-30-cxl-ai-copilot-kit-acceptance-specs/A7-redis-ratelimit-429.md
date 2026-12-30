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

- 状态：Pending
- 断言统计（PASS / FAIL）：
- 已完成检查与证据：
- 发现缺陷与观察项（含定级）：
- 剩余未完成项：
