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

- 状态：Done
- 已完成改动：
  - 新增 `docs/design-docs/015-cxl-ai-copilot-kit-integration.md`（状态 `Accepted`，2026-12-30）：记录背景与问题、约束、5 项核心决策（四块全量接入与 `dms-assistant`/`dms-agent` 两个薄适配模块、L0/L1 分层与双通道/租户运营账号通道边界、`V1__init_schema.sql` 压平 31 表 + MyBatis-Plus Store SPI、OAuth 2.1 + 5 域裁剪 + `token_version` 秒级熔断、阶段 1 本地/BuildKit `cxl_kit` 分发）、备选方案与影响/验证方式。
  - 更新 `docs/design-docs/index.md`：登记 `015-cxl-ai-copilot-kit-integration.md`（`Accepted`，2026-12-30）。
  - 更新 `GLOSSARY.md`：新增「应用内帮助助手与外部智能体（Assistant & External Agent）」上下文及已定稿 4 条术语：**应用内帮助助手（In-App Help Assistant）**、**帮助知识包（Knowledge Bundle）**、**外部智能体（External Agent）**、**委托授权（Delegated Authorization）**，不含实现细节。
  - 更新 `ARCHITECTURE.md`：同步 10 模块结构（新增 `dms-assistant`、`dms-agent` 两个 AI 薄适配模块与依赖/守卫边界）、31 表数据归属（4 张 AI 相关表与 `tnt_user.token_version`、`agt_oauth_client` 平台表白名单）、知识包构建产物与 Nginx/BuildKit 拓扑差异，并链接 ADR `015`。
  - 更新 `docs/SECURITY.md`：补充应用内帮助助手 `TENANT`/`PLATFORM` 双通道鉴权与 `assistant-tools: []` L0 边界、外部智能体 OAuth 2.1 + 5 域裁剪 + `token_version` 秒级熔断、PII 二次脱敏、`cmn_audit_log`（`channel='agent'`）审计与 `ProductionSecurityValidator` 生产 Fail-Fast 要求。
  - 更新 `docs/FRONTEND.md`：补充 `@cxl-ai/ai-assistant-core` / `@cxl-ai/ai-assistant-vue` 本地依赖、按通道 Token 注入且不传 `X-Tenant-Id`、SSE `/api/assistant/chat/stream` 与离线 BM25 降级、`/oauth/consent` 授权确认页、`/tenant/profile/agent-grants` 已授权 AI 应用页与操作日志 `agent` 通道筛选。
  - 更新 `docs/RELIABILITY.md`：补充 Nginx 8 条精确协议端点反代、`/oauth/consent` 走 SPA 防劫持、`/api/` 与 `/mcp` 关缓冲/长超时、BuildKit `cxl_kit` 容器内编译与 `CXL_AI_COPILOT_KIT_DIR` 覆盖、`DMS_AI_*`/`DMS_AGENT_*` 环境变量清单与生产密钥强校验说明。
  - 更新 `AGENTS.md`：同步当前状态摘要、10 模块架构与 31 表计数、Issue #24 接入事实与 ADR `015` 索引说明。
- 验证命令与结果：
  - 相对 Markdown 链接检查（Node 脚本扫描本次 8 份新增/修改文档）→ `checked 8 docs, 110 relative links, dead=0`，退出码 0。
  - `GLOSSARY.md` 术语解析（与知识包脚本同正则）→ `glossary terms: 37`，新增 4 条术语名称与英文括注均被识别。
  - `make build-knowledge && node scripts/build-knowledge-bundle.mjs --check` → 退出码 0：`chunks=98 helpDocs=7 specDocs=1 routes=23 glossary=37 unsupported=0 guards=0`，`KnowledgeBundle check passed: dms-app/src/main/resources/knowledge-bundle`（无用语/语言门禁报错）。
  - `git diff --check` → 无空白错误；`git status --short` 仅显示本任务 7 个修改文档 + 1 个新增 ADR（未修改任何源码文件与 `docs/QUALITY_SCORE.md`，无预编译产物入库）。
- 剩余未完成项：无（全量 `make verify`、运维静态校验与 `docs/QUALITY_SCORE.md` 登记留待 T22/T23）。
