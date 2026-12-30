# T20：权威文档与 ADR `015` 同步

## 任务元数据

- **任务编号**：T20（主工作树串行收口层）
- **前置依赖**：T19
- **关联 Issue**：Issue #24
- **预估完成时长**：5 分钟
- **难度评分**：2 / 4
- **委派智能体**：`pi`
- **工作树**：不开新工作树（主工作树 `/Volumes/Data_Mac/Workspace/orca/workspaces/ld-distro-dms/接入AI-copilot`）
- **分支**：`seraphcxl8521/接入AI-copilot`
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-integration.md](../2026-12-30-cxl-ai-copilot-kit-integration.md)

## 目标与参考

按 Issue #24 第八节与仓库资料维护约定，新增 ADR `015` 并同步全仓受影响的权威文档，确保架构、术语、安全、前端、运维与索引 100% 反映实际实现。

参考：Issue #24 第八节、`../ld-car-dealership-erp/docs/design-docs/016-cxl-ai-copilot-kit-integration.md`。

## 精准改动清单

1. 新建 `docs/design-docs/015-cxl-ai-copilot-kit-integration.md`（状态：`Accepted`）：记录背景与问题、约束、5 项核心决策（四块全量接入与 2 个薄适配模块、L0/L1 分层与通道边界、V1 压平 31 表 + MyBatis-Plus Store SPI、OAuth 2.1 + 5 域裁剪 + `token_version` 秒级熔断、阶段 1 本地/BuildKit 分发）、备选方案、影响与验证方式。
2. 更新 `docs/design-docs/index.md`：登记 `015-cxl-ai-copilot-kit-integration.md`。
3. 更新 `GLOSSARY.md`：写入已定稿的 4 条新术语（**应用内帮助助手**、**帮助知识包**、**外部智能体**、**委托授权**），不含实现细节。
4. 同步更新以下文档对应章节（避免大段复制，只写权威差异并链接 ADR `015`）：
   - `ARCHITECTURE.md`（8+2 → 10 模块结构、依赖边界与表归属）
   - `docs/SECURITY.md`（应用内助手双通道鉴权、外部 Agent OAuth 2.1 + `token_version` 熔断、PII 脱敏、`cmn_audit_log` `channel='agent'` 与 `ProductionSecurityValidator`）
   - `docs/FRONTEND.md`（`@cxl-ai/ai-assistant-core/vue` 接入、SSE 方式、`/oauth/consent` 与 `/tenant/profile/agent-grants`）
   - `docs/RELIABILITY.md`（Nginx 精确透传防劫持 `/oauth/consent`、BuildKit `cxl_kit` 与环境变量清单）
   - `AGENTS.md`（同步当前状态摘要与模块/表计数）

## 禁止改动范围

- 严禁修改任何源码文件与 `docs/QUALITY_SCORE.md`（留给 `T23`）。
- 文档中严禁出现真实密钥、Token 或敏感数据。

## 基础范围自检与交付标准

- 检查所有新增与修改文档的相对 Markdown 链接 0 死链，术语与 `GLOSSARY.md` 完全一致。
- 在主分支提交并填写下方「已完成记录」。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新改动，提交已完成文件并将已完成清单与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Pending
- 已完成改动：
- 验证命令与结果：
- 剩余未完成项：
