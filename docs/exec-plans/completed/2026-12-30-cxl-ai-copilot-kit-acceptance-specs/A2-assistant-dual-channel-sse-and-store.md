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

- 状态：Handover（大范围清单可执行断言已完成并留痕；仅 1 项分销商 Token 通道拒绝对照因 A0 环境盲索引盐不一致无法取得 Token 未测；发现 2 个真实产品缺陷待修复复测）
- 断言统计（PASS / FAIL）：PASS 23 / FAIL 5（共 28 条；5 条 FAIL = D1 产品缺陷 2 条 + D2 产品缺陷 2 条 + E1 环境阻塞 1 条；另附 O-1/O-2/O-3 观察项）
- 已完成检查与证据：
  - **执行方式与范围**：全程只读验收（未改源码/配置/测试/计划文件，未执行 docker/kill/清库，未改演示基线），仅通过 `http://127.0.0.1:18803` API 与只读 MySQL 辅助脚本核验；复现脚本与完整落盘证据：`/private/tmp/dms-aiacc/A2/run-a2-final.cjs`、`/private/tmp/dms-aiacc/A2/evidence.json`（前一轮对照 `evidence-run1.json`）。登录 Token 仅在内存与 600 权限临时文件间传递，未写入仓库或报告。
  - **1. 匿名与分销商通道拒绝（2 PASS / 3 FAIL）**：
    - 匿名 `GET /api/assistant/suggestions`（无 Authorization）→ 实测 HTTP `500` `{"code":50000,"message":"服务内部错误","traceId":"19bcb33c80c042b286eae0d1f0758333"}`（预期 `401`）→ **FAIL（D1）**；匿名 `POST /api/assistant/chat/stream`（`Accept: text/event-stream`）→ 实测 HTTP `500`、空响应体（预期 `401`）→ **FAIL（D1）**。`/private/tmp/dms-aiacc/logs/main.log:188` 记 `GlobalExceptionHandler` `Unhandled exception, traceId=19bcb33c...` 堆栈 `com.cxl.ai.copilot.core.error.AiException: Unauthenticated principal`。
    - 辅助证据（O-1）：无效 Bearer token `GET suggestions` → 500 `traceId=bac4c299e91941588af35e11f146ec05`，`POST chat/stream` → 500 空响应（同 D1 路径）。
    - 分销商 Token 拒绝（**FAIL/E1 环境阻塞**）：`POST /api/distributor/v1/auth/login`（`DEMO_TENANT` + `DISTRIBUTOR_T1_MOBILE` + creds 密码）首次返回 `401` `code=40101`「用户名或密码错误」，后续重试因失败计数返回 `401` `code=40102`「登录失败次数过多，账号已临时锁定」。只读 DB `dst_distributor#4001.mobile_hash` 与 demo 种子占位盐 `replace_with_random_hmac_salt` 派生 HMAC 一致，与主后端 `backend.main.env` 的 `MOBILE_HMAC_SALT`（sha256 前缀 `22a9edd7`）派生值不一致，故无法在不改环境/DB 的前提下取得 `IamStpKit.DISTRIBUTOR` Token（与 A3 所报 E1 同因，非产品缺陷，环境修复后补测）。
  - **2. 租户端 L0 离线检索与 POST SSE 协议（7 PASS）**：
    - `acc_ai_a2` 登录成功（`tenantId=1, userId=900101`）；`GET /api/assistant/suggestions?currentPath=/tenant/orders` → `200 code=0`、`mode=offline`、`currentPath=/tenant/orders`，5 个建议问题含「分销订单的归因快照在什么时候固化？」「确认收货后的售后期是怎么计算的？」「逆向订单会如何影响分润和结算？」「清退分销商前需要满足哪些前置条件？」「怎么试算分润规则的效果？」，不含平台问题「怎么开通一个新租户？」；租户 token 传 `currentPath=/platform/tenants` 仍返回 TENANT 受众问题。
    - `POST /api/assistant/chat/stream`（问题「确认收货后的售后期是怎么计算的？」，`currentPath=/tenant/orders`，`Accept: text/event-stream`）→ HTTP `200`；响应头 `content-type: text/event-stream`、`x-accel-buffering: no`、`cache-control: no-cache`；事件序列 `meta,delta,references,routes,done`（无 `error`），`meta.mode=offline`、`meta.sessionId=2138180671224254466`、`meta.userMessageId=2138180671232643073`；`delta` 979 字且拼接与 `done.content` 完全一致；`done.messageId=2138180671262003201`、`done.fallbackMode=OFFLINE_SEARCH`、`model=""`。
    - `references` 3 条均命中 TENANT 受众：`02-orders-and-reverse-flow#section-6`、`04-settlement-withdrawal-and-payout#section-2`、`05-system-export-and-audit#section-4`，对照知识包 `audience` 无 PLATFORM 文档；`routes` 返回 `["/tenant/order-items","/tenant/orders","/tenant/commission/reversals","/tenant/commission/rules","/tenant/reverse-orders","/tenant/settlement/accounts"]`，正文链接 4 个全部在 21 条 TENANT 路由白名单内（角色 1101 `TENANT_ADMIN` 拥有这些路由 `authorities` 全部权限），无 `/platform/*` 或未授权路由；租户以平台问题「停用租户会产生什么影响？」提问时仍只返回 TENANT 文档与 `/tenant/*` 路由。
  - **3. 平台端 L0 独立受众与双通道隔离（5 PASS / 2 FAIL）**：
    - 平台 ***` 登录成功（`userId=10001`）；`GET /api/assistant/suggestions?currentPath=/platform/tenants` → `200 code=0`、`mode=offline`，问题为「怎么开通一个新租户？」「停用租户会产生什么影响？」「怎么重置租户管理员密码？」「怎么强制踢出某个租户的全部账号？」，不含租户问题。
    - 平台提问「停用租户会产生什么影响？」（`currentPath=/platform/tenants`）→ SSE `200`（`meta,delta,references,routes,done`），`meta.mode=offline`、`done.fallbackMode=OFFLINE_SEARCH`、`sessionId=2138180671408803842`；`references` 3 条均为 PLATFORM 受众（`01-tenant-governance#section-6/11/5`），正文不含租户专属内容「清退分销商前需要满足」。
    - **平台路由/正文链接越界 → FAIL（D2）**：同一次平台回答的 `routes` 为 `["/platform/admins","/platform/tenants","/tenant/settlement/accounts","/tenant/system/users"]`，`done.content` 含 `[运营账号](/tenant/system/users)` 与 `[结算账户](/tenant/settlement/accounts)`；预期仅 `/platform/*`。进一步平台 token 以租户问题「清退分销商前需要满足哪些前置条件？」提问 → 返回 TENANT 受众 `references` `01-distributor-and-hierarchy#section-4/10/11`、5 条 TENANT `routes`（`/tenant/distributor-tiers`、`/tenant/distributors`、`/tenant/settlement/accounts`、`/tenant/settlement/payouts`、`/tenant/settlement/withdrawals`）及对应 `/tenant/*` 正文链接 → **FAIL（D2）**。
    - 跨通道会话隔离：租户端 `GET /api/assistant/sessions` 仅返回本通道会话（3 条，全部 `userId=900101/TENANT`），平台端仅返回本通道会话（2 条，全部 `userId=10001/PLATFORM`），互不包含对方 `sessionId` → PASS；租户直读平台会话与平台直读租户会话均无数据返回 → PASS（但 HTTP 状态为 `500`，期望 `404`，归入 D1；traceId 分别 `9ad4c54d20254b03ac4cfac4685a3cd9`、`354ff7b12c934363808be0128e4518fd`）。
    - 伪造 `X-Tenant-Id: 2`：`POST /api/assistant/sessions`（header `X-Tenant-Id: 2`）创建「A2-伪造租户头验证」会话，DB 行 `tenant_id=1,user_id=900101,audience=TENANT`；带 `X-Tenant-Id: 2` 对该会话发起 `chat/stream`（问题「清退分销商前需要满足哪些前置条件？」）→ SSE `200`、`meta.mode=offline`、`done.fallbackMode=OFFLINE_SEARCH`，DB 该会话 `message_count=2`，2 条消息均 `tenant_id=1,user_id=900101`，无 `tenant_id=2` 写入，路由全部为合法 TENANT 路由。
  - **4. MySQL 真实持久化、反馈与软删除（9 PASS）**：
    - `information_schema.columns`：`ai_assistant_message.id`、`ai_assistant_session.id` 均为 `bigint`（`column_type=bigint`）。
    - 真库查询：租户会话 `2138180671224254466` 行 `tenant_id=1,user_id=900101,audience=TENANT,message_count=2`；消息 `2138180671232643073`（USER，`tenant_id=1`，`fallback_mode=LLM` 为列默认值）与 `2138180671262003201`（ASSISTANT，`tenant_id=1`，`fallback_mode=OFFLINE_SEARCH`，`refs_len=3`、`routes_len=6`）与 SSE `meta.userMessageId` / `done.messageId` 一致。平台会话 `2138180671408803842` 行 `tenant_id=0,user_id=10001,audience=PLATFORM,message_count=2`；消息 `2138180671438163969` 为 `OFFLINE_SEARCH`（`refs_len=3`、`routes_len=4`）且 `tenant_id=0`。
    - 反馈：租户 `POST /api/assistant/messages/2138180671262003201/feedback` `{"feedback":"UP","reason":"A2验收：离线检索结果准确"}` → `200 code=0`，DB `feedback=UP`、`feedback_reason` 一致、`updated_at=2026-12-30 15:49:32.646`；同消息再次 `{"feedback":"DOWN","reason":"A2验收：切换DOWN覆盖更新"}` → `200 code=0`，DB 更新为 `feedback=DOWN`、`updated_at=15:49:32.700`；平台端消息 `2138180671438163969` feedback `UP` → `200 code=0`，DB `tenant_id=0,feedback=UP`。
    - 软删除：`DELETE /api/assistant/sessions/{伪造头会话 id}` → `200 code=0`；DB 该行 `deleted_at=2026-12-30 15:49:32.803`、`deleted_at IS NOT NULL=1`、`delete_token = id` 比较 `=1`；随后租户 `GET /api/assistant/sessions` 不再包含该 id。租户读取本通道会话详情 `GET /api/assistant/sessions/2138180671224254466` → `200`，2 条消息，助手消息 `fallbackMode=OFFLINE_SEARCH` 且最新 `feedback=DOWN`。
  - **5. 清理与零残留（1 PASS）**：
    - 最终轮创建的 5 个会话（2 个租户、2 个平台、1 个伪造头）均经 `DELETE /api/assistant/sessions/{id}` 返回 `200 code=0`，DB 5/5 `deleted_at` 非空且 `delete_token = id`；清理后租户端与平台端 `GET /api/assistant/sessions` 均返回 `[]`。加上前一轮及补充探针共 10 个会话（`user_id=900101` 6 行、`user_id=10001` 4 行）全部 `deleted_at IS NOT NULL` 且 `delete_token=id`，`SUM(deleted_at IS NULL)=0`（无活动会话）；A2 未创建 OAuth client/grant，无需清理。
