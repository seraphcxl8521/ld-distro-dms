# T18：`dms-agent` L1 工具组 C（分润 + 结算，5 个）

## 任务元数据

- **任务编号**：T18（DAG 依赖展开层，优先级 P1）
- **前置依赖**：T02、T09
- **关联 Issue**：Issue #24
- **预估完成时长**：5 分钟
- **难度评分**：3 / 4
- **委派智能体**：`claude`
- **工作树**：新开独立工作树 `../ld-distro-dms-ai-t18`
- **分支**：`ai/t18-agent-tools-c`（基于主分支最新 `HEAD` 切出）
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-integration.md](../2026-12-30-cxl-ai-copilot-kit-integration.md)

## 目标与参考

在 `dms-agent` 实现分润 3 个与结算 2 个共 5 个 L1 只读 `AiTool`，完整覆盖分润规则查询、纯内存分润试算、分润/冲正流水检索、结算账户四桶余额/欠款/止付排查及提现/打款失败排障（严禁写操作与收款明文暴露）。

参考：Issue #24 第 4.2 节、`dms-commission` / `dms-settlement` 只读 Facade。

## 精准改动清单

1. 在 `dms-agent/src/main/java/com/ld/dms/agent/tool/commission/` 新增（`domains` 须含 `commission`，`riskLevel = L1_READ`）：
   - `DmsListCommissionRulesTool`（`dms_list_commission_rules`，需 `commission:rule:read`，含 SKU/类目覆盖规则）；
   - `DmsSimulateCommissionTool`（`dms_simulate_commission`，需 `commission:rule:read`，直接复用纯内存试算服务模拟多级/极差分配，零副作用）；
   - `DmsSearchCommissionRecordsTool`（`dms_search_commission_records`，需 `commission:record:read`，分页 ≤ 50，支持正向分润与冲正流水）。
2. 在 `dms-agent/src/main/java/com/ld/dms/agent/tool/settlement/` 新增（`domains` 须含 `settlement`，需 `settlement:read`，`riskLevel = L1_READ`）：
   - `DmsSearchSettlementAccountsTool`（`dms_search_settlement_accounts`，四桶余额、待抵扣欠款、止付状态，金额口径清晰）；
   - `DmsSearchWithdrawalsAndPayoutsTool`（`dms_search_withdrawals_and_payouts`，提现审批状态与失败/滞留 `PAYING` 打款单，收款信息强制脱敏）。
3. 补充基础单元测试验证试算调用、权限/域裁剪、分页上限 50 与脱敏输出。

## 禁止改动范围

- 严禁修改 `dms-agent/.../tool/workbench/**`、`tool/distributor/**`、`tool/order/**`、`tool/system/**`、`store/**`、`security/**` 或业务模块。

## 基础范围自检与交付标准

- 运行 `mvn -B -ntp -pl dms-agent test` 全部通过。
- 在分支 `ai/t18-agent-tools-c` 提交改动并填写下方「已完成记录」。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新改动，提交已完成文件并将已完成清单与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Pending
- 已完成改动：
- 验证命令与结果：
- 剩余未完成项：
