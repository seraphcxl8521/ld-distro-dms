# R4：MCP `/mcp` & 薄 REST 越权/超限语义状态码、5 业务域代表工具、跨租户/PII/审计回归

## 任务元数据

- **任务编号**：R4（阶段 1 并行，优先级 P0）
- **关联 Issue / PR**：Issue #24 / Draft PR #25
- **对应闭环缺陷 / 回归范围**：**High D1**（REST 工具越权/缺权限/未授权域/超上限参数返回 4xx 而非 500）+ MCP `/mcp` & 薄 REST 5 大业务域代表工具、跨租户隔离、PII 脱敏与 `cmn_audit_log`（`channel='agent'`）大范围回归
- **预估完成时长**：5 分钟
- **难度评分**：3 / 4
- **委派智能体**：`codex`
- **工作树**：主工作树（只读，不开新工作树）
- **目标实例**：主后端 `http://127.0.0.1:18803`（Redis DB 0）+ 只读核验隔离 MySQL `127.0.0.1:18801`
- **专属凭据**：读取 `/private/tmp/dms-airetest/creds.env` 中的 `R4` 专属租户 1 全权运营账号（`retest_r4_t1`）、租户 2 运营账号（`retest_r4_t2`）与低权限运营账号（`retest_r4_low`）
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-retest-acceptance.md](../2026-12-30-cxl-ai-copilot-kit-retest-acceptance.md)

## 环境与防冲突禁令

- **只验不改源码、不提交 Git commit**；仅允许回写本 Spec 文件底部「已完成记录」。
- **绝对不动环境**：严禁 `docker`、`kill`/`pkill`、启停服务、修改基线业务数据；DCR 客户端使用唯一前缀 `retest-r4-*`，测试结束后撤销本任务所有 grant。

## 大范围黑盒复验清单

1. **High D1 闭环：薄 REST `/api/agent/tools` 异常语义状态码（0 处 500）**：
   - 无 Token / 非法 Token 调 `GET /api/agent/tools` 与 `POST /api/agent/tools/{name}` → 返回 `401`（非空 JSON），绝非 `500`；
   - 仅勾选 `order` 业务域的 Token 调用未授权域工具（如 `list_distributors` / `list_withdrawals`）→ 返回 `403`（非空 JSON），绝非 `500`；
   - 低权限账号（`retest_r4_low`）授权后调用超出其 RBAC 权限的工具 → 返回 `403`（非空 JSON），绝非 `500`；
   - 传入超上限参数（如 `pageSize > 100` / 非法时间区间）或不存在工具名 → 返回语义 `400` / `404`（非空 JSON），绝非 `500`。
2. **MCP `/mcp` & 薄 REST 5 大业务域代表工具真数据回归**：
   - 使用全 5 域授权的 `retest_r4_t1` Token，通过 `POST /mcp`（`initialize`、`tools/list`、`tools/call`）与 `POST /api/agent/tools/{name}` 抽检覆盖全部 5 大业务域的代表只读工具（`distributor`、`order`、`commission`、`settlement`、`system` 各至少 1–2 个，验证 `tools/list` 13 个工具完整可见且业务域子集授权时按域裁剪）；
   - 验证返回数据与 `DEMO_TENANT` 演示种子一致，且所有工具均只读无写副作用。
3. **跨租户隔离、PII 脱敏与审计落库回归**：
   - 使用 `retest_r4_t1`（租户 1）Token 伪造 `X-Tenant-Id: 2` 或按租户 2 业务单号查询 → 0 条租户 2 数据泄漏；使用 `retest_r4_t2`（租户 2）Token 对照确认严格归属租户 2；
   - 检查分销商列表/详情、订单、提现工具输出中手机号/证件/银行卡号全部脱敏，0 明文 PII；
   - 查询隔离库 `cmn_audit_log`，确认本次工具调用按 `channel='agent'` 落库（含 `tenant_id`、`operator_id`、`action`、结果码与 `trace_id`）。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新用例，将已完成断言、HTTP/DB 证据、发现缺陷与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Completed