- 发现缺陷与观察项（含定级）：
  - **High｜D1（真实产品缺陷，与 A3 D1、A4 D-A4-01 同根因）**：kit `AiException`（401/403/404/400）在真实应用被宿主 `GlobalExceptionHandler` 兜底为 HTTP `500` / `code=50000`「服务内部错误」，A2 断言 1.1/1.2 FAIL。额外探针（O-2）同样全部 500：非法 feedback（期望 400，`traceId=754ded6111c94680b863db338f074230`）、空问题（期望 400，空响应体）、不存在会话（期望 404，`traceId=5337a9957fa2409a9c4a29c3ad839d6f`）、软删除后详情（期望 404，`traceId=899337b23c7543d1a8111967715c4583`）、跨通道直读（期望 404，traceId 见上）。根因：`dms-app/src/main/java/com/ld/dms/app/web/GlobalExceptionHandler.java` 仅有 `@ExceptionHandler(Exception.class)` 且未映射 `AiException`；kit `AssistantExceptionHandler` 由 `AiAssistantAutoConfiguration#assistantExceptionHandler` 注册，但与宿主 advice 均无 `@Order`，宿主兜底抢先；`AssistantSecurityAndOfflineTest` 仅以 standalone MockMvc 注册 `AssistantExceptionHandler`，未覆盖双 advice 共存。影响：匿名/非法请求返回 500 而非 4xx、预期客户端错误记 ERROR 日志并出栈；**无鉴权绕过、无数据返回**。建议宿主显式映射 `AiException` 或提升 kit advice 优先级，并补真实应用上下文回归。
  - **Medium｜D2（真实产品缺陷）**：平台端（`DmsPrincipalResolver.resolvePlatform()` 设 `superScope=true`，`DmsPrincipalResolverTest` 断言该值）L0 回答绕过 audience 过滤，返回 TENANT 受众文档/路由/正文链接，A2 断言 3.3/3.4 FAIL。根因线索：kit `KnowledgeSearchService.routeVisible/audienceVisible` 对 `superScope` 直接放行全部 audience。平台超级管理员本身为最高权限角色，不构成越权数据读取，但违反 A2 清单第 3 项「返回平台受众知识与 `/platform/*` 路由」及 SECURITY/ADR 015 双通道受众隔离契约，且会向平台端展示租户端不可用链接。建议平台端不启用 `superScope` 仍保持 audience=`PLATFORM`，或 kit L0 路由/文档过滤不以 `superScope` 放开 audience。
  - **Observation｜E1（环境问题，非产品缺陷；与 A3 所报同因）**：A0 隔离环境 `dst_distributor.mobile_hash` 使用 demo 种子固定占位盐生成，主后端 `MOBILE_HMAC_SALT` 为随机值，演示分销商 T1 登录 `40101`（重复尝试后 `40102` 临时锁定），无法取得 `IamStpKit.DISTRIBUTOR` Token；需 A0 按后端盐重算 `dst_distributor.mobile_hash` 后补测 1.3。
  - **Observation｜O-1**：无效 Bearer token 的 `GET suggestions` / `POST chat/stream` 均 500，同 D1 路径。
  - **Observation｜O-3**：本任务 10 个会话均按 Spec 仅经 `DELETE /api/assistant/sessions/{id}` 清理，表现为软删除行（`deleted_at` 非空、`delete_token=id`）留在表中；无活动会话。若需物理零行残留由 A10 统一处理。
