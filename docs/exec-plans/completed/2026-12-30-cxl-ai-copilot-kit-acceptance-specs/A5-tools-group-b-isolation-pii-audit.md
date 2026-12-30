# A5：L1 工具组 B（6 工具）、跨租户隔离、PII 脱敏与审计落库

## 任务元数据

- **任务编号**：A5（阶段 1 并行，优先级 P0）
- **关联 Issue / PR**：Issue #24 / Draft PR #25
- **预估完成时长**：5 分钟
- **难度评分**：3 / 4
- **委派智能体**：`codex`
- **工作树**：主工作树（只读，不开新工作树）
- **目标实例**：主后端 `http://127.0.0.1:18803`（Redis DB 0）+ 只读核验隔离 MySQL `127.0.0.1:18801`
- **专属凭据**：读取 `/private/tmp/dms-aiacc/creds.env` 中的 `acc_ai_a5`（归属 `DEMO_TENANT`）与 `acc_ai_a5_b`（归属 `DEMO_TENANT_B`）
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-acceptance.md](../2026-12-30-cxl-ai-copilot-kit-acceptance.md)

## 环境与防冲突禁令

- **只验不改源码、不提交 Git commit**；仅允许回写本 Spec 文件底部「已完成记录」。
- **绝对不动环境**：严禁启停进程或修改演示数据；DCR 客户端带 `acc-a5-` 前缀，结束前撤销本任务授权。

## 大范围黑盒验收清单

1. **L1 工具组 B（6 个工具）真实演示数据黑盒验证**：
   - `dms_list_commission_rules`：返回 `DEMO_TENANT` 生效规则与 SKU/类目覆盖；
   - `dms_simulate_commission`：调用纯内存试算接口返回多级/极差试算明细，且核验真实数据库 `cms_commission_record` 行数无新增（零副作用）；
   - `dms_search_commission_records`：验证分页检索正向分润与冲正流水（上限 50）；
   - `dms_search_settlement_accounts`：验证返回四桶余额、待抵扣欠款与止付状态；
   - `dms_search_withdrawals_and_payouts`：验证返回提现审批与打款失败/滞留单，且**收款账号信息 100% 脱敏（0 明文银行卡/支付宝/手机号）**；
   - `dms_search_system_diagnostics`：分别验证租户业务配置、开放回调日志摘要（**0 明文渠道密钥/签名原文**）与帮助知识包只读检索。
2. **严格跨租户隔离（`DEMO_TENANT` vs `DEMO_TENANT_B`）**：
   - 用 `acc_ai_a5_b`（租户 B）查出一笔租户 B 订单号与分销商 ID；
   - 用 `acc_ai_a5`（租户 A）的 Agent Token 传入租户 B 的订单号/分销商 ID，同时伪造请求头 `X-Tenant-Id: 2`，验证所有工具均返回未找到/空列表，**零串读租户 B 任何记录**。
3. **`cmn_audit_log`（`channel='agent'`）审计闭环**：
   - 核验真实 MySQL `cmn_audit_log` 写入 `channel='agent'`、`tenant_id=DEMO_TENANT`、`operator_id=acc_ai_a5.id`、`action=AGENT_TOOL_*` 记录，`detail` 0 明文 PII/Token/密钥；
   - 调用 `GET /api/tenant/v1/audit-logs?channel=agent`（以 `acc_ai_a5` 身份）验证可精准查回上述工具调用记录，且不含租户 B 审计记录。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新用例，将已完成断言、证据、发现缺陷与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Completed
