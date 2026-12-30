# T17：`dms-agent` L1 工具组 B（订单逆向 + 系统诊断，4 个）

## 任务元数据

- **任务编号**：T17（DAG 依赖展开层，优先级 P1）
- **前置依赖**：T02、T08、T09
- **关联 Issue**：Issue #24
- **预估完成时长**：5 分钟
- **难度评分**：3 / 4
- **委派智能体**：`claude`
- **工作树**：新开独立工作树 `../ld-distro-dms-ai-t17`
- **分支**：`ai/t17-agent-tools-b`（基于主分支最新 `HEAD` 切出）
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-integration.md](../2026-12-30-cxl-ai-copilot-kit-integration.md)

## 目标与参考

在 `dms-agent` 实现订单/逆向 3 个与系统诊断 1 个共 4 个 L1 只读 `AiTool`，支持订单与归因快照追踪、结算挂起（`PROCESSING` 逆向单）原因排查、租户业务配置查询、开放回调失败诊断与帮助知识包只读检索。

参考：`../cxl-ai-copilot-kit/java/ai-assistant-spring-boot-starter/.../KnowledgeSearchService.java`、Issue #24 第 4.2 节。

## 精准改动清单

1. 在 `dms-agent/src/main/java/com/ld/dms/agent/tool/order/` 新增（均要求 `order:read` 且 `domains` 含 `order`，`riskLevel = L1_READ`）：
   - `DmsSearchOrdersTool`（`dms_search_orders`，按状态/结算状态/时间窗/分销商分页检索，上限 50）；
   - `DmsGetOrderDetailTool`（`dms_get_order_detail`，返回订单行、固化归因快照与预计结算时间）；
   - `DmsSearchReverseOrdersTool`（`dms_search_reverse_orders`，检索逆向订单及关联原单，突出展示 `PROCESSING` 挂起阻塞项）。
2. 在 `dms-agent/src/main/java/com/ld/dms/agent/tool/system/` 新增（要求 `domains` 含 `system`，`riskLevel = L1_READ`）：
   - `DmsSearchSystemDiagnosticsTool`（`dms_search_system_diagnostics`）：支持按模式查询 ① 租户业务规则总配置（需 `tenant:setting:read`）、② 开放回调失败日志摘要（需 `tenant:setting:read`，严禁返回密钥/签名原文）、③ 帮助知识包只读检索（复用 `KnowledgeSearchService`，按 `TENANT` 受众过滤）。
3. 补充基础单元测试验证订单/逆向分页、权限与域交集裁剪、知识包检索与无密钥泄露。

## 禁止改动范围

- 严禁修改 `dms-agent/.../tool/workbench/**`、`tool/distributor/**`、`tool/commission/**`、`tool/settlement/**`、`store/**`、`security/**` 或业务模块。

## 基础范围自检与交付标准

- 运行 `mvn -B -ntp -pl dms-agent test` 全部通过。
- 在分支 `ai/t17-agent-tools-b` 提交改动并填写下方「已完成记录」。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新改动，提交已完成文件并将已完成清单与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Pending
- 已完成改动：
- 验证命令与结果：
- 剩余未完成项：
