# A4：MCP `/mcp` & 薄 REST 协议 + L1 工具组 A（7 工具）

## 任务元数据

- **任务编号**：A4（阶段 1 并行，优先级 P0）
- **关联 Issue / PR**：Issue #24 / Draft PR #25
- **预估完成时长**：5 分钟
- **难度评分**：3 / 4
- **委派智能体**：`codex`
- **工作树**：主工作树（只读，不开新工作树）
- **目标实例**：主后端 `http://127.0.0.1:18803`（Redis DB 0）
- **专属凭据**：读取 `/private/tmp/dms-aiacc/creds.env` 中的 `A4` 专属租户运营账号（`acc_ai_a4`，归属 `DEMO_TENANT`）
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-acceptance.md](../2026-12-30-cxl-ai-copilot-kit-acceptance.md)

## 环境与防冲突禁令

- **只验不改源码、不提交 Git commit**；仅允许回写本 Spec 文件底部「已完成记录」。
- **绝对不动环境**：严禁启停进程或改演示基线数据；DCR 客户端带 `acc-a4-` 前缀，结束前撤销本任务授权。

## 大范围黑盒验收清单

1. **MCP Streamable HTTP 标准协议闭环**：
   - 无 Token 访问 `/mcp` 返回 `401`（带 `WWW-Authenticate` 指向 `/.well-known/oauth-protected-resource`）；
   - 为 `acc_ai_a4` 签发全 5 域 Agent Access Token，依次执行 `/mcp` JSON-RPC：`initialize`、`ping`、`tools/list`（校验可见 13 个 `L1_READ` 工具，0 写工具、0 `pii:decrypt`）；
   - 同步验证薄 REST 入口 `GET /api/agent/tools` 与 `POST /api/agent/tools/dms_workbench_overview` 返回结构一致。
2. **业务域裁剪与权限交集验证**：
   - 再签发 1 个仅勾选 `domains: ["distributor"]` 的受限 Token，校验 `/mcp` `tools/list` 隐藏 `order`/`commission`/`settlement` 工具，且强行 `tools/call` 调用 `dms_search_orders` 被拒绝。
3. **L1 工具组 A（7 个工具）真实演示数据黑盒验证**：
   - `dms_workbench_overview`：校验返回 `DEMO_TENANT` 真实聚合计数非空且结构合规；
   - `dms_search_distributors`：验证检索演示分销商，传 `pageSize=100` 被强制限制在 `<= 50`，手机号均为脱敏格式（如 `138****1234`），0 明文手机号；
   - `dms_get_distributor_detail`：验证返回详情、等级日志与移线日志且无明文 PII；
   - `dms_get_distributor_tree`：验证返回上下级团队树结构；
   - `dms_search_orders`：验证检索 `DEMO_TENANT` 480 单中的分页数据（`<= 50`）；
   - `dms_get_order_detail`：验证返回订单行、归因快照与预计结算时间；
   - `dms_search_reverse_orders`：验证检索逆向单及 `PROCESSING` 挂起信息。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新用例，将已完成断言、证据、发现缺陷与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Completed
