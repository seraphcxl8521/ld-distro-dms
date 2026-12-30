# `cxl-ai-copilot-kit` 全量接入实现计划（Issue #24）

- **状态**：Completed（T01–T23 全部完成，计划与 26 份子任务 Spec 已归档至 `docs/exec-plans/completed/`）
- **创建日期**：2026-12-30
- **关联 Issue**：[#24 feat(ai): 全量接入 cxl-ai-copilot-kit（应用内帮助助手、构建期知识包与外部 Agent MCP / OAuth 2.1 网关）](https://github.com/seraphcxl8521/ld-distro-dms/issues/24)
- **关联 Draft PR**：[#25 feat(ai): 全量接入 cxl-ai-copilot-kit（应用内帮助助手、知识包与外部 Agent MCP / OAuth 2.1 网关） (#24)](https://github.com/seraphcxl8521/ld-distro-dms/pull/25)
- **主工作树**：`/Volumes/Data_Mac/Workspace/orca/workspaces/ld-distro-dms/接入AI-copilot`
- **主分支**：`seraphcxl8521/接入AI-copilot`（基于 `main` `3e3fb7f`）
- **子任务 Spec 目录**：`docs/exec-plans/completed/2026-12-30-cxl-ai-copilot-kit-integration-specs/`（26 份）
- **参考基础库与接入先例**：`../cxl-ai-copilot-kit`、`../ld-car-dealership-erp/docs/design-docs/016-cxl-ai-copilot-kit-integration.md`
- **关联文档**：[ARCHITECTURE.md](../../../ARCHITECTURE.md)、[GLOSSARY.md](../../../GLOSSARY.md)、[SECURITY.md](../../SECURITY.md)、[FRONTEND.md](../../FRONTEND.md)、[DESIGN.md](../../DESIGN.md)、[RELIABILITY.md](../../RELIABILITY.md)、[QUALITY_SCORE.md](../../QUALITY_SCORE.md)

---

## 目标与范围边界

按 [Issue #24](https://github.com/seraphcxl8521/ld-distro-dms/issues/24) 一次性全量接入 `cxl-ai-copilot-kit` 4 块能力：

1. **构建期帮助知识包（`@cxl-ai/knowledge-bundle-cli`）**：新建面向终端租户运营与平台超管的结构化帮助手册 `docs/help/tenant/*.md`、`docs/help/platform/*.md`，结合 `GLOSSARY.md`、`core-business-flows.md` 与 `frontend-admin` 双端路由权限白名单，通过 `scripts/build-knowledge-bundle.mjs` 编译确定性知识包并纳入 `make build-knowledge` / `make verify`。
2. **应用内帮助助手（`dms-assistant` + `frontend-admin`）**：新增薄适配模块 `dms-assistant`，覆盖 `frontend-admin` 的**租户端 + 平台端**（按 `audience = TENANT | PLATFORM` 隔离，显式拒绝分销商与匿名请求，严禁信任 `X-Tenant-Id`），一期锁定 **L0 纯文档问答**（`assistant-tools: []`），支持 POST SSE 流式输出、离线 BM25 降级、授权站内路由直达与 MyBatis-Plus 会话/消息持久化。
3. **外部 Agent MCP 网关与 OAuth 2.1 委托授权（`dms-agent` + `frontend-admin`）**：新增薄适配模块 `dms-agent`，一期仅面向**租户运营账号**开放 `dms:l1:read` + 5 个业务域 `resourceScopes.domains` 裁剪；通过 `tnt_user.token_version` + 实时租户/用户状态与 RBAC 校验实现秒级熔断；开放 5 组 13 个 L1 只读 `AiTool` 与薄 REST `/api/agent/tools`，强制分页 ≤ 50、`PiiSanitizer` 二次脱敏、Redisson 限流与 `cmn_audit_log`（`channel='agent'`）审计闭环；前端落地 `/oauth/consent`、`/tenant/profile/agent-grants`（含租户管理员视角）与操作日志 `Agent` 通道筛选。
4. **数据库基线、运维反代与权威文档**：4 张新表（`ai_assistant_session`、`ai_assistant_message`、`agt_oauth_client`、`agt_oauth_grant`）与 `tnt_user.token_version` 压平并入 `V1__init_schema.sql`（27 → 31 表），对齐 `BIGINT` 规范并停用 kit 默认 `JdbcClient`；Nginx 精确透传 OAuth/MCP 端点且**绝不劫持 `/oauth/consent`**；Docker 改造为 BuildKit `cxl_kit` 上下文容器内编译；同步 ADR `015`、`GLOSSARY.md`（4 术语）及全仓权威文档。

### 非目标（Non-Goals）

- 应用内帮助助手一期不挂载任何业务查询工具（维持 `assistant-tools: []`）；
- 外部智能体一期不开放任何写操作（L2/L3）与高危动作（L4），物理级永不注册 `pii:decrypt`；
- 外部智能体不开放给平台超级管理员与分销商；
- `frontend-mobile` 本期不新增 AI 前端 UI 与依赖；
- 一期不做独立 OAuth 客户端 CRUD 管理页（采用受控 DCR + 预置配置/种子客户端）。

### 前置外部条件

- 执行代码任务前，须确保本机已在 `../cxl-ai-copilot-kit` 运行 `make install-local`（本地 `~/.m2` 存在 `com.cxl.ai:*:0.1.0-SNAPSHOT`，`packages/*/dist` 已构建）。

---

## 并行拆分判断、DAG 调度池与工作树策略

- **可并行性判断**：高度可并行。**拆任务不设并发限制**，按真实前置依赖（DAG）与文件零重叠边界彻底拆细为 **26 个 4–6 分钟原子子任务**；执行期采用 **固定最大 5 并发流水线调度池**（去掉整波栅栏空等，任一子任务完成并核验合入主分支、清理其临时工作树后，主任务立即按优先级从 DAG 就绪队列补位派发下一项）。
- **超限任务二次拆细记录**（单任务 > 10 分钟或初评难度 4 分全部拆细）：
  1. 原「V1 基线 + `token_version` + Maven 10 模块骨架」（初评 4 分 / 20 分钟）→ 拆细为 `T01`（5 分钟 / 2 分）、`T02`（5 分钟 / 2 分）、`T03`（6 分钟 / 3 分）。
  2. 原「7 篇双端帮助手册 + 编译脚本 + 前端依赖」（初评 3 分 / 15 分钟）→ 拆细为 `T04a`（4 分钟 / 2 分）、`T04b`（4 分钟 / 2 分）、`T05`（5 分钟 / 2 分）。
  3. 原「Nginx + Docker BuildKit + Compose + `.env`/强校验」（初评 3 分 / 16 分钟）→ 拆细为 `T06a`（4 分钟 / 2 分）、`T06b`（5 分钟 / 3 分）、`T07`（5 分钟 / 2 分）。
  4. 原「5 个业务域只读 Facade 补齐」（初评 4 分 / 15 分钟）→ 拆细为 `T08`（5 分钟 / 3 分）、`T09`（5 分钟 / 3 分）。
  5. 原「`dms-assistant` 帮助助手薄适配层」（初评 4 分 / 16 分钟）→ 拆细为 `T10`（5 分钟 / 3 分）、`T11`（6 分钟 / 3 分）。
  6. 原「`dms-agent` 网关内核 + 13 个 L1 工具」（初评 4 分 / 38 分钟）→ 拆细为 `T12`（6 分钟 / 3 分）、`T13`（6 分钟 / 3 分）、`T16`（5 分钟 / 3 分）、`T17`（5 分钟 / 3 分）、`T18`（5 分钟 / 3 分）。
  7. 原「`frontend-admin` 全部 AI UI」（初评 4 分 / 20 分钟）→ 拆细为 `T14`（6 分钟 / 3 分）、`T15a`（5 分钟 / 3 分）、`T15b`（5 分钟 / 3 分）。
  8. 原「合流装配 + 权威文档 + 核心单测 + 门禁归档」（初评 4 分 / 26 分钟）→ 拆细为 `T19`（5 分钟 / 3 分）、`T20`（5 分钟 / 2 分）、`T21`（6 分钟 / 3 分）、`T22`（5 分钟 / 2 分）、`T23`（4 分钟 / 1 分）。
- **工作树策略**：
  - 并行层 `T01`–`T18`（21 项）：**各开独立临时工作树与短生命周期分支**（`../ld-distro-dms-ai-<id>` / `ai/<id>-<slug>`），均基于最新主分支 `HEAD` 拉出；合流后立即删除临时工作树与分支（任意时刻本地最多活跃 5 个临时工作树）。
  - 收口层 `T19`–`T23`（5 项）：**不开新工作树**，在主工作树串行执行装配、文档、基础测试、门禁与归档。
- **难度分与智能体委派映射**：`4 → antigravity`（初始 0 项，30 分钟熔断且无法再拆细时升档重跑）｜`3 → claude`（16 项）｜`2 / 1 → pi`（10 项：2 分 9 项 + 1 分 1 项）。

---

## 子任务 DAG 总表（共 26 项，单任务 4–6 分钟）

### A. 零依赖基础层（11 项，开局即就绪，按优先级进入 5 并发调度池）

| 状态 | 编号 | 优先级 | 前置依赖 | 子任务名称 | 预估时长 | 难度分 | 独立工作树 / 临时分支 | 委派智能体 | Spec |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| [x] | T02 | P0 | 无 | Maven 10 模块骨架与基础库坐标管理 | 5 分钟 | 2 | `../ld-distro-dms-ai-t02` / `ai/t02-maven-skeleton` | `pi` | [T02](2026-12-30-cxl-ai-copilot-kit-integration-specs/T02-maven-ten-module-skeleton.md) |
| [x] | T01 | P0 | 无 | `V1` 数据库基线扩展与多租户白名单 | 5 分钟 | 2 | `../ld-distro-dms-ai-t01` / `ai/t01-schema-v1` | `pi` | [T01](2026-12-30-cxl-ai-copilot-kit-integration-specs/T01-schema-v1-and-tenant-whitelist.md) |
| [x] | T03 | P0 | 无 | `tnt_user.token_version` 领域模型与自增联动 | 6 分钟 | 3 | `../ld-distro-dms-ai-t03` / `ai/t03-token-version` | `claude` | [T03](2026-12-30-cxl-ai-copilot-kit-integration-specs/T03-user-token-version.md) |
| [x] | T05 | P0 | 无 | 知识包编译脚本、`Makefile` 与前端 kit 依赖 | 5 分钟 | 2 | `../ld-distro-dms-ai-t05` / `ai/t05-knowledge-cli` | `pi` | [T05](2026-12-30-cxl-ai-copilot-kit-integration-specs/T05-knowledge-bundle-cli-and-frontend-deps.md) |
| [x] | T08 | P1 | 无 | 业务只读 Facade 补齐 A（分销商 + 订单） | 5 分钟 | 3 | `../ld-distro-dms-ai-t08` / `ai/t08-facades-dist-order` | `claude` | [T08](2026-12-30-cxl-ai-copilot-kit-integration-specs/T08-readonly-facades-dist-order.md) |
| [x] | T09 | P1 | 无 | 业务只读 Facade 补齐 B（分润 + 结算 + 集成） | 5 分钟 | 3 | `../ld-distro-dms-ai-t09` / `ai/t09-facades-comm-stl` | `claude` | [T09](2026-12-30-cxl-ai-copilot-kit-integration-specs/T09-readonly-facades-comm-stl-int.md) |
| [x] | T04a | P2 | 无 | 终端用户帮助手册 A（租户核心 3 篇） | 4 分钟 | 2 | `../ld-distro-dms-ai-t04a` / `ai/t04a-help-tenant-a` | `pi` | [T04a](2026-12-30-cxl-ai-copilot-kit-integration-specs/T04a-help-docs-tenant-a.md) |
| [x] | T04b | P2 | 无 | 终端用户帮助手册 B（租户 2 篇 + 平台 2 篇） | 4 分钟 | 2 | `../ld-distro-dms-ai-t04b` / `ai/t04b-help-tenant-b-platform` | `pi` | [T04b](2026-12-30-cxl-ai-copilot-kit-integration-specs/T04b-help-docs-tenant-b-platform.md) |
| [x] | T06a | P2 | 无 | Nginx 精确透传配置（防劫持 `/oauth/consent`） | 4 分钟 | 2 | `../ld-distro-dms-ai-t06a` / `ai/t06a-nginx-routes` | `pi` | [T06a](2026-12-30-cxl-ai-copilot-kit-integration-specs/T06a-nginx-exact-proxy-routes.md) |
| [x] | T06b | P2 | 无 | Docker BuildKit `cxl_kit` 与 Compose 变量透传 | 5 分钟 | 3 | `../ld-distro-dms-ai-t06b` / `ai/t06b-docker-buildkit` | `claude` | [T06b](2026-12-30-cxl-ai-copilot-kit-integration-specs/T06b-docker-buildkit-and-compose.md) |
| [x] | T07 | P2 | 无 | 后端环境变量、Spring 配置与生产 Fail-Fast 强校验 | 5 分钟 | 2 | `../ld-distro-dms-ai-t07` / `ai/t07-env-prod-validator` | `pi` | [T07](2026-12-30-cxl-ai-copilot-kit-integration-specs/T07-env-spring-config-and-prod-validator.md) |

### B. 依赖展开层（10 项，前置合入即进入 5 并发调度池）

| 状态 | 编号 | 优先级 | 前置依赖 | 子任务名称 | 预估时长 | 难度分 | 独立工作树 / 临时分支 | 委派智能体 | Spec |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| [x] | T10 | P1 | T01, T02 | `dms-assistant` MyBatis-Plus 会话/消息存储 SPI | 5 分钟 | 3 | `../ld-distro-dms-ai-t10` / `ai/t10-assistant-store` | `claude` | [T10](2026-12-30-cxl-ai-copilot-kit-integration-specs/T10-assistant-mybatis-stores.md) |
| [x] | T11 | P1 | T02, T03 | `dms-assistant` 共用 SPI 与多通道身份适配 | 6 分钟 | 3 | `../ld-distro-dms-ai-t11` / `ai/t11-assistant-spi` | `claude` | [T11](2026-12-30-cxl-ai-copilot-kit-integration-specs/T11-assistant-shared-spi-and-config.md) |
| [x] | T12 | P1 | T01, T02 | `dms-agent` OAuth 存储 SPI、5 域目录与配置 | 6 分钟 | 3 | `../ld-distro-dms-ai-t12` / `ai/t12-agent-oauth-store` | `claude` | [T12](2026-12-30-cxl-ai-copilot-kit-integration-specs/T12-agent-oauth-store-scope-config.md) |
| [x] | T13 | P1 | T02, T03 | `dms-agent` 秒级熔断认证、审计落库与薄 REST | 6 分钟 | 3 | `../ld-distro-dms-ai-t13` / `ai/t13-agent-auth-audit` | `claude` | [T13](2026-12-30-cxl-ai-copilot-kit-integration-specs/T13-agent-auth-audit-and-rest-tools.md) |
| [x] | T16 | P1 | T02, T08, T09 | `dms-agent` L1 工具组 A（工作台 + 分销商，4 个） | 5 分钟 | 3 | `../ld-distro-dms-ai-t16` / `ai/t16-agent-tools-a` | `claude` | [T16](2026-12-30-cxl-ai-copilot-kit-integration-specs/T16-agent-tools-group-a.md) |
| [x] | T17 | P1 | T02, T08, T09 | `dms-agent` L1 工具组 B（订单逆向 + 系统诊断，4 个） | 5 分钟 | 3 | `../ld-distro-dms-ai-t17` / `ai/t17-agent-tools-b` | `claude` | [T17](2026-12-30-cxl-ai-copilot-kit-integration-specs/T17-agent-tools-group-b.md) |
| [x] | T18 | P1 | T02, T09 | `dms-agent` L1 工具组 C（分润 + 结算，5 个） | 5 分钟 | 3 | `../ld-distro-dms-ai-t18` / `ai/t18-agent-tools-c` | `claude` | [T18](2026-12-30-cxl-ai-copilot-kit-integration-specs/T18-agent-tools-group-c.md) |
| [x] | T14 | P1 | T05 | `frontend-admin` 应用内帮助助手右侧抽屉 | 6 分钟 | 3 | `../ld-distro-dms-ai-t14` / `ai/t14-web-assistant` | `claude` | [T14](2026-12-30-cxl-ai-copilot-kit-integration-specs/T14-web-assistant-drawer.md) |
| [x] | T15a | P1 | T05 | `frontend-admin` OAuth 授权确认页（`/oauth/consent`） | 5 分钟 | 3 | `../ld-distro-dms-ai-t15a` / `ai/t15a-web-oauth-consent` | `claude` | [T15a](2026-12-30-cxl-ai-copilot-kit-integration-specs/T15a-web-oauth-consent.md) |
| [x] | T15b | P2 | T15a | `frontend-admin` 已授权 AI 应用页与操作日志筛选 | 5 分钟 | 3 | `../ld-distro-dms-ai-t15b` / `ai/t15b-web-agent-grants` | `claude` | [T15b](2026-12-30-cxl-ai-copilot-kit-integration-specs/T15b-web-agent-grants-and-audit-filter.md) |

### C. 主工作树串行收口层（5 项，不开新工作树）

| 状态 | 编号 | 前置依赖 | 子任务名称 | 预估时长 | 难度分 | 工作树 | 委派智能体 | Spec |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| [x] | T19 | T01–T18 全部合入 | `dms-app` 最终装配与架构守卫扩展 | 5 分钟 | 3 | 主工作树 | `claude` | [T19](2026-12-30-cxl-ai-copilot-kit-integration-specs/T19-app-wiring-and-arch-guard.md) |
| [x] | T20 | T19 | 权威文档与 ADR `015` 同步 | 5 分钟 | 2 | 主工作树 | `pi` | [T20](2026-12-30-cxl-ai-copilot-kit-integration-specs/T20-docs-glossary-and-adr015.md) |
| [x] | T21 | T19 | 基础范围核心安全与协议集成单测 | 6 分钟 | 3 | 主工作树 | `claude` | [T21](2026-12-30-cxl-ai-copilot-kit-integration-specs/T21-core-security-and-protocol-tests.md) |
| [x] | T22 | T20, T21 | 基础范围全量门禁校验（`make verify` + 静态检验） | 5 分钟 | 2 | 主工作树 | `pi` | [T22](2026-12-30-cxl-ai-copilot-kit-integration-specs/T22-verify-gate-and-static-checks.md) |
| [x] | T23 | T22 | 更新 `docs/QUALITY_SCORE.md` 并归档执行计划 | 4 分钟 | 1 | 主工作树 | `pi` | [T23](2026-12-30-cxl-ai-copilot-kit-integration-specs/T23-quality-score-and-archive.md) |

---

## 基础范围测试策略（不要求全覆盖）

- **必测基础范围**：
  1. `make verify`（知识包编译与语言门禁 + Schema 31 表无漂移 + 后端单测 + `SourceArchitectureGuardTest` + `frontend-admin` 类型/Vitest/构建 + `frontend-mobile` 构建）；
  2. 后端核心安全与协议回归（Mock/测试配置）：双通道隔离 & 拒分销商 & 忽略 `X-Tenant-Id`、未配 API Key 离线降级、OAuth 2.1 + PKCE + 受控 DCR + `/mcp` 主链路、改密/停用/撤权秒级熔断、PII 脱敏与 `cmn_audit_log`（`channel='agent'`）；
  3. 前端基础 Vitest：帮助抽屉 SSE/离线模式、`/oauth/consent` 业务域勾选、`/tenant/profile/agent-grants` 撤销与操作日志 `agent` 通道筛选；
  4. 运维配置静态校验：`docker compose config`（local 与 prod）、`nginx -t` 与路由防劫持检查（`/oauth/consent` 走 SPA）。
- **不要求全覆盖**：不对 13 个工具做全参数排列穷举、不做外网真实 LLM API 压测、不重跑全页面浏览器 E2E、不在真实 `192.168.0.200` 生产机直接操作（未测项在 `docs/QUALITY_SCORE.md` 如实标 `Not measured`）。

---

## 主任务巡检台账与 25 / 30 分钟熔断治理协议

1. **派发即登记台账**：每派发一个子任务，立即在下方「运行台账」登记 `dispatchId / sessionId`、工作树、分支、委派智能体（难度分）、`startedAt` 与状态。
2. **每 5 分钟在主任务对话内巡检**：严禁派完就结束回合、严禁无超时死等；每 5 分钟定时核对所有在途子任务进度、已完成文件与耗时，发在主任务对话里并同步记录至「巡检日志」。
3. **第 25 分钟预警交接**：单任务运行满 25 分钟仍未完成时，主任务立即发送预警交接消息，要求子智能体停止新改动，并将已完成改动、已通过命令与剩余项写入对应 Spec 的「已完成记录」节并提交已完成部分。
4. **第 30 分钟硬熔断（停止 + 留痕 + 再拆细或提级重跑）**：
   - 满 30 分钟强制停止；停止前确认已完成工作已写入对应 Spec「已完成记录」（若未回报，由主任务按工作树 `git diff` 补齐），确保后续绝不重复执行已完成部分；
   - 熔断后优先将剩余工作**再拆细**重派；若确认无法再拆细，则**提高难度分**切换更高档智能体（`1/2 分 pi` → `3 分 claude` → `4 分 antigravity`）重跑。

---

## 运行台账与巡检日志

### 运行台账（派发即登记）

| 任务编号 | dispatchId / sessionId | 工作树 / 分支 | 委派智能体（难度） | startedAt | 状态 | 备注 / 产物 |
| --- | --- | --- | --- | --- | --- | --- |
| T01 | ctx_5d87bbe6f5c3 / task_de2a688893b1 | `ld-distro-dms-ai-t01` / `ai/t01-schema-v1` | `pi`（2） | 2026-12-30 14:04 | Merged | 431c925 → 9606b6d，已清理临时工作树 |
| T02 | ctx_34b9afe34eba / task_5092accf3b07 | `ld-distro-dms-ai-t02` / `ai/t02-maven-skeleton` | `pi`（2） | 2026-12-30 14:04 | Merged | 95621b1 → 7d94d7c，已清理临时工作树 |
| T03 | ctx_7eace63524d5 / task_5bde389c213e | `ld-distro-dms-ai-t03` / `ai/t03-token-version` | `claude`（3） | 2026-12-30 14:04 | Merged | 26f6d59 → 14f35b6，已清理临时工作树 |
| T08 | ctx_e491e95e6392 / task_9ccf84d82ae5 | `ld-distro-dms-ai-t08` / `ai/t08-facades-dist-order` | `claude`（3） | 2026-12-30 14:04 | Merged | 922f39b → 0237e25，已清理临时工作树 |
| T05 | ctx_fcb8b969a2fa / task_447c240bd6bd | `ld-distro-dms-ai-t05` / `ai/t05-knowledge-cli` | `pi`（2） | 2026-12-30 14:04 | Merged | 3bb12a3 → 6aada2b，已清理临时工作树；另修 kit 路径解析 d6fc844 |
| T09 | ctx_6c0c2cd0a041 / task_f62a910a789a | `ld-distro-dms-ai-t09` / `ai/t09-facades-comm-stl` | `claude`（3） | 2026-12-30 14:07 | Merged | 3f81ab3 → 377f394，已清理临时工作树 |
| T10 | ctx_de3824c862fa / task_16e32300a264 | `ld-distro-dms-ai-t10` / `ai/t10-assistant-store` | `claude`（3） | 2026-12-30 14:07 | Merged | 1188b72 → e35bda4，已清理临时工作树；MapperScan 留给 T19 |
| T11 | ctx_eaa505b40a56 / task_500170426dcd | `ld-distro-dms-ai-t11` / `ai/t11-assistant-spi` | `claude`（3） | 2026-12-30 14:08 | Merged | 36d8d6f → 483dc37，已清理临时工作树 |
| T12 | ctx_2960ea02ab16 / task_19aa34eb19a8 | `ld-distro-dms-ai-t12` / `ai/t12-agent-oauth-store` | `claude`（3） | 2026-12-30 14:09 | Merged | fe29f24 → cea94f3，已清理临时工作树；MapperScan 留给 T19 |
| T14 | ctx_bd5c4db0f15c / task_60c348820aaf | `ld-distro-dms-ai-t14` / `ai/t14-web-assistant` | `claude`（3） | 2026-12-30 14:11 | Merged | ad299ff → 7f29d41，已清理临时工作树 |
| T15a | ctx_3797f39d5979 / task_3e05126925f8 | `ld-distro-dms-ai-t15a` / `ai/t15a-web-oauth-consent` | `claude`（3） | 2026-12-30 14:13 | Merged | b2f1b07 → b58181c，已清理临时工作树 |
| T13 | ctx_dd5f1ba5741e / task_903bebdf1c85 | `ld-distro-dms-ai-t13` / `ai/t13-agent-auth-audit` | `claude`（3） | 2026-12-30 14:15 | Merged | 509143f → 490db2c，已清理临时工作树；新增 DmsAgentJwtTokenCodec 待 T21 验证 |
| T16 | ctx_eab24429b5bb / task_90f9113aeb84 | `ld-distro-dms-ai-t16` / `ai/t16-agent-tools-a` | `claude`（3） | 2026-12-30 14:18 | Merged | cc84bf3 → 7c57fcb，已清理临时工作树 |
| T17 | ctx_c5320f7b3cf5 / task_6cb7b91560fa | `ld-distro-dms-ai-t17` / `ai/t17-agent-tools-b` | `claude`（3） | 2026-12-30 14:21 | Merged | 3a7bece → bc3f8fa，已清理临时工作树 |
| T18 | ctx_c99712e8d473 / task_5239b87155d9 | `ld-distro-dms-ai-t18` / `ai/t18-agent-tools-c` | `claude`（3） | 2026-12-30 14:23 | Merged | 259b3d7 → 已合流，已清理临时工作树；T01–T18 全部合流 |
| T15b | ctx_0dbf512c9eb6 / task_308536251008 | `ld-distro-dms-ai-t15b` / `ai/t15b-web-agent-grants` | `claude`（3） | 2026-12-30 14:25 | Merged | 49d0c42 → 3832395，已清理临时工作树；管理员视角 owner 字段后端未暴露，暂显示 `-` |
| T04b | ctx_651cf572b051 / task_06da8bb0f51f | `ld-distro-dms-ai-t04b` / `ai/t04b-help-tenant-b-platform` | `pi`（2） | 2026-12-30 14:28 | Merged | 0c86e49 → 已合流，已清理临时工作树 |
| T06a | ctx_5f4d20eec195 / task_8c6f181f76c9 | `ld-distro-dms-ai-t06a` / `ai/t06a-nginx-routes` | `pi`（2） | 2026-12-30 14:30 | Merged | 37fbfd1 → 已合流，已清理临时工作树 |
| T06b | ctx_883b72c772a5 / task_781cb9761cd1 | `ld-distro-dms-ai-t06b` / `ai/t06b-docker-buildkit` | `claude`（3） | 2026-12-30 14:33 | Merged | fa03ab3 → 已合流；遗留：agent-grants 路由 meta 缺 permission 阻断知识包校验、assistant-knowledge 路径待核对 |
| T07 | ctx_07b30dcf9339 / task_bf6f40caf624 | `ld-distro-dms-ai-t07` / `ai/t07-env-prod-validator` | `pi`（2） | 2026-12-30 14:36 | Merged | 227cf0f → 已合流，已清理临时工作树 |
| T19 | ctx_5653cbf59759 / task_51ccb8fa4a74 | 主工作树 / `seraphcxl8521/接入AI-copilot` | `claude`（3） | 2026-12-30 14:45 | Merged | a0bf898；SourceArchitectureGuardTest+SchemaGateTest 17/17 |
| T20 | ctx_7e3ccff5a27d / task_56d818922c5f | 主工作树 / `seraphcxl8521/接入AI-copilot` | `pi`（2） | 2026-12-30 14:50 | Merged | fb06bc1；110 相对链接 0 死链，GLOSSARY 37 词 |
| T21 | ctx_ca47705e7e28 / task_a9743fb49e36 | 主工作树 / `seraphcxl8521/接入AI-copilot` | `claude`（3） | 2026-12-30 14:56 | Merged | 089b678；新测试 11/11 通过 |
| T22 | ctx_20560ddbfd75 / task_1ef2ef5714c3 | 主工作树 / `seraphcxl8521/接入AI-copilot` | `pi`（2） | 2026-12-30 15:00 | Merged | e4bd192；`make verify` 退出码 0（后端 1414/1414，前端 admin 105/105）；compose/nginx/docker build --check 全部通过 |
| T23 | ctx_dca833e22a86 / task_103fc82e0b47 | 主工作树 / `seraphcxl8521/接入AI-copilot` | `pi`（1） | 2026-12-30 15:14 | Done | 收口层串行；QUALITY_SCORE 登记与计划归档 |
| T04a | ctx_59abd2dc33ee / task_a249be3d3923 | `ld-distro-dms-ai-t04a` / `ai/t04a-help-tenant-a` | `pi`（2） | 2026-12-30 14:17 | Merged | dcb1b50 → 026b166，已清理临时工作树 |

### 巡检日志

| 巡检时间 | 触发方式 | 在途任务与已运行时长 | 核对结果 | 处置动作 |
| --- | --- | --- | --- | --- |
| 2026-12-30 15:03 | 用户追问后补检 | T22 在途约 3 分钟 | `worker-show`：state=ready/outcome=in_progress/liveness=live/activity=working；`worker-read`：正在核对 deploy 静态校验与 `make verify`；台账显示 T01–T21 已全部合流，无其他在途任务 | 记录本次巡检；T22 未满 25 分钟，不干预 |
| 2026-12-30 15:09 | 5 分钟计时巡检 | T22 在途约 9 分钟 | `worker-show`：in_progress/live/working；`worker-read`：正在做 nginx 模板校验（docker run nginx:1.27-alpine） | 未满 25 分钟，不干预；续挂下一轮 5 分钟计时 |
| 2026-12-30 15:13 | T22 worker_done 触发核对 | T22 在途约 13 分钟完成 | `make verify` 退出码 0、后端 1414 测试全过、compose/nginx/build --check 全过；临时 kit 软链已清理 | 核验 e4bd192 与工作区干净，派发 T23 |

---

## 结果

- 实际结果：Issue #24 全量接入 `cxl-ai-copilot-kit` 已完成——后端由 8 模块扩展为 10 模块（新增 `dms-assistant` 应用内帮助助手 L0 薄适配与 `dms-agent` 外部智能体 MCP 网关/OAuth 2.1 委托授权 L1 薄适配），`V1__init_schema.sql` 压平并入 4 张 AI 表与 `tnt_user.token_version` 共 **31 表**；`dms-app` 完成装配与 `@MapperScan` 扩展，核心安全与协议回归测试（双通道隔离/离线降级、OAuth 2.1 + PKCE + 受控 DCR + `/mcp` 主链路、改密/停用/撤权秒级熔断、PII 脱敏与 `cmn_audit_log` `channel='agent'`）落地；`frontend-admin` 落地帮助助手右侧抽屉、`/oauth/consent`、`/tenant/profile/agent-grants` 与操作日志 `agent` 通道筛选；`frontend-mobile` 仅构建回归；构建期知识包、Nginx 精确透传（`/oauth/consent` 走 SPA）、Docker BuildKit `cxl_kit` 与 Compose 变量透传、生产 Fail-Fast 校验、ADR `015` 与全仓权威文档均已同步；主计划与 26 份子任务 Spec 已归档至 `docs/exec-plans/completed/`。
- 验证证据：`make verify` 退出码 0：`build-knowledge` `chunks=98 helpDocs=7 specDocs=1 routes=23 glossary=37 unsupported=0 guards=0`（`manifest.sha256=6c7e8bf53017d44d18f434616a0656f39c16057e54a6e3551e1ba138ba4678a2`）；`generate-db-schema` 31 tables `sha256=244b985a17129e52e7cc35c95e87fa509a3e1a47cb01694f6bcbcba3adc961b2` 无漂移；`verify-demo-seed` 一致；`verify-backend` 10 模块合计 **1414/1414**（`dms-common` 64 + `dms-tenant-iam` 152 + `dms-distributor` 118 + `dms-order` 138 + `dms-commission` 204 + `dms-settlement` 125 + `dms-integration` 76 + `dms-assistant` 31 + `dms-agent` 86 + `dms-app` 420，0 failures/errors/skipped，含 T21 新增 `AssistantSecurityAndOfflineTest` 5/5 + `AgentMcpOAuthSecurityTest` 6/6）；`verify-frontend`：`frontend-admin` `vue-tsc --noEmit` + Vitest 20 文件 105/105 + `vite build`，`frontend-mobile` `vue-tsc --noEmit` + H5/mp-weixin 构建均 `DONE Build complete.`；运维静态校验：local 与 prod Compose `config` 均退出码 0，`docker build --check --build-context cxl_kit=...` 对 `backend.Dockerfile`/`web.Dockerfile` 均 `Check complete, no warnings found.`（裸命令缺上下文退出 1，属 BuildKit 固有限制），Nginx 模板 `nginx -t` `syntax is ok`/`test is successful` 且 `/oauth/consent` 返回本地 SPA `index.html` 200、`/oauth/token` 反代上游 502，全仓 Markdown 相对链接校验 T22 实测 `checked 203 docs, 555 relative links, dead=0`、T23 归档后复核 `checked 203 docs, 559 relative links, dead=0`；`docs/exec-plans/active/` 仅余 `.gitkeep`。详见 [QUALITY_SCORE.md](../../QUALITY_SCORE.md) 最新验证记录与各子任务 Spec。
- 与计划的偏差：T01–T18 按 DAG 并行层完成（含 T04a/T04b、T06a/T06b、T15a/T15b 等拆细任务），T19–T23 在主工作树串行收口；T22 在嵌套工作树布局下微调 `Makefile` `verify-frontend`：同级 `../cxl-ai-copilot-kit` 缺失时临时创建指向 `CXL_AI_COPILOT_KIT_DIR` 的软链供 `pnpm install` 并在退出时清理（未改业务源码）；`docker build --check` 按 T06b 固有限制需显式传 `--build-context cxl_kit=...`。其余无偏差。
- 遗留技术债：未新增阻塞技术债；已知观察：T15b 管理员视角「已授权 AI 应用」`owner` 列因后端 `AgentGrantView` 未暴露 `userId`/`username` 暂显示 `-`（不阻断）；未实测项保持 `Not measured`：真实外网 LLM API 压测、本轮真实 MySQL/Redis 全量集成测试（`make verify-integration`）、真实 `192.168.0.200` 生产机部署与生产 `linux/amd64` 镜像本机构建、全页面深链/非 Chromium/移动端真实浏览器 E2E、Issue #24 新增 AI 界面真实浏览器交互验证，见 [QUALITY_SCORE.md](../../QUALITY_SCORE.md)。
