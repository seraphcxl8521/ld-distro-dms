# T16：`dms-agent` L1 工具组 A（工作台 + 分销商，4 个）

## 任务元数据

- **任务编号**：T16（DAG 依赖展开层，优先级 P1）
- **前置依赖**：T02、T08、T09
- **关联 Issue**：Issue #24
- **预估完成时长**：5 分钟
- **难度评分**：3 / 4
- **委派智能体**：`claude`
- **工作树**：新开独立工作树 `../ld-distro-dms-ai-t16`
- **分支**：`ai/t16-agent-tools-a`（基于主分支最新 `HEAD` 切出）
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-integration.md](../2026-12-30-cxl-ai-copilot-kit-integration.md)

## 目标与参考

在 `dms-agent` 实现前 4 个 L1 只读 `AiTool`（工作台概览 + 分销商 3 工具），严格落实 `操作人当前 RBAC 权限 ∩ 授权业务域（resourceScopes.domains）` 双重裁剪、分页上限 `size <= 50` 与全链路 PII 脱敏。

参考：`../cxl-ai-copilot-kit/java/ai-runtime-core/.../tool/AiTool.java`、`PaginationGuard.java`、Issue #24 第 4.2 节。

## 精准改动清单

1. 在 `dms-agent/src/main/java/com/ld/dms/agent/tool/workbench/` 新增：
   - `DmsWorkbenchOverviewTool`（`dms_workbench_overview`）：按当前权限与授权域汇总待审分销商、处理中逆向单、结算挂起订单、欠款账户、待审提现、失败/滞留打款单计数（无权或未授权域的分项自动省略）。
2. 在 `dms-agent/src/main/java/com/ld/dms/agent/tool/distributor/` 新增（均要求 `distributor:read` 且 `domains` 含 `distributor`，`riskLevel = L1_READ`）：
   - `DmsSearchDistributorsTool`（`dms_search_distributors`，分页默认 20 上限 50，手机号脱敏）；
   - `DmsGetDistributorDetailTool`（`dms_get_distributor_detail`，含等级变更日志与移线历史，脱敏）；
   - `DmsGetDistributorTreeTool`（`dms_get_distributor_tree`，上级归因链与下级团队子树）。
3. 全部只调用 `T08`/`T09` 提供的只读 Facade，严禁跨模块引用 Mapper 或写库，物理级不包含任何 PII 解密字段。
4. 补充基础单元测试验证可见性裁剪（无权限或未勾选域不可见）、分页上限截断与基础查询返回结构。

## 禁止改动范围

- 严禁修改 `dms-agent/.../tool/order/**`、`tool/system/**`、`tool/commission/**`、`tool/settlement/**`、`store/**`、`security/**` 或任何业务模块。

## 基础范围自检与交付标准

- 运行 `mvn -B -ntp -pl dms-agent test` 全部通过。
- 在分支 `ai/t16-agent-tools-a` 提交改动并填写下方「已完成记录」。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新改动，提交已完成文件并将已完成清单与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Done
- 已完成改动：
  - 新增 `dms-agent/.../tool/workbench/DmsWorkbenchOverviewTool`（`dms_workbench_overview`）：按 `RBAC 权限 ∩ resourceScopes.domains` 逐域汇总待审分销商、处理中逆向单、结算挂起订单、欠款账户、待审提现、失败/滞留打款单计数，仅调用 `DistributorReadFacade`、`OrderQueryFacade`、`SettlementQueryFacade`，未授权域的分项自动省略且不调用对应 Facade。
  - 新增 `dms-agent/.../tool/distributor/`：`DistributorToolSupport`（权限与业务域双重校验、租户提取与参数解析）、`DmsSearchDistributorsTool`（默认 20、上限 50，超限 400）、`DmsGetDistributorDetailTool`（脱敏详情 + 等级变更日志 + 移线历史）、`DmsGetDistributorTreeTool`（上级归因链 + 下级子树），均要求 `distributor:read` 且 `domains` 含 `distributor`，`riskLevel = L1_READ`，输出统一经 `PiiSanitizer` 二次脱敏。
  - 新增单元测试 `DmsDistributorToolsTest`（6 例）与 `DmsWorkbenchOverviewToolTest`（3 例），覆盖可见性双重裁剪、无权调用拒绝、分页默认值与上限 400、脱敏输出与按域省略分项。
- 验证命令与结果：
  - 先刷新本地快照：`mvn -B -ntp -pl dms-common,dms-assistant,dms-tenant-iam,dms-distributor,dms-order,dms-commission,dms-settlement,dms-integration -am -DskipTests install` → BUILD SUCCESS。
  - `mvn -B -ntp -pl dms-agent test` → BUILD SUCCESS，Tests run: 45, Failures: 0, Errors: 0, Skipped: 0（含新增 9 例）。
  - 静态自检：新增 `tool/` 目录 0 处 `${...}` SQL 插值、0 处跨模块 `infrastructure`/`*Mapper` 引用；仅调用 T08/T09 只读 Facade，物理级无 PII 解密字段。
- 剩余未完成项：无（未改动禁止范围文件）。