- 断言统计（PASS / FAIL）：30 PASS / 4 FAIL（共 34 项；4 FAIL 均由同一 kit 异常未映射缺陷导致，安全隔离、PII 脱敏与审计断言均 PASS）
- 已完成检查与证据：
  - L1 工具组 B 正例（`POST /api/agent/tools/{tool}`，`acc_ai_a5` 全 5 域 Agent Token + 只读 MySQL `db-query.sh`）：
    - `dms_list_commission_rules`：HTTP 200，`code=0`，`total=3`，ruleIds `[2001,2002,2003]`，生效 `[2001,2002]`，无租户 B 规则 `2011`；rule 2001 的 3 条覆盖 `2101/2102/2103`（SKU `T1-SKU-ACC-002` participate=true、SKU `T1-SKU-SVC-003` false、CATEGORY `T1-CAT-SVC` true）与 `cms_rule_item_override` 一致，levelRates `{"1":500,"2":200}`。
    - `dms_simulate_commission`：rule 2001 + `commissionableAmountCents=1000000` + chain 4001/4002 → 2 条明细（DIRECT 4001 depth1 500bps 50000 分；INDIRECT 4002 depth2 200bps 20000 分），`totalCommissionCents=70000`；**零副作用**：`cms_commission_record` 1223→1223、`cms_commission_reversal` 45→45。
    - `dms_search_commission_records`：`RECORD` total=1223（DB 1223），`size=50` 返回 50 条，样本 `800677 / order 100270 / 493600 分 / PENDING` 与 DB 一致；page 2 与 page 1 0 重叠；`REVERSAL` total=45（DB 45），样本 `1000035 / reverse 700016 / 3582 分` 与 DB 一致；`size=100` 被拒绝且不返回超过 50 条（状态码问题见缺陷）。
    - `dms_search_settlement_accounts`：total=16（DB 16）；account `1200001/4001` frozen 23619017、withdrawable 34768136、pending 3633100、arrears 0、status NORMAL，与 DB 一致；`status=FROZEN` total=2 `[1200013,1200014]`；`hasArrears=true` total=0（与 DB 无欠款账户一致）。
    - `dms_search_withdrawals_and_payouts`：`WITHDRAWAL` total=12，状态分布 `PENDING_REVIEW 2 / APPROVED 1 / REJECTED 2 / PAYING 2 / PAID 3 / PAY_FAILED 1 / TERMINATED 1` 与 DB 一致，overview `pendingWithdrawCount=2 / failedPayoutCount=3 / stuckPayingPayoutCount=2`；`PAYOUT` total=8（`PAID 3 / PAY_FAILED 3 / PAYING 2`），`status=PAY_FAILED` 3 条均带 failCode/failMessage（如 `BANK_REJECTED`），`status=PAYING` 2 条均带 `nextQueryAt`；提现/打款响应扫描手机号/银行卡/邮箱/身份证 0 命中、无 `payeeInfoEncrypted` 等明文字段、无 DB 加密值泄漏，12 条 `payeeInfoMasked` 与 DB 逐条一致（覆盖 WECHAT/ALIPAY/BANK）。
    - `dms_search_system_diagnostics`：`tenant_settings` 与 `tnt_tenant_setting` id=1001 全字段一致（tenantId 1、autoApproveDistributor false、selfPurchaseCommission false、settlementWindowDays 7、maxCommissionDepth 2、withdrawMinAmount 1000、withdrawFeeRateBps 0、withdrawAutoApproveLimit 0）；`failed_callbacks` total=2（`evt-t1-0009/0010`），仅 8 个摘要字段，响应不含 payload 原文（如 `DMO1-9009/EXT-T1-9009`）、不含 `int_channel_config` 的 app_key/secret_encrypted、无 signature/secret 字段；`help_docs` query=订单 limit=3 → `searchMode=BM25`，hits=3、routes=3（首条“分销订单、售后期与逆向订单操作手册” score 8.08）。
  - 严格跨租户隔离（`acc_ai_a5_b` 查出 tenant B 订单 `200420 / DMO2-0420 / distributorId 4109` 与分销商 `4129 / T2-D0029`，DB 复核 tenant_id=2）：
    - `acc_ai_a5` Agent Token 加伪造请求头 `X-Tenant-Id: 2` 共 23 次调用：按 B 条件检索全部为空（`search_orders(4109)` total 0、`search_reverse_orders(200011)` 0、`search_distributors(T2-D)` 0、commission records 按 orderId/beneficiaryDistributorId/reversalOrder 均 0、accounts(4109) 0、withdrawals(4109) 0、payouts(1510001) 0）；全量列表仍仅租户 A（orders 480、distributors 20 且 id 4001–4020、rules 2001–2003、accounts 16、withdrawals 12 全为 WD1-*、payouts 8 全为 PO1-*）；diagnostics `tenantId=1`、callbacks 仅 `evt-t1-0009/0010`、workbench 计数 `2/2/2/0/2/3/2` 与 tenant 1 DB 一致。
    - 全部 23 个隔离响应扫描租户 B 标识（`DMO2-0420/T2-D/WD2-/PO2-/T2三级分润/evt-t2-/1210001` 等）**0 命中，0 串读**。
    - 4 个越权/非法请求（`dms_get_order_detail(200420)`、`dms_get_distributor_detail(4109)`、`dms_get_distributor_tree(4109)`、`dms_simulate_commission(ruleId=2011)`）均返回 HTTP 500 `{"code":50000,"message":"服务内部错误"}` 而非未找到/4xx；服务端日志实为 `AiException: 订单不存在 / 分销商不存在 / 分润规则不存在`，响应体无 B 数据（判定 FAIL，见缺陷）。
    - 对照：`acc_ai_a5_b` Agent Token 调 `dms_workbench_overview` 返回 tenant 2 计数（pendingDistributor 3、processingReverseOrder 3、pendingWithdraw 2、failedPayout 3、stuckPaying 2），与 tenant 2 DB 一致，证明基准有效。
  - `cmn_audit_log`（`channel='agent'`）审计闭环：
    - 真实 MySQL：`channel='agent' AND tenant_id=1 AND operator_id=900104 AND action LIKE 'AGENT_TOOL_%'` 共 122 行（3 轮合计），覆盖全部 6 个 B 工具 + workbench 共 13 个 action（`missing_actions=[]`），`target_type='AGENT_TOOL'`，`result` 为 `SUCCESS/FAIL`，`detail` 含 `clientId=dcr_2138177830401183746`/latency/args，扫描手机号/银行卡/邮箱/身份证/JWT/渠道密钥 **0 命中**。
    - `GET /api/tenant/v1/audit-logs?channel=agent&operatorId=900104`（Bearer `acc_ai_a5`）→ HTTP 200 `code=0`，total=122，全部 `channel=agent`、`operatorId=900104`，不含租户 B 审计 id/operatorId；显式传 tenant B `operatorId=900108` 时 total=0。
    - 租户 B 对照：B Agent 调用生成 `tenant_id=2 / operator_id=900108` 的 `channel='agent'` 审计 3 行，A 的接口响应不含这些记录。
  - 清理与收尾：
    - 通过 `POST /api/agent/grants/{id}/revoke` 撤销本任务 A/B 两个 grant（`2138177830707367938`、`2138178497400377345`），DB `agt_oauth_grant.status='REVOKED'` 且 `revoked_at` 非空；撤销后 Agent Token 调 `/api/agent/tools` 返回 HTTP 401 `invalid_token`。
    - 本任务未创建 assistant session（`ai_assistant_session` 中 user_id=900104 为 0 行）。OAuth DCR 客户端 `dcr_2138177830401183746`（client_name=`acc-a5-tools-b`）无文档化删除 API，客户端登记行保留，但已无有效 grant 残留。