- 断言统计（PASS / FAIL）：108 PASS / 0 FAIL（12 组：SETUP 13、D1 22、MCP 6、ORDER 4、LOW 2、TOOL 18、REST 5、ISO 19、PII 4、AUD 10、CLEAN 4、RO 1）。首轮试跑 106 PASS / 2 FAIL 均为本任务脚本断言问题（mobileMasked 数组顺序敏感、审计动作阈值误写 15 而实际为 14），修正断言后重跑 108/108，非产品缺陷。
- 已完成检查与证据：
  - 环境与身份（`POST /api/tenant/v1/auth/login`、`/oauth/register`、`/api/agent/oauth/consent-context`、`/oauth/authorize/decision`、`/oauth/token`）：`retest_r4_t1` / `retest_r4_t2` / `retest_r4_low` 登录均 `200 code=0`；DCR 注册 7 个 `retest-r4-*` 客户端均 `201` + `dcr_*`；`consent-context` 租户 1/2 工作区名正确且均为 5 域，低权限账号仅返回 `["distributor"]`，越权申请 `["order"]` 被 `403 code=40300` 拒绝且未签发 code；签发 7 个 Agent Token 均 `Bearer / scope=dms:l1:read / expires_in=3600`，JWT claims 校验 `act=AGENT / aud=TENANT / tid=1|2 / sub=920103|920104|920105` 与授权域一致；7 个 `GET /api/agent/grants` 的 `id` 均为 18–19 位 JSON 字符串（`SETUP-13`）。
  - High D1 语义状态码（0 处 500；`D1-01`–`D1-22`）：无 Token / 非法 Token 调 `GET /api/agent/tools`、`POST /api/agent/tools/{name}`、`POST /mcp` 均 `401` + 非空 JSON（REST `WWW-Authenticate` 含 `resource_metadata=`）；仅 `order` 域 Token 调 `dms_search_distributors` / `dms_search_withdrawals_and_payouts` 均 `403 code=40300`；低权限账号 `retest_r4_low`（仅 `distributor:read`）调 `dms_search_orders` / `dms_search_settlement_accounts` 均 `403 code=40300`，调允许的 `dms_search_distributors` 为 `200 total=20`；`size=100`（分润/分销商）`400 code=40000 "size must not exceed 50"`，非法时间区间 `400 code=40000 "时间范围非法：from 必须早于 to"`，非法 `status`/`recordType` 均 `400`，不存在工具 `POST /api/agent/tools/dms_no_such_tool` `404 code=40400 "Agent tool not found: dms_no_such_tool"`；同场景经 `/mcp` 调用返回 `200` JSON-RPC `result.isError=true`；按本任务 trace 前缀检索 `/private/tmp/dms-airetest/logs/main.log` 共 66 行且 `ERROR|Unhandled exception|服务内部错误` 0 命中。
  - MCP `/mcp` 与薄 REST 5 业务域真数据（`MCP-01`–`06`、`ORDER-01`–`04`、`LOW-01`–`02`、`TOOL-01`–`18`、`REST-01-*`）：`initialize` 协商 `protocolVersion=2025-03-26`、`serverInfo.name=ld-distro-dms`、`capabilities.tools` 存在；`notifications/initialized` `202`；`ping` `200 result={}`；全 5 域 `tools/list` 与 `GET /api/agent/tools` 均恰好 13 个工具且全部 `riskLevel=L1_READ`，title/description/inputSchema 逐项深比较 0 差异；`order` 域 Token 两入口均仅可见 `dms_search_orders / dms_get_order_detail / dms_search_reverse_orders / dms_workbench_overview` 4 个工具，低权限账号仅可见 3 个分销商工具 + `dms_workbench_overview`，越域/越权 `tools/call` 返回 `isError=true` 且 0 数据。13 类工具真实数据与只读 MySQL 逐项对账：`dms_workbench_overview` `2/2/2/0/2/3/2`；分销商 `total=20`（ID 4001–4020，mobileMasked 逐 ID 等于 DB `mobile_masked`），详情 4004 `tierChangeLogs=1/reparentLogs=1`，团队树 4001 存活子树 `[4004,4005,4006,4013,4015]`；订单 `total=480`/`pageSize=50`/50 条无 buyer 字段，订单 100014 `DMO1-0014/expectedSettleAt=2026-09-12T18:08:00/items=3/snapshot=500014,dist=4006,chainLen=2/reverse=1`，逆向单 `PROCESSING total=2 [700021,700022]`；分润规则 `total=3 [2001,2002,2003]`，分润明细 `RECORD total=1223` 与 `REVERSAL total=45`，试算 rule 2001 `totalCommissionCents=70000`（4001:50000 / 4002:20000）；结算账户 `total=16`，提现 `WITHDRAWAL total=12`、打款 `PAYOUT total=8`，overview `pending=2/failed=3/stuckPaying=2`；系统诊断 `tenant_settings` 与 `tnt_tenant_setting` 全字段一致、`failed_callbacks total=2` 且无 `secret/signature/payload` 键、`help_docs` `searchMode=BM25 hits=3` 且路由仅 `/tenant/*`；5 域代表工具 REST 与 MCP 返回 `data` 深比较全部一致（`identical=true`）；16 张业务表在全部工具调用前后 `tenant_id IN (1,2)` 行数完全不变（`RO-01`，含 `cms_commission_record` 1223 零新增）。
  - 跨租户隔离（`ISO-01`–`ISO-19`）：`retest_r4_t1` Token 加伪造 `X-Tenant-Id: 2` 调分销商列表仍 `total=20`（4001–4020）、订单仍 `total=480`（`DMO1-*`），`get_order_detail(200001)`（REST `404 code=40400 "订单不存在"`、MCP `isError=true`）、`get_distributor_detail/tree(4101)`（`404`）、`simulate_commission(2011)`（`404`），按租户 2 分销商 ID 查询订单/分润/提现/关键字 `T2-D` 均 `total=0`；80+ t1 输出/响应扫描 `DMO2- / T2-D / WD2- / PO2- / 41xx id` 0 命中。对照 `retest_r4_t2` Token：`search_orders total=560` 全 `DMO2-*`、`search_distributors total=29`（4101–4129）、订单 200001 `DMO2-0001`、工作台租户 2 计数 `3/3/3/0/2/3/2` 与 DB 一致；t2 查租户 1 订单 100014 `404 code=40400`、按 4001 查订单 `total=0`。
  - PII 脱敏（`PII-01`–`PII-04`）：42 个成功工具响应载荷扫描中国大陆手机号/身份证/JWT 正则 0 命中，代表性输出无未脱敏 `mobile/phone/idCard/bankCard/accountNo/payeeInfo/payeeInfoEncrypted` 键；提现 1500001 `payeeInfoMasked="o_de****0001 (*娜)"` 与 DB 逐值一致且无 `payeeInfoEncrypted`；注入手机号查询 `help_docs query="提现 13800138000"` 响应输出与 `cmn_audit_log.detail` 均被脱敏为 `138****8000`，0 处 `13800138000`。
  - 审计落库与查询（`AUD-01`–`AUD-10`）：按本任务唯一 trace 前缀对账 `cmn_audit_log` `channel='agent'` 59 条工具调用全部命中（期望 59/实际 59），每条 `tenant_id / operator_id / action / result / trace_id` 精确匹配且 `detail` 含 `clientId=dcr_*`、`args=`、`result=SUCCESS|FAIL`；覆盖 13 个工具 `AGENT_TOOL_*` + `AGENT_TOOL_DMS_NO_SUCH_TOOL` 共 14 个 action，同时存在 `SUCCESS` 与 `FAIL`（21 条失败调用均为 `result='FAIL'`）；伪造 `X-Tenant-Id: 2` 的 11 次调用审计 `tenant_id` 仍全部为 1；t2 调用审计 `tenant_id=2 / operator_id=920104`；57 条工具调用 `detail` 无明文 PII/JWT/Token，7 条 `AGENT_GRANT_REVOKED` 均 `target_type=OAUTH_GRANT`、`target_id` 为精确 19 位 grant id、`result=SUCCESS`。租户审计 API（`/api/tenant/v1/audit-logs?channel=agent`）：t1 查 operator 920103 返回 `200 total=103` 且包含本任务 trace，查 operator 920104 `total=0`；t2 查 operator 920104 返回 `200 total=13` 且仅含租户 2 记录。
  - 清理与收尾：本任务 7 个 grant 经所属账号 `POST /api/agent/grants/{id}/revoke` 全部 `200` 且 `data.status=REVOKED`，旧 Agent Token 调 `/mcp ping` 全部立即 `401`；DB 核验本次 7 个 grant 全部 `REVOKED`、`revoked_at` 均非空（含首轮试跑 7 个，共 14 个 `retest-r4-*` 客户端 grant 全部 `REVOKED`、0 ACTIVE）；`ai_assistant_session` 中 user_id 920103/920104/920105 0 行（本任务未创建助手会话）。DCR 客户端 `retest-r4-*` 无文档化删除 API，仅撤销全部 grant，客户端登记行按前缀约定保留待 R9 环境销毁。复验脚本与落盘证据（仅 `/private/tmp`，未改源码/配置/测试）：`/private/tmp/dms-airetest/R4/run-r4.cjs`、`/private/tmp/dms-airetest/R4/r4-result.json`、`/private/tmp/dms-airetest/R4/r4-run.log`（首轮）、`/private/tmp/dms-airetest/R4/r4-run2.log`（终轮 108/108）。
