# T09：业务只读 Facade 补齐 B（分润 + 结算 + 集成）

## 任务元数据

- **任务编号**：T09（DAG 零依赖基础层，优先级 P1）
- **前置依赖**：无
- **关联 Issue**：Issue #24
- **预估完成时长**：5 分钟
- **难度评分**：3 / 4
- **委派智能体**：`claude`
- **工作树**：新开独立工作树 `../ld-distro-dms-ai-t09`
- **分支**：`ai/t09-facades-comm-stl`（基于主分支最新 `HEAD` 切出）
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-integration.md](../2026-12-30-cxl-ai-copilot-kit-integration.md)

## 目标与参考

在 `dms-commission`、`dms-settlement` 与 `dms-integration` 的 `api/` 包下增量补齐只读查询与纯内存试算 Facade 方法，为下游 `T16`、`T17`、`T18` 的 L1 只读工具提供合规接口，严禁写路径与明文 PII/密钥暴露。

## 精准改动清单

1. 核对并扩展 `dms-commission` 只读 Facade（如 `CommissionQueryFacade`）：
   - 查询租户分润规则列表及 SKU/类目覆盖规则；
   - 暴露现有纯内存分润试算能力（不落库、不发事件）；
   - 分页检索正向分润明细与分润冲正流水（单页上限 ≤ 50）。
2. 核对并扩展 `dms-settlement` 只读 Facade（如 `SettlementAccountFacade` 或新增只读 Facade）：
   - 分页查询结算账户四桶余额、待抵扣欠款与止付状态；
   - 分页查询提现申请与打款执行单（聚焦待审批、失败 `PAY_FAILED`、滞留 `PAYING`，收款信息严格脱敏）；
   - 统计当前租户欠款账户数、待审批提现数、失败/滞留打款单数（供工作台概览工具复用）。
3. 核对并扩展 `dms-integration` 只读 Facade（如 `OpenCallbackFacade` 或新增只读 Facade）：
   - 分页查询开放回调失败日志摘要（严禁返回渠道密钥或签名原文）。
4. 补充基础单元测试验证只读查询、试算无副作用与脱敏字段返回。

## 禁止改动范围

- 严禁修改 `dms-distributor`、`dms-order`、`dms-tenant-iam`、`dms-app`、`V1__init_schema.sql` 或引入任何 `com.cxl.ai` 依赖。

## 基础范围自检与交付标准

- 运行 `mvn -B -ntp -pl dms-commission,dms-settlement,dms-integration test` 全部通过。
- 确认 0 `${...}` SQL 插值、0 跨模块引用。
- 在分支 `ai/t09-facades-comm-stl` 提交改动并填写下方「已完成记录」。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新改动，提交已完成文件并将已完成清单与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Pending
- 已完成改动：
- 验证命令与结果：
- 剩余未完成项：