- 剩余未完成项：
  - A2 1.3 分销商 Token 通道拒绝：因 E1 环境盲索引盐不一致无法登录取得 Token，未测；待 A0 修复 `dst_distributor.mobile_hash` 与主后端 `MOBILE_HMAC_SALT` 一致性后，用真实分销商 Token 对 `GET /api/assistant/suggestions`、`POST /api/assistant/chat/stream` 补测（同时依赖 D1 修复才能得到 401/403 而非 500）。
  - D1（High）修复后复测 A2 1.1/1.2 及跨通道直读、软删除详情、非法参数等状态码契约。
  - D2（Medium）修复后复测平台端 `routes`/正文链接仅 `/platform/*`、平台以租户问题提问不返回 TENANT 文档/路由（A2 3.3/3.4）。
  - 除上述外，A2 大范围验收清单其余项均已执行；真实 LLM 外网 API、非 Chromium 浏览器、生产部署不在本子任务范围。

## 协调员补测记录（E1 环境修复后，2026-12-30 16:10）

- 环境修复：A0 三个后端 env 的 `MOBILE_HMAC_SALT` 改为 demo 种子占位盐后重启 `:18803`/`:18805`；演示分销商 T1 登录 `POST /api/distributor/v1/auth/login`（`DEMO_TENANT` + `DISTRIBUTOR_T1_MOBILE`）→ `200 code=0`，成功取得 `IamStpKit.DISTRIBUTOR` Token（长度 36）。
- 补测 A2 1.3（分销商 Token 调 `GET /api/assistant/suggestions?currentPath=/tenant/orders`、`POST /api/assistant/chat/stream`）：均实测 HTTP `500`、`code=50000`（chat/stream 空响应体），`main.log` 对应 traceId `76902c233cf541798713ada872f98988` / 堆栈为 `AiException: Unauthenticated principal`。即通道拒绝逻辑本身生效（分销商 Token 未被视为租户/平台身份），但对外状态码仍受 **D1（High）** 影响未变成 `401/403`；判定：E1 环境阻塞解除，1.3 在 D1 修复后复测状态码即可。
