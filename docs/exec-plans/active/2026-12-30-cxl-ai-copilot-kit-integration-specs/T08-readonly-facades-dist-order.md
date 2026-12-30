# T08：业务只读 Facade 补齐 A（分销商 + 订单）

## 任务元数据

- **任务编号**：T08（DAG 零依赖基础层，优先级 P1）
- **前置依赖**：无
- **关联 Issue**：Issue #24
- **预估完成时长**：5 分钟
- **难度评分**：3 / 4
- **委派智能体**：`claude`
- **工作树**：新开独立工作树 `../ld-distro-dms-ai-t08`
- **分支**：`ai/t08-facades-dist-order`（基于主分支最新 `HEAD` 切出）
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-integration.md](../2026-12-30-cxl-ai-copilot-kit-integration.md)

## 目标与参考

在 `dms-distributor` 与 `dms-order` 的 `api/` 包下增量补齐只读查询 Facade 方法（严格只读、不改任何写路径、默认 PII 脱敏），为下游 `T16`、`T17` 的 L1 只读 `AiTool` 提供合规的跨模块只读数据源，避免 `dms-agent` 直查业务表或 Mapper。

## 精准改动清单

1. 核对并扩展 `dms-distributor` 只读 Facade（例如新增或扩展 `DistributorReadFacade` / 现有 `api/` Facade）：
   - 分页检索分销商（支持状态/等级/关键词，返回脱敏手机号，单页上限 ≤ 50）；
   - 查询单分销商详情、等级变更日志与移线历史（手机号脱敏，严禁暴露密文或明文）；
   - 查询指定分销商的上级归因链与直属/多级团队子树；
   - 统计当前租户待审核分销商数量（供工作台概览工具复用）。
2. 核对并扩展 `dms-order` 只读 Facade（如 `OrderQueryFacade`）：
   - 分页检索分销订单（状态、结算状态、时间范围、分销商）；
   - 查询单笔订单详情（含订单行、固化归因快照、预计结算时间）；
   - 分页检索逆向订单及关联原单（辅助排查 `PROCESSING` 结算挂起）；
   - 统计当前租户处理中逆向单数与结算挂起订单数。
3. 补充基础单元测试验证分页上限校验、租户隔离参数传递与脱敏字段返回。

## 禁止改动范围

- 严禁修改 `dms-commission`、`dms-settlement`、`dms-integration`、`dms-tenant-iam`、`dms-app`、`V1__init_schema.sql` 或引入任何 `com.cxl.ai` 依赖。
- 严禁新增任何写操作或明文 PII 解密方法。

## 基础范围自检与交付标准

- 运行 `mvn -B -ntp -pl dms-distributor,dms-order test` 全部通过。
- 确认 0 `${...}` SQL 插值、0 跨模块引用。
- 在分支 `ai/t08-facades-dist-order` 提交改动并填写下方「已完成记录」。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新改动，提交已完成文件并将已完成清单与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Pending
- 已完成改动：
- 验证命令与结果：
- 剩余未完成项：
