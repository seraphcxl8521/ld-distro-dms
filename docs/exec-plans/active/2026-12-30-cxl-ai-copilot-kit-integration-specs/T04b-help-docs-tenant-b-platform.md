# T04b：终端用户帮助手册 B（租户 2 篇 + 平台 2 篇）

## 任务元数据

- **任务编号**：T04b（DAG 零依赖基础层，优先级 P2）
- **前置依赖**：无
- **关联 Issue**：Issue #24
- **预估完成时长**：4 分钟
- **难度评分**：2 / 4
- **委派智能体**：`pi`
- **工作树**：新开独立工作树 `../ld-distro-dms-ai-t04b`
- **分支**：`ai/t04b-help-tenant-b-platform`（基于主分支最新 `HEAD` 切出）
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-integration.md](../2026-12-30-cxl-ai-copilot-kit-integration.md)

## 目标与参考

编写租户端后 2 篇与平台端 2 篇终端用户帮助手册，补全帮助知识包语料；术语严格对齐 `GLOSSARY.md`，严禁泄露研发内部表名、类名、SQL 或 `/api/` 路径。

参考：`GLOSSARY.md`、`docs/product-specs/core-business-flows.md`、`docs/SECURITY.md`。

## 精准改动清单

1. 在 `docs/help/tenant/` 新建 2 篇（frontmatter `audience: [TENANT]`）：
   - `docs/help/tenant/04-settlement-withdrawal-and-payout.md`：结算账户四桶余额、待抵扣欠款自动抵扣与禁止提现规则、账户止付、提现审批与驳回、打款执行单失败重试与滞留查单、人工核销适用场景。
   - `docs/help/tenant/05-system-export-and-audit.md`：租户业务规则总配置、外部渠道与开放回调失败排查、8 类业务单据受控导出规则（93 天窗口/行数上限/频次限流/仅脱敏）、操作日志检索与外部智能体委托授权及撤销说明。
2. 在 `docs/help/platform/` 新建 2 篇（frontmatter `audience: [PLATFORM]`）：
   - `docs/help/platform/01-tenant-governance.md`：租户开通、启用/停用影响（立即拦截业务与外部智能体）、租户基础配置调整、重置租户管理员密码与强制踢出全员。
   - `docs/help/platform/02-platform-admins.md`：平台超级管理员维护、登录安全与通道隔离说明。

## 禁止改动范围

- 严禁创建或修改 `docs/help/tenant/01~03-*`、`GLOSSARY.md`、`scripts/` 或任何代码文件。

## 基础范围自检与交付标准

- 扫描新增 4 篇文档确认无表名、无 `/api/` 路径、无真实密钥/敏感信息、无禁用同义词。
- 在分支 `ai/t04b-help-tenant-b-platform` 提交改动并填写下方「已完成记录」。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新改动，提交已完成文件并将已完成清单与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Pending
- 已完成改动：
- 验证命令与结果：
- 剩余未完成项：
