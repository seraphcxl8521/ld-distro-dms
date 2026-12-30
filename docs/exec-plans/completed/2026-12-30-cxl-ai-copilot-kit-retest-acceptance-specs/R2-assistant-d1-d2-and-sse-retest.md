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

- 状态：Completed
- 断言统计（PASS / FAIL）：PASS 43 / FAIL 0（共 43 条；清单 1/2/3 全部必验项通过，D1、D2 复测闭环）
- 已完成检查与证据：
  - **执行方式**：全程只读验收（未改源码/配置/测试/计划，未执行 docker/kill/启停/清库，未改演示基线），仅经 `http://127.0.0.1:18803` API 与只读 MySQL 辅助脚本核验；脚本与完整落盘证据：`/private/tmp/dms-airetest/R2/run-r2.js`、`/private/tmp/dms-airetest/R2/evidence.json`（Token 未写入仓库与报告）。执行命令 `node /private/tmp/dms-airetest/R2/run-r2.js` → 输出 `SUMMARY PASS=43 FAIL=0`。
  - **1. High D1 语义状态码（含 SSE 端点）**：
    - 匿名 `GET /api/assistant/suggestions` → `HTTP 401`、`Content-Type: application/json`、`{"code":40100,"message":"Unauthenticated principal","traceId":"1e63859427904d628a13f482740e1682"}`；匿名 `POST /api/assistant/chat/stream`（`Accept: text/event-stream`）→ `HTTP 401`、`application/json`、非空 JSON `code=40100`（非 500/406/空体）。
    - 无效 Bearer Token 调 `GET suggestions`、`POST chat/stream` → 均 `HTTP 401`、`application/json` 非空 JSON `code=40100`（非 500）。
    - 演示分销商 T1 登录 `POST /api/distributor/v1/auth/login` → `200 code=0` 取得 `IamStpKit.DISTRIBUTOR` Token；该 Token 调 `GET suggestions`、`POST chat/stream`（`Accept: text/event-stream`）→ 均 `HTTP 401`、`application/json`、非空 JSON `code=40100`（非 500）。
    - 空问题 `POST /api/assistant/chat/stream`（租户 Token、`Accept: text/event-stream`）→ `HTTP 400`、`application/json`、`code=40000`「question must not be empty」；非法 feedback `MAYBE` → `HTTP 400`、`application/json`、`code=40000`「feedback must be UP or DOWN」；不存在会话 ID `GET`/`DELETE /api/assistant/sessions/123456789` → 均 `HTTP 404`、`application/json`、`code=40400`；跨通道直读（租户 Token 读平台会话、平台 Token 读租户会话）→ 双向均 `HTTP 404`、`application/json`、`code=40400`。
    - 日志核验：测试起始行 `main.log` 第 29 行，新增 3 行仅登录 `SECURITY_AUDIT`（`newLineCount=3`）；上述 4xx 的 12 个响应 `traceId` 逐条匹配新增日志 `0` 命中，`newErrorLinesCount=0`、`ourErrorLineCount=0`、`ourStackLineCount=0`（无 ERROR/堆栈）。
  - **2. Medium D2 平台端严格 `PLATFORM` 受众隔离**：
    - 平台超管 `GET /api/assistant/suggestions?currentPath=/platform/tenants` → `200 code=0`、`mode=offline`，4 个问题均为平台运营问题：「怎么开通一个新租户？」「停用租户会产生什么影响？」「怎么重置租户管理员密码？」「怎么强制踢出某个租户的全部账号？」，不含租户业务词。
    - 平台提问「停用租户会产生什么影响？」（`Accept: text/event-stream`）→ SSE `200`，事件 `meta,delta,references,routes,done`，`meta.mode=offline`、`done.fallbackMode=OFFLINE_SEARCH`；`references` 3 条全部为 `01-tenant-governance#section-6/11/5`（audience=`PLATFORM`），0 条 TENANT；`routes` 为 `["/platform/admins","/platform/tenants"]`（0 条 `/tenant/*`），正文站内链接 0 条 `/tenant/*`（内容 0 处 `/tenant/`）。
    - 平台提问租户专属问题「清退分销商前需要满足哪些前置条件？」→ SSE `200`；`references` 为 `core-business-flows#section-5/7`（`spec` 共享、audience 空）+ `01-tenant-governance#section-4`（`PLATFORM`），0 条 TENANT；`routes` 为 `["/platform/admins","/platform/tenants"]`，0 条 `/tenant/*`；正文站内链接 0 条 `/tenant/*`，且未返回租户端答案正文（不含「清退分销商前需要满足以下前置条件」）。
    - 平台提问租户专属问题「分销商怎么申请提现？」→ SSE `200`；`references` 为 `01-tenant-governance#section-9/4`（`PLATFORM`）+ `core-business-flows#section-11`（`spec` 共享），0 条 TENANT；`routes` 同上，0 条 `/tenant/*`；正文站内链接 0 条 `/tenant/*`。
  - **3. 租户端 L0 离线 SSE、双通道隔离与持久化**：
    - `retest_r2` 登录 `POST /api/tenant/v1/auth/login` → `200 code=0`（DB `tnt_user`：`id=920101,tenant_id=1,status=ACTIVE`）；`GET /api/assistant/suggestions?currentPath=/tenant/orders` → `200`、`mode=offline`、5 个租户问题，不含平台问题「怎么开通一个新租户？」。
    - `POST /api/assistant/chat/stream`（问题「确认收货后的售后期是怎么计算的？」、`currentPath=/tenant/orders`、`Accept: text/event-stream`）→ `200`，`Content-Type: text/event-stream`、`X-Accel-Buffering: no`、`Cache-Control: no-cache`；事件依序 `meta,delta,references,routes,done`（无 `error`），`meta.mode=offline`、`meta.sessionId=2138195789274177538`、`meta.userMessageId=2138195789328703490`、`done.messageId=2138195789509058562`、`done.fallbackMode=OFFLINE_SEARCH`；`delta` 拼接与 `done.content` 一致；`references` 3 条均 TENANT 受众（`02-orders-and-reverse-flow#section-6`、`04-settlement-withdrawal-and-payout#section-2`、`05-system-export-and-audit#section-4`）；`routes` 6 条全部 `/tenant/*`（`/tenant/order-items`、`/tenant/orders`、`/tenant/commission/reversals`、`/tenant/commission/rules`、`/tenant/reverse-orders`、`/tenant/settlement/accounts`），0 条 `/platform/*`；正文站内链接全部 `/tenant/*`、0 条 `/platform/*`。
    - 伪造 `X-Tenant-Id: 2`：`POST /api/assistant/sessions` 创建 `id=2138195789626499073` → DB `tenant_id=1,user_id=920101,audience=TENANT,message_count=0`；随后带 `X-Tenant-Id: 2` 对该会话提问 → SSE `200`、`sessionId` 不变、`done.fallbackMode=OFFLINE_SEARCH`；DB 会话更新为 `message_count=2`，2 条消息（USER/ASSISTANT）`tenant_id` 均为 `1`、`user_id=920101`，无 `tenant_id=2` 行。
    - 双通道列表隔离：租户 `GET /api/assistant/sessions` 返回本通道 2 条（`2138195789626499073`、`2138195789274177538`），不含平台会话；平台 `GET /api/assistant/sessions` 返回本通道 3 条，不含租户会话。
    - MySQL 真实持久化：主会话行 `id=2138195789274177538,tenant_id=1,user_id=920101,audience=TENANT,message_count=2`；消息行与 SSE `userMessageId`/`messageId` 一致，USER 行 `tenant_id=1`，ASSISTANT 行 `fallback_mode=OFFLINE_SEARCH`、`JSON_LENGTH(references_json)=3`、`JSON_LENGTH(routes_json)=6`。
    - 反馈：`POST /api/assistant/messages/2138195789509058562/feedback` `{"feedback":"UP","reason":"R2验收：离线检索结果准确"}` → `200 code=0`，DB `feedback=UP`、`feedback_reason` 一致；再 `{"feedback":"DOWN","reason":"R2验收：切换 DOWN 覆盖更新"}` → `200 code=0`，DB 覆盖为 `feedback=DOWN` 且 `feedback_reason` 更新。
    - 软删除与清理：`DELETE /api/assistant/sessions/2138195789274177538` → `200 code=0`，DB `deleted_at=2026-12-30 16:49:37.259` 非空、`(delete_token=id)=1`，随后租户会话列表不再包含该 ID；本任务其余 4 个会话（伪造头会话 1 + 平台 3）均经同一 `DELETE` API 返回 `200 code=0`；最终 5/5 会话行 `deleted_at IS NOT NULL` 且 `delete_token=id`；复核 `SELECT COUNT(*) FROM ai_assistant_session WHERE user_id=920101 AND deleted_at IS NULL` = `0`，全表活动会话 = `0`。本任务未创建 OAuth client/grant，无需清理。
- 发现缺陷与观察项（含定级）：无 Blocker / High / Medium 缺陷；D1（异常语义状态码 + SSE 非空 JSON + 4xx 无 ERROR 堆栈）与 D2（平台端严格 PLATFORM 受众隔离）均复测闭环通过。非缺陷说明：离线 4xx `AiException` 按实现记 debug 日志，故新增日志中无对应请求行；`DELETE /api/assistant/sessions/{id}` 为软删除（`deleted_at` 非空、`delete_token=id`），符合契约。
- 剩余未完成项：无（R2 清单 1/2/3 全部执行完毕；真实外网 LLM、非 Chromium 浏览器与生产部署不在本子任务范围）。