- 发现缺陷与观察项（含定级）：
  - **Defect 1（High，跨切面错误映射）**：kit `AiException` / `AgentRateLimitException` 未按 kit `AgentGatewayExceptionHandler` 映射，被应用 `GlobalExceptionHandler` 的 `Exception` 兜底吞成 HTTP 500 `{"code":50000,"message":"服务内部错误"}`。证据：`/private/tmp/dms-aiacc/logs/main.log` 可见 `AiException: size must not exceed 50`、`订单不存在`、`分销商不存在`、`分润规则不存在` 以及 `AgentRateLimitException: Agent tool per-minute rate limit exceeded; retry after 41 seconds` 均由 `GlobalExceptionHandler.handleException` 记录。复现：① `POST /api/agent/tools/dms_search_commission_records` body `{"recordType":"RECORD","size":100}` → HTTP 500（应 4xx）；② 带 `X-Tenant-Id: 2` 调 `dms_get_order_detail {"orderId":200420}` / `dms_get_distributor_detail {"distributorId":4109}` / `dms_get_distributor_tree {"distributorId":4109}` / `dms_simulate_commission {"ruleId":2011,...}` → 均 HTTP 500（应 404/未找到，且 0 数据泄漏）；③ 首轮快速超 30/min 触发限流时返回 HTTP 500 而非 `429 + Retry-After`（建议 A7 专项一并复验）。A5 的 4 项 FAIL 断言均由此单点根因导致，安全隔离、PII 与审计未受影响。
  - **Observation 1（Low）**：`cmn_audit_log.detail` 中 `grantId=` 为空（当前只写 clientId/latencyMs/result/args），不影响 A5 断言，但审计无法从 detail 直接关联 OAuth grantId。
  - **Observation 2（Info）**：演示基线 `stl_account.arrears_amount` 全为 0（tenant 1 16 账户均无欠款），待抵扣欠款仅验证字段返回与 `hasArrears=true → 0` 与 DB 一致，未观察到非零欠款样本。
  - **Observation 3（Info）**：`dms_search_commission_records` 对 `size=100` 采用拒绝（`size must not exceed 50`）而非钳制到 50；上限 50 生效，但状态码受 Defect 1 影响为 500。
- 剩余未完成项：
  - A5 黑盒清单无剩余未执行项；Defect 1 修复后需定向复测 A5 的 4 项错误状态断言（并建议 A7 复测 `429 + Retry-After`）。DCR 客户端 `dcr_2138177830401183746`（`acc-a5-tools-b`）无文档化删除 API，客户端登记行由协调者按环境销毁流程统一清理。