- 断言统计（PASS / FAIL）：36 PASS / 4 FAIL（共 40 条断言；4 条 FAIL 同源于缺陷 D-A4-01，4xx 错误映射被 500 覆盖）
- 已完成检查与证据：
  - 环境与身份：`acc_ai_a4` 租户登录 `POST /api/tenant/v1/auth/login` 返回 `200 code=0`，Token 仅在内存中传递，未落入报告/脚本产物；`GET /.well-known/oauth-protected-resource` 返回 `200`，`resource=http://127.0.0.1:18804/mcp`、`scopes_supported=["dms:l1:read"]`。
  - 无 Token 拒绝：`POST /mcp`（`ping`）与 `GET /api/agent/tools` 均返回 `401`，`WWW-Authenticate: Bearer resource_metadata=".../.well-known/oauth-protected-resource"`，响应体 `error=invalid_token`。
  - DCR + PKCE 签发：`POST /oauth/register` 创建 `client_name=acc-a4-mcp-rest`、`client_id=dcr_2138178600924188673`（`201`，`agt_oauth_client.dcr_registered=1`，前缀 `acc-a4-`）；经 `GET /api/agent/oauth/consent-context`（`workspaceName=领克汽车示范4S店`、`scopes=[dms:l1:read]`、5 个业务域）+ `POST /oauth/authorize/decision` + `POST /oauth/token`（PKCE S256）签发全 5 域 Token：`token_type=Bearer`、`scope=dms:l1:read`、`expires_in=3600`、JWT `act=AGENT / aud=TENANT / tid=1 / sub=900103 / scopes=["dms:l1:read"] / domains=["distributor","order","commission","settlement","system"]`。
  - MCP 协议闭环：`POST /mcp` 依次 `initialize`（`200`，`protocolVersion=2025-03-26`、`serverInfo.name=ld-distro-dms`、`capabilities={"tools":{"listChanged":true}}`）、`notifications/initialized`（`202`）、`ping`（`200`、`result={}`）、`tools/list`（`200`，恰好 13 个工具，名称与清单完全一致）；13 个名称见 Spec 对应工具，无 `pii:decrypt`、无写工具。
  - 薄 REST 与 MCP 一致性：`GET /api/agent/tools` 返回 `200 code=0`、13 个工具且全部 `riskLevel=L1_READ`，名称集合与 MCP 完全一致；逐个比对 `title`、`description`、`inputSchema`（REST `inputSchemaJson` 反序列化后与 MCP `inputSchema` 深比较）0 处不一致；`POST /api/agent/tools/dms_workbench_overview` 返回 `200 code=0`，`data` 与 MCP `tools/call` 的 `ToolExecutionResult` 深比较完全一致（`identicalToMcp=true`）。
  - 工作台真实聚合（`dms_workbench_overview`）：返回 7 个键 `pendingDistributorCount=2, processingReverseOrderCount=2, settlementHoldOrderCount=2, arrearsAccountCount=0, pendingWithdrawCount=2, failedPayoutCount=3, stuckPayingPayoutCount=2`；与只读 MySQL 实测计数完全一致（`dst_distributor status='PENDING'=2`、`ord_reverse_order status='PROCESSING'=2`、`ord_distribution_order settlement_hold=1=2`、`stl_account arrears_amount>0=0`、`stl_withdrawal_request PENDING_REVIEW=2`、`stl_payout_order PAY_FAILED=3 / PAYING=2`）。
  - 业务域裁剪与权限交集：再签发仅 `resourceScopes.domains=["distributor"]` 的受限 Token；`/mcp tools/list` 仅返回 4 个工具（`dms_workbench_overview` + 3 个分销商工具），`order`/`commission`/`settlement`/`system` 共 9 个工具全部隐藏；`GET /api/agent/tools` 同样 4 个；受限 Token `tools/call dms_search_orders` 返回 HTTP `200` + JSON-RPC `result.isError=true` + `"Agent tool is not permitted: dms_search_orders"`（无数据返回）；受限 Token 调用 `dms_search_distributors` 仍成功（`total=20`、`items=5`）。
  - `dms_search_distributors`：`size=50` 返回 `total=20`、`items=20`、`pageNo=1`、`pageSize=50`，20 个 ID 与 DB `dst_distributor(tenant_id=1)` 完全一致；全部 `mobileMasked` 匹配 `^\d{3}\*{4}\d{4}$` 且逐条等于 DB `mobile_masked`（样例 `4004 -> 138****0004`、`4020 -> 138****0020`），响应字符串值 0 个明文 11 位手机号，不含未脱敏 `mobile/phone/idCard` 键。传 `pageSize=100` 被忽略、按默认 `pageSize=20` 返回（≤50）；传 `size=100` 返回 `isError=true` + `"size must not exceed 50"`（50 上限硬拒绝）。
  - `dms_get_distributor_detail(4004)`：返回详情 `distributor.id=4004`、`mobileMasked=138****0004`、`tierChangeLogs.length=1`、`reparentLogs.length=1`（与 DB `dst_tier_change_log`/`dst_reparent_log` 计数一致），0 明文手机号，响应中 PII 相关键仅 `mobileMasked`。
  - `dms_get_distributor_tree`：`4001` 返回 `attributionChain=[{distributorId:4001,level:0,...}]`、`subtree` 5 个节点 `[4004,4005,4006,4013,4015]`，等于 DB 中 `parent_id=4001` 且非 `TERMINATED` 的存活子节点；`4004` 返回上级链 `[4004 level 0, 4001 level 1]`、`subtree=[]`；全部节点手机号脱敏、0 明文。
  - `dms_search_orders`：`page=1,size=50` 返回 `total=480`（与 DB `ord_distribution_order tenant_id=1` 计数 480 一致）、`items=50`；`page=2,size=50` 返回 `items=50`，两页 0 重叠；`orderStatus` 全部属于 `PAID/SHIPPED/RECEIVED/SETTLED/CLOSED`；订单摘要不含 buyer 字段；0 明文手机号；`size=100` 返回 `isError=true` + `"size must not exceed 50"`。
  - `dms_get_order_detail(100014)`：返回 `order.orderId=100014`、`orderNo=DMO1-0014`、`expectedSettleAt=2026-09-12T18:08:00`（与 DB 一致）、`items.length=3`、`attributionSnapshot={snapshotId:500014,orderId:100014,directDistributorId:4006,chain.length:2}`、`reverseOrders.length=1`（与 DB 3 行/1 快照/1 逆向单一致）；0 buyer 字段、0 明文手机号。
  - `dms_search_reverse_orders`：全量 `total=24`（DB 24）、`processingCount=2`、`processingBlockers=[700021,700022]`（与 DB `status='PROCESSING'` ID 一致）、`blockingNote="当前页有 2 笔 PROCESSING 逆向单正在挂起原单结算，需跟进退款处理进度"`、所有 item 含 `orderNo/orderStatus/settlementHold/expectedSettleAt/status`；`status=PROCESSING` 过滤返回 `total=2`、`items=2`、`processingCount=2`、`settlementHold=[true,true]`。
  - 清理与撤销：运行期共签发 4 条 grant；通过 `POST /api/agent/grants/{id}/revoke`（精确 64 位 ID）全部 `200` 且 `status=REVOKED`；DB 核验 `agt_oauth_grant` 4/4 为 `REVOKED`、`active=0`；新 Token 撤销前 `ping 200`、撤销后 `ping 401 invalid_token`。DCR 客户端 `acc-a4-mcp-rest`（`dcr_registered=1`）保留（无删除 API，符合前缀约定）。未创建 assistant session。
  - 复现脚本与落盘证据（仅 /private/tmp，未写入仓库）：`/private/tmp/dms-aiacc/A4/run-a4.cjs` + `a4-result.json`、`cleanup-and-retest.cjs` + `a4-followup.json`、`tree-child-and-cleanup.cjs`。
