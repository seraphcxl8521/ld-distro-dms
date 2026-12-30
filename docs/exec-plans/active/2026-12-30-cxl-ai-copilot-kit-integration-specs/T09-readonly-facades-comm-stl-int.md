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

- 状态：Done
- 已完成改动：
  - `dms-commission`：扩展 `api/CommissionQueryFacade` 与 `application/query/CommissionQueryFacadeImpl`，新增 `listRules`、`listRuleOverrides`、`simulate`（复用纯内存试算，不落库不发事件）、`pageRecords`、`pageReversals`；全部按 `tenantId` 绑定 `TenantContext.runInTenant`，分页单页上限 50（超限或非法抛 400）。
  - `dms-settlement`：新增 `api/SettlementQueryFacade`、`api/SettlementOverviewStats` 与 `application/facade/SettlementQueryFacadeImpl`，提供账户四桶/提现/打款执行单分页查询（单页上限 50，提现仅返回 `payeeInfoMasked`）与概览计数 `getOverviewStats`（欠款账户数、待审批提现数、`PAY_FAILED` 与滞留 `PAYING` 打款单数）；`TenantSettlementQueryService` 抽出 `accountWrapper` 并新增只读 `countAccounts`。
  - `dms-integration`：新增 `api/IntegrationQueryFacade` 与 `application/callback/IntegrationQueryFacadeImpl`，`pageFailedCallbacks` 固定筛选 `FAILED` 回调日志并复用不含原文/结果摘要的 `CallbackLogItemView`（单页上限 50）。
  - 补充单元测试：`CommissionQueryFacadeImplTest`（7 例新增/更新）、`SettlementQueryFacadeImplTest`（6 例）、`IntegrationQueryFacadeImplTest`（2 例），覆盖租户上下文传递与恢复、试算委托无写库、分页上限校验、脱敏字段返回与视图不暴露密文/签名原文。
- 验证命令与结果：
  - `mvn -B -ntp -pl dms-commission,dms-settlement,dms-integration test` → BUILD SUCCESS；Tests run：dms-commission 204 / dms-settlement 125 / dms-integration 76，Failures 0、Errors 0、Skipped 0。
  - 静态自检：改动模块 `src/main` 仅命中既有 Spring `@Value("${dms.settlement.account-lock...}")`，0 处 MyBatis `${...}` SQL 插值；0 处 `com.cxl.ai` 依赖；改动文件跨模块引用 0（仅本模块 + `dms-common`）。
- 剩余未完成项：无（未触动禁止改动模块与 `V1__init_schema.sql`）。
