# R2：应用内帮助助手（L0）语义状态码、SSE JSON 异常、平台端受众严格隔离与离线持久化复验

## 任务元数据

- **任务编号**：R2（阶段 1 并行，优先级 P0）
- **关联 Issue / PR**：Issue #24 / Draft PR #25
- **对应闭环缺陷 / 回归范围**：**High D1**（异常映射 + SSE 异常非空 JSON）+ **Medium D2**（平台端 `superScope=false` 严格受众隔离）+ L0 双通道离线 SSE 与 MySQL 持久化大范围回归
- **预估完成时长**：5 分钟
- **难度评分**：2 / 4
- **委派智能体**：`codex`
- **工作树**：主工作树（只读，不开新工作树）
- **目标实例**：主后端 `http://127.0.0.1:18803`（Redis DB 0）+ 只读核验隔离 MySQL `127.0.0.1:18801`
- **专属凭据**：读取 `/private/tmp/dms-airetest/creds.env` 中的 `R2` 专属租户运营账号（`retest_r2`）、平台超管账号与演示分销商账号
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-retest-acceptance.md](../2026-12-30-cxl-ai-copilot-kit-retest-acceptance.md)

## 环境与防冲突禁令

- **只验不改源码、不提交 Git commit**；仅允许回写本 Spec 文件底部「已完成记录」。
- **绝对不动环境**：严禁 `docker`、`kill`/`pkill`、启停服务、修改演示账号密码或清库；测试结束后仅经 `DELETE /api/assistant/sessions/{id}` 清理本任务创建的会话。

## 大范围黑盒复验清单

1. **High D1 闭环：匿名 / 无效 Token / 分销商 Token 与非法参数语义状态码（含 SSE 端点）**：
   - 无 Token 请求 `GET /api/assistant/suggestions` → 必须返回 HTTP `401`、`Content-Type: application/json`、非空 JSON（`code=40100`），绝非 `500`；
   - 无 Token 请求 `POST /api/assistant/chat/stream`（显式携带 `Accept: text/event-stream`）→ 必须返回 HTTP `401`、`Content-Type: application/json`、非空 JSON，绝非 `500` / `406` / 空响应体；
   - 使用对齐盐后的演示分销商登录获取 `IamStpKit.DISTRIBUTOR` Token，请求 `GET /api/assistant/suggestions` 与 `POST /api/assistant/chat/stream` → 必须返回 `401` 或 `403`（非空 JSON，绝非 `500`）；
   - 空问题 `chat/stream` / 非法 feedback 值 / 不存在会话 ID / 跨通道直读对方会话 → 分别返回语义 `400` / `404`（非空 JSON，绝非 `500`），且主后端日志中上述 4xx 请求**不出现 ERROR 堆栈**。
2. **Medium D2 闭环：平台端严格 `PLATFORM` 受众隔离**：
   - 使用平台超管 Token 调用 `GET /api/assistant/suggestions?currentPath=/platform/tenants` → 返回 `200`，建议问题全部为平台运营问题；
   - 平台超管 Token 提问平台问题「停用租户会产生什么影响？」（`POST /api/assistant/chat/stream`）→ `references` 仅含 `PLATFORM` 受众文档（或共享规格），`routes` 与正文站内链接 **0 条 `/tenant/*`**，仅含 `/platform/*`；
   - 平台超管 Token 故意提问租户端专属问题「清退分销商前需要满足哪些前置条件？」「分销商怎么申请提现？」→ `references` 中 **0 条 `TENANT` 受众文档块**，`routes` 与正文站内链接 **0 条 `/tenant/*`**。
3. **租户端 L0 离线 SSE、双通道隔离与持久化回归**：
   - 使用 `retest_r2` 提问租户问题（`Accept: text/event-stream`）→ 收到 `meta(mode=offline)`、`delta`、`references`、`routes`、`done(fallbackMode=OFFLINE_SEARCH)`，`routes` 仅含 `/tenant/*`（0 条 `/platform/*`）；
   - 伪造 `X-Tenant-Id: 2` 创建会话并提问 → 核验 DB `ai_assistant_session.tenant_id` 仍强制归属租户 1；
   - 核验 `POST /api/assistant/messages/{id}/feedback`（`UP`/`DOWN`）与 `DELETE /api/assistant/sessions/{id}` 软删除落库正确，结束后清理本任务全部会话。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新用例，将已完成断言、HTTP/DB 证据、发现缺陷与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Pending
- 断言统计（PASS / FAIL）：待执行
- 已完成检查与证据：待执行
- 发现缺陷与观察项（含定级）：待执行
- 剩余未完成项：待执行