- 发现缺陷与观察项（含定级）：
  - **D-A4-01（High｜真实产品缺陷）**：薄 REST Agent 端点抛出的 `AiException` 被 `dms-app` 的 `GlobalExceptionHandler`（`@ExceptionHandler(Exception.class)`，`dms-app/src/main/java/com/ld/dms/app/web/GlobalExceptionHandler.java`）兜底转换为 HTTP `500 {"code":50000,"message":"服务内部错误","traceId":"..."}` 并记录 ERROR 堆栈，而不是 kit `AgentGatewayExceptionHandler` 预期的 4xx（403/400/404）。复现：受限 Token `POST /api/agent/tools/dms_search_orders {}` → `500 code=50000`（预期 403，traceId `767a9c6734aa4c0abe619c06d15ea361`，main.log 记 `AiException: Agent tool is not permitted`）；全 5 域 Token `POST /api/agent/tools/dms_search_distributors {"size":100}` → `500 code=50000`（预期 400，traceId `114d6e9adcc643c688502f455e518fe9`）；`POST /api/agent/tools/dms_no_such_tool {}` → `500 code=50000`（预期 404，traceId `7284546234a44921be1a43d440b0f68c`）；`POST /api/agent/grants/1/revoke` → `500 code=50000`（预期 404，traceId `96cfa7703c194c9dad50675acd63f6c2`）。`/mcp` JSON-RPC 路径不受影响（`tools/call` 正确返回 `isError=true`），鉴权拒绝仍生效且响应不含数据/堆栈，非越权漏洞；但薄 REST 与授权管理的 4xx 契约失效，预期客户端错误被记为服务端 ERROR。建议宿主显式处理 `AiException` 或调整其与 kit 异常处理器的优先级（验收未改代码）。
  - **O-A4-01（Observation）**：`dms_search_distributors`/`dms_search_orders` 入参分页字段为 `size` 而非 `pageSize`；`pageSize=100` 被忽略并按默认 20 返回（仍 ≤50），`size=100` 则被硬拒绝（`"size must not exceed 50"`）而非静默 clamp。与 Spec「传 `pageSize=100` 被强制限制在 `<= 50`」表述不完全对齐，但分页 ≤50 目标达成。
  - **O-A4-02（Observation）**：`dms_get_distributor_tree(4001)` 的 `subtree` 不包含 DB 中 `status='TERMINATED'` 的子节点 4019；符合 `DistributorTreeService.selectLiveDescendants`（`status != TERMINATED`）既有产品口径，判定为预期行为，非缺陷。
  - **O-A4-03（Observation｜非 A4 断言范围，供 A5 参考）**：`AGENT_TOOL_*` 审计 detail 的 `grantId=` 为空（如 `clientId=dcr_... grantId= latencyMs=...`），而 `AGENT_GRANT_REVOKED` 的 `grantId` 正常；`DmsAiAuditSink` 支持 grantId，但 `AgentToolExecutionService.recordAudit` 未把 `agent.grantId()` 写入 metadata。未影响本任务断言。
- 剩余未完成项：无（A4 大范围清单全部执行完毕，授权已清理）。未测项：`AgentRateLimitException` 在薄 REST / `/mcp` 上的 `429 + Retry-After` 映射（属 A7 低限流实例范围；受 D-A4-01 同类异常处理路径影响，建议 A7 重点核对）；DCR 客户端物理删除无 API，按约定仅撤销授权。
