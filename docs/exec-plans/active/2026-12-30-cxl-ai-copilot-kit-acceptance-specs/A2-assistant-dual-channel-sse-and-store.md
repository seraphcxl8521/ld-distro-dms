# A2：应用内帮助助手（L0）双通道隔离、离线 SSE 与持久化

## 任务元数据

- **任务编号**：A2（阶段 1 并行，优先级 P0）
- **关联 Issue / PR**：Issue #24 / Draft PR #25
- **预估完成时长**：5 分钟
- **难度评分**：2 / 4
- **委派智能体**：`codex`
- **工作树**：主工作树（只读，不开新工作树）
- **目标实例**：主后端 `http://127.0.0.1:18803`（Redis DB 0）+ 只读核验隔离 MySQL `127.0.0.1:18801`
- **专属凭据**：读取 `/private/tmp/dms-aiacc/creds.env` 中的 `A2` 专属租户运营账号（`acc_ai_a2`）、平台超管账号与演示分销商账号
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-acceptance.md](../2026-12-30-cxl-ai-copilot-kit-acceptance.md)

## 环境与防冲突禁令

- **只验不改源码、不提交 Git commit**；仅允许回写本 Spec 文件底部「已完成记录」。
- **绝对不动环境**：严禁 `docker`、`kill`/`pkill`、启停服务、修改演示账号密码或清库；测试结束后清理本任务在 `:18803` 创建的会话（经 `DELETE /api/assistant/sessions/{id}`）。

## 大范围黑盒验收清单

1. **匿名与分销商通道拒绝**：
   - 无 Token 请求 `GET /api/assistant/suggestions`、`POST /api/assistant/chat/stream` 返回 `401`；
   - 携带分销商通道 Token（`IamStpKit.DISTRIBUTOR`）访问上述端点被拒绝（`401`/`403`）。
2. **租户端 L0 离线检索与 POST SSE 协议**：
   - 使用 `acc_ai_a2` 登录获取租户 Token，请求 `GET /api/assistant/suggestions?currentPath=/tenant/orders`，校验返回 `mode=offline` 及租户相关建议问题；
   - 发送 `POST /api/assistant/chat/stream`（携带 `Accept: text/event-stream`），校验响应头 `Content-Type: text/event-stream`、`X-Accel-Buffering: no`，按序收到 `meta`（`mode=offline`）、`delta`、`references`、`routes`、`done`（`fallbackMode=OFFLINE_SEARCH`）；
   - 验证返回路由白名单仅含当前账号有权访问的 `/tenant/*` 路由，不含 `/platform/*` 或未授权路由。
3. **平台端 L0 独立受众与双通道隔离**：
   - 使用平台超管 Token 请求 `/api/assistant/suggestions` 与 `/api/assistant/chat/stream`，校验返回平台受众知识与 `/platform/*` 路由；
   - 验证租户端 `GET /api/assistant/sessions` 无法读取平台端创建的会话，平台端亦无法读取租户端会话；
   - 租户端请求伪造请求头 `X-Tenant-Id: 2`（指向 `DEMO_TENANT_B`），核验落库 `ai_assistant_session.tenant_id` 仍强制归属 `DEMO_TENANT`（不串租）。
4. **MySQL 真实持久化、反馈与软删除**：
   - 核验真库 `ai_assistant_session` 与 `ai_assistant_message` 已落库（`BIGINT` ID 与 `tenant_id`、`audience=TENANT/PLATFORM`）；
   - 调用 `POST /api/assistant/messages/{id}/feedback`（`UP`/`DOWN` + `reason`），核验落库更新；
   - 调用 `DELETE /api/assistant/sessions/{id}`，核验软删除（`deleted_at` 非空且 `delete_token = id`）且列表不可再见。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新用例，将已完成断言、HTTP/DB 证据、发现缺陷与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Pending
- 断言统计（PASS / FAIL）：
- 已完成检查与证据：
- 发现缺陷与观察项（含定级）：
- 剩余未完成项：