- 发现缺陷与观察项（含定级）：
  - **无 Blocker / High / Medium 真实产品缺陷**：High D1 在本任务覆盖的薄 REST `/api/agent/tools` 与 `/mcp` 全场景均按语义返回 `401/403/400/404` 或 JSON-RPC `isError=true`，0 处 500。
  - **O-R4-01（Observation｜Info）**：分页入参实际字段为 `size` 而非 `pageSize`；传 `pageSize=100` 被忽略并返回 `200 pageSize=20 total=20`（≤50，无 500），传 `size=100` 则明确 `400 "size must not exceed 50"` 拒绝而非静默钳制；与首轮 O-A4-01 口径一致，不影响权限与分页上限目标。
  - **O-R4-02（Observation｜Low，沿袭首轮）**：`AGENT_TOOL_*` 审计 `detail` 中 `grantId=` 仍为空（如 `clientId=dcr_... grantId= latencyMs=3 ...`），`tenant_id/operator_id/action/result/trace_id/clientId` 均正常；不影响本任务审计断言，后续可考虑在 kit 审计 metadata 中带入 `agent.grantId()`。
  - **O-R4-03（Observation｜Info）**：DCR 客户端无删除 API，仅可撤销 grant；本任务按 `retest-r4-*` 前缀登记，全部 grant 已撤销，客户端行由 R9 环境销毁统一清理。
- 剩余未完成项：无（R4 大范围复验清单全部执行并留证）。未测/非目标：13 工具全部次要参数的笛卡尔积穷举、真实生产机部署与跨浏览器专项不在本任务范围；本任务未创建任何 assistant session，无会话清理项。
