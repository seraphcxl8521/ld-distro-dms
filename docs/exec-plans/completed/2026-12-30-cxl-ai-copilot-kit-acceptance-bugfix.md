# Issue #24 独立集成验收缺陷修复实现计划（PR #25）

- **状态**：Completed（B1–B6 修复与合并完成；B7 `make verify` 退出码 0、`QUALITY_SCORE` 登记与归档完成，2026-12-30）
- **创建日期**：2026-12-30
- **关联 Issue**：[#24 feat(ai): 全量接入 cxl-ai-copilot-kit（应用内帮助助手、构建期知识包与外部 Agent MCP / OAuth 2.1 网关）](https://github.com/seraphcxl8521/ld-distro-dms/issues/24)
- **关联 Draft PR**：[#25 feat(ai): 全量接入 cxl-ai-copilot-kit（应用内帮助助手、知识包与外部 Agent MCP / OAuth 2.1 网关） (#24)](https://github.com/seraphcxl8521/ld-distro-dms/pull/25)（复用当前分支既有 Draft PR `#25`，因 GitHub 不允许同 head/base 重复创建第二个 PR）
- **关联验收报告**：[2026-12-30-cxl-ai-copilot-kit-acceptance.md](../completed/2026-12-30-cxl-ai-copilot-kit-acceptance.md)（A0–A10，220 PASS / 22 FAIL，判定 **Failing**）
- **主工作树**：`/Volumes/Data_Mac/Workspace/orca/workspaces/ld-distro-dms/接入AI-copilot`
- **主分支**：`seraphcxl8521/接入AI-copilot`（基线 `4397ae1`）
- **子任务 Spec 目录**：`docs/exec-plans/active/2026-12-30-cxl-ai-copilot-kit-acceptance-bugfix-specs/`（7 份：`B1`–`B7`）
- **关联文档**：[ADR 015](../../design-docs/015-cxl-ai-copilot-kit-integration.md)、[SECURITY.md](../../SECURITY.md)、[FRONTEND.md](../../FRONTEND.md)、[DESIGN.md](../../DESIGN.md)、[QUALITY_SCORE.md](../../QUALITY_SCORE.md)

---

## 目标与缺陷根因

基于 [Issue #24 独立集成验收报告](../completed/2026-12-30-cxl-ai-copilot-kit-acceptance.md) 暴露的 **2 High + 1 Medium 真实产品缺陷**，并顺手收口 **3 项零风险 Low 观察项**；全部修复均在本仓内根治，**零侵入修改 `cxl-ai-copilot-kit`**：

### 已核实缺陷与修复方案

1. **High｜D1（A2/A3/A4/A5/A6/A7/A9 同根因，19 条 FAIL）**：
   - **根因**：`dms-app/.../web/GlobalExceptionHandler` 与 kit 的 `AssistantExceptionHandler` / `AgentGatewayExceptionHandler` 均无 `@Order`，宿主 `GlobalExceptionHandler` 抢先注册并由 `@ExceptionHandler(Exception.class)` 吞掉 `AiException` 与 `AgentRateLimitException`，统一返回 `500 / 50000`；同时 `POST /api/assistant/chat/stream` 声明了 `produces = text/event-stream`，异常进入 Advice 时未清除 `HandlerMapping.PRODUCIBLE_MEDIA_TYPES_ATTRIBUTE`，导致 `Accept: text/event-stream` 请求返回空体/406。
   - **修复方案**（`B1`）：在 `GlobalExceptionHandler` 显式映射 `AgentRateLimitException`（`429` + `Retry-After` + `application/json`）与 `AiException`（按 `400..599` 映射语义状态码与业务码，4xx 不打 ERROR 堆栈），返回 JSON 前清除 `HandlerMapping.PRODUCIBLE_MEDIA_TYPES_ATTRIBUTE`。
2. **High｜D-A7-02 = D-A9-01（19 位雪花 `grant.id` 精度丢失致 UI 无法撤销）**：
   - **根因**：`OAuthModels.GrantView.id` 为 `long`（19 位雪花 ID `2138183355545260034` > `Number.MAX_SAFE_INTEGER`），以 JSON number 输出；`@cxl-ai/ai-assistant-core` 内部走原生 `JSON.parse` 丢失后 4 位精度变成 `2138183355545260000`，导致撤销请求 404（浏览器与 JS/API 客户端均受影响）。
   - **双保险修复**（`B2` + `B3`）：后端在 `dms-agent` 新增 `GrantViewIdStringMixin`（`@JsonSerialize(using = ToStringSerializer.class)`）并通过 `Jackson2ObjectMapperBuilderCustomizer` 注册，仅将 `OAuthModels.GrantView.id` 序列化为 JSON 字符串（kit 前端类型已兼容 `number | string`）；前端 `frontend-admin/src/api/agentOAuth.ts` 复用 `src/utils/json.ts` 非安全整数转字符串保护作为双保险。
3. **Medium｜D2 = D-A8-01（平台端 `superScope=true` 绕过 `audience` 过滤）**：
   - **根因**：`DmsPrincipalResolver.resolvePlatform()` 设 `superScope = true`，导致 kit `KnowledgeSearchService.chunkVisible` / `routeVisible` 跳过 `audience` 校验，平台端回答混入 `TENANT` 文档与 `/tenant/*` 路由卡片；知识包中平台路由均已显式配置 `audience=["PLATFORM"]` + `authorities=["PLATFORM_ADMIN"]`，且 `DmsAssistantChatService.applyTenantContext` 已按 `AUDIENCE_PLATFORM` 绑定 `tenant_id = 0`。
   - **修复方案**（`B4`）：将 `DmsPrincipalResolver.resolvePlatform()` 的 `superScope` 改为 `false`，并补齐双通道严格隔离回归测试。

### 顺手收口的 Low 观察项（零风险、范围清晰）

- **Low-1（A9）**（`B3`）：统一前后端业务域中文标签（`AGENT_DOMAIN_LABELS` 对齐后端 `DmsAgentDomains`：`分销商 / 订单与售后 / 分润 / 结算与提现 / 系统与集成`，授权页优先使用后端 `option.label`）。
- **Low-2（A9）**（`B3`）：调优 `AgentGrantsView.vue` 列宽，使 1440×900 视口内容区（≤ 1145px）无需横向滚动即可直接显示「状态」与「操作」列。
- **Low-4（A1）**（`B5`）：将本次 PR 新增的 1 处 `DistributorReadFacadeImpl.java:75` `.last("LIMIT ...")` 改为 MyBatis-Plus 标准 `Page<DistributorEntity>` 分页。

### 非目标（Non-Goals）

- 不修改 `cxl-ai-copilot-kit` 公共 DTO（故 A9 已知观察项「管理员视角所属账号列显示 `-`」保持观察不改 kit 契约）；
- 不改动历史存量 `.last(` 与无关业务模块；
- 本修复阶段不重跑整套 A0–A10 隔离环境 242 项黑盒集成验收（留待修复合入后的下一轮 `codex` 定向复测闭环）。

---

## 并行拆分判断、工作树策略与二次拆细记录

- **可并行性判断**：**高度可并行**。5 个修复任务落在 5 个完全互斥的目录/模块（`dms-app/web`、`dms-agent/config`、`frontend-admin`、`dms-assistant/spi`、`dms-distributor/facade`），文件所有权 **100% 零重叠**。**拆任务不设并发限制，跑任务固定最大 5 并发**——开局 5 项一次性满槽并行，合流后由主工作树串行完成跨模块回归测试与门禁收口。
- **超限 / 4 分二次拆细记录**：
  1. 原「修复 19 位 `grant.id` 精度丢失与已授权应用页 UI 问题」（初评 3 分 / 11 分钟，跨 Java 与 Vue）→ 拆细为 `B2`（后端 Jackson MixIn，4 分钟 / 2 分）与 `B3`（前端 `agentOAuth` 双保险 + 文案/列宽，5 分钟 / 3 分）。
  2. 原「合流 + 双 Advice/熔断/隔离集成回归 + `make verify` + 质量登记归档」（初评 4 分 / 14 分钟）→ 拆细为 `B6`（合流与核心回归单测，6 分钟 / 3 分）与 `B7`（`make verify` 门禁、质量登记与归档，5 分钟 / 2 分）。
- **工作树策略**：
  - 并行层 `B1`–`B5`（5 项）：**各开独立临时工作树与临时分支**（`../ld-distro-dms-bug-<id>` / `fix/ai-<id>-<slug>`），合流后立即删除临时工作树与临时分支。
  - 收口层 `B6`–`B7`（2 项）：**不开新工作树**，在主工作树串行执行。
- **难度分与智能体委派映射**：`4 → antigravity`（初始 0 项，30 分钟熔断且无法再拆细时升档重跑）｜`3 → claude`（3 项：`B1`、`B3`、`B6`）｜`2 / 1 → pi`（4 项：`B2`、`B4`、`B5`、`B7`）。

---

## 子任务总表（共 7 项，单任务 4–6 分钟）

### A. 零依赖并行修复层（5 并发，独立临时工作树，文件 100% 零重叠）

| 状态 | 编号 | 前置依赖 | 对应缺陷 | 子任务名称 | 预估时长 | 难度分 | 独立工作树 / 临时分支 | 委派智能体 | Spec |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| [x] | B1 | 无 | High D1 | 宿主 `GlobalExceptionHandler` 显式映射 `AiException` 与 `AgentRateLimitException` | 5 分钟 | 3 | `../ld-distro-dms-bug-b1` / `fix/ai-b1-exception-handler` | `claude` | [B1](2026-12-30-cxl-ai-copilot-kit-acceptance-bugfix-specs/B1-global-exception-handler-ai-exceptions.md) |
| [x] | B2 | 无 | High D-A7-02 / D-A9-01（后端） | `GrantView.id` Jackson MixIn 字符串序列化 | 4 分钟 | 2 | `../ld-distro-dms-bug-b2` / `fix/ai-b2-grant-id-json` | `pi` | [B2](2026-12-30-cxl-ai-copilot-kit-acceptance-bugfix-specs/B2-grant-view-id-string-mixin.md) |
| [x] | B3 | 无 | High D-A9-01（前端）+ Low-1/Low-2 | `frontend-admin` `agentOAuth` ID 精度双保险、域标签统一与表格列宽优化 | 5 分钟 | 3 | `../ld-distro-dms-bug-b3` / `fix/ai-b3-web-grants-fix` | `claude` | [B3](2026-12-30-cxl-ai-copilot-kit-acceptance-bugfix-specs/B3-web-agent-grants-id-labels-layout.md) |
| [x] | B4 | 无 | Medium D2 / D-A8-01 | 修复平台端 `superScope=true` 绕过 `audience` 过滤 | 4 分钟 | 2 | `../ld-distro-dms-bug-b4` / `fix/ai-b4-platform-audience` | `pi` | [B4](2026-12-30-cxl-ai-copilot-kit-acceptance-bugfix-specs/B4-platform-principal-audience-isolation.md) |
| [x] | B5 | 无 | Low-4（A1 观察） | `DistributorReadFacadeImpl` 移除 `.last("LIMIT ...")` 改用标准分页 | 4 分钟 | 1 | `../ld-distro-dms-bug-b5` / `fix/ai-b5-facade-pagination` | `pi` | [B5](2026-12-30-cxl-ai-copilot-kit-acceptance-bugfix-specs/B5-distributor-read-facade-pagination.md) |

### B. 主工作树串行合流与基础验证层（2 项，不开新工作树）

| 状态 | 编号 | 前置依赖 | 子任务名称 | 预估时长 | 难度分 | 工作树 | 委派智能体 | Spec |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| [x] | B6 | B1–B5 全部合入 | 合流 `B1`–`B5`、清理临时工作树与跨 Advice/D1/D2/GrantID 核心回归单测 | 6 分钟 | 3 | 主工作树 | `claude` | [B6](2026-12-30-cxl-ai-copilot-kit-acceptance-bugfix-specs/B6-merge-and-core-regression-tests.md) |
| [x] | B7 | B6 | 基础范围 `make verify` 门禁、登记 `QUALITY_SCORE.md` 与归档修复计划 | 5 分钟 | 2 | 主工作树 | `pi` | [B7](2026-12-30-cxl-ai-copilot-kit-acceptance-bugfix-specs/B7-verify-gate-quality-score-and-archive.md) |

---

## 基础范围测试策略（不要求全覆盖）

- **必测基础范围**：
  1. 定向修复单测：`GlobalExceptionHandlerTest`、`GrantView` 序列化单测、`DmsPrincipalResolverTest` + 知识包双通道过滤单测、`DistributorReadFacade` 分页单测、`frontend-admin` `agentOAuth` / `OAuthConsentView` / `AgentGrantsView` Vitest；
  2. 真实双 Advice 共存回归：`AssistantSecurityAndOfflineTest` 与 `AgentMcpOAuthSecurityTest` 联合挂入 `GlobalExceptionHandler`，验证 400/401/403/404/429（含 `Retry-After` 与 `Accept: text/event-stream` 非空 JSON）、平台 0 租户路由/文档与字符串 19 位 `grant.id`；
  3. 统一门禁：`make verify` 退出码 0（知识包 + Schema 31 表无漂移 + 10 模块后端单测 + 双端前端类型/Vitest/构建）。
- **不要求全覆盖**：本修复阶段不重跑整套 A0–A10 隔离环境 242 项黑盒集成验收（留待修复合入后的下一轮 `codex` 定向复测闭环）。

---

## 主任务巡检台账与 25 / 30 分钟熔断治理协议

1. **派发即登记台账**：每派发一个子任务即刻在下方「运行台账」登记 `dispatchId / sessionId`、工作树、分支、委派智能体（难度分）、`startedAt` 与状态。
2. **每 5 分钟在主任务对话内巡检**：严禁派完结束回合、严禁无超时死等；每 5 分钟核对所有在途子任务进度、已修改文件与耗时，直接发在主任务对话里并同步写入巡检日志。
3. **第 25 分钟预警交接**：单任务运行满 25 分钟仍未完成时，立即发送预警交接指令，要求停止新改动并将已完成改动、已通过命令与剩余项写入对应 Spec「已完成记录」节并提交已完成部分。
4. **第 30 分钟硬熔断（停止 + 强制留痕 + 再拆细或提级重跑）**：满 30 分钟强制停止；停止前确保已完成工作已记录至对应 Spec「已完成记录」（未回报由主任务按工作树 `git diff` 补齐），随后仅对剩余部分**再拆细**重派；若无法再拆细，则**提高难度分**切换更高档智能体（`1/2 分 pi` → `3 分 claude` → `4 分 antigravity`）重跑，绝不重复执行已完成部分。

---

## 运行台账与巡检日志

### 运行台账（派发即登记）

| 任务编号 | dispatchId / sessionId | 工作树 / 分支 | 委派智能体（难度） | startedAt | 状态 | 备注 / 产物 |
| --- | --- | --- | --- | --- | --- | --- |
| B1 | ctx_97f2dfa684ea / task_f9170dfd809e | `../ld-distro-dms-bug-b1` / `fix/ai-b1-exception-handler` | `claude`（3） | 2026-12-30 16:23 → 16:29 完成 | Done | `GlobalExceptionHandler` 映射 `AiException`（400..599→语义状态码，5xx 才记 ERROR）与 `AgentRateLimitException`（429+Retry-After+42900），返回 JSON 前清除 `PRODUCIBLE_MEDIA_TYPES_ATTRIBUTE`；`GlobalExceptionHandlerTest` 15/15 通过；commit `11b433d`；待 B6 合流 |
| B2 | ctx_8161dcd41dd1 / task_ef44859a77f6 | `../ld-distro-dms-bug-b2` / `fix/ai-b2-grant-id-json` | `pi`（2） | 2026-12-30 16:23 → 16:26 完成 | Done | 新增 `GrantViewIdStringMixin` + `Jackson2ObjectMapperBuilderCustomizer`，单测确认 `id` 序列化为 `"2138183355545260034"` 且其余字段不变；`mvn -B -ntp -pl dms-agent test` 87/87 通过；commit `f67238c`；待 B6 合流 |
| B3 | ctx_9b138c3487dd / task_aaa2e9a811d1 | `../ld-distro-dms-bug-b3` / `fix/ai-b3-web-grants-fix` | `claude`（3） | 2026-12-30 16:23 → 16:26 完成 | Done | `fetchImpl` 包装 `parseJsonPreservingIds` 双保险、域标签对齐 `DmsAgentDomains`（授权页优先后端 `option.label`）、已授权应用表格总宽 1100px；`pnpm type-check` + `pnpm test` 20 文件 109/109 通过；commit `d0e263b`；1440×900 仅按静态列宽求和验证（未做真实浏览器截图）；待 B6 合流 |
| B4 | ctx_faab4687aac4 / task_a7e5564d3c1d | `../ld-distro-dms-bug-b4` / `fix/ai-b4-platform-audience` | `pi`（2） | 2026-12-30 16:23 → 16:27 完成 | Done | `DmsPrincipalResolver.resolvePlatform()` 的 `superScope=false`，同步平台夹具并新增 `KnowledgeSearchServiceAudienceIsolationTest`；`mvn -B -ntp -pl dms-assistant test` 33/33 通过；commit `9d31f95`；待 B6 合流 |
| B5 | ctx_d9dcb8511842 / task_4217f5d8db32 | `../ld-distro-dms-bug-b5` / `fix/ai-b5-facade-pagination` | `pi`（1） | 2026-12-30 16:23 → 16:27 完成 | Done | `DistributorReadFacadeImpl` 改用 `Page<>(pageNo, pageSize, false)` + `selectPage`，`.last(` 0 处；`mvn -B -ntp -pl dms-distributor test` 118/118 通过；commit `8b937cd`；待 B6 合流 |
| B6 | ctx_f4aa15582d15 / task_b5735d27876c | 主工作树 / `seraphcxl8521/接入AI-copilot` | `claude`（3） | 2026-12-30 16:27 → 16:31 完成 | Done | `--no-ff` 合流 B1–B5（`0ec817a`/`1a8873a`/`ca45729`/`5c093bb`/`2888923`），删除 5 个临时 worktree 与分支；双 Advice 回归断言补齐（400/401/403/404/429 非 500、SSE 非空 JSON、D2 0 `/tenant/*` 路由与 0 TENANT 文档、GrantView 19 位 id 字符串）；`mvn -B -ntp -pl dms-app -Dtest=AssistantSecurityAndOfflineTest,AgentMcpOAuthSecurityTest,GlobalExceptionHandlerTest test` 31/31 通过；commit `7dfbc24` |
| B7 | ctx_a994c26c84fa / task_f7ef123e8534 | 主工作树 / `seraphcxl8521/接入AI-copilot` | `pi`（2） | 2026-12-30 16:31 → 完成 | Done | `make verify` 退出码 0（知识包 chunks=98/helpDocs=7/specDocs=1/routes=23/glossary=37/unsupported=0/guards=0、Schema 31 表无漂移、demo_seed 一致；后端 10 模块 1426/1426：`dms-common` 64 + `dms-tenant-iam` 152 + `dms-distributor` 118 + `dms-order` 138 + `dms-commission` 204 + `dms-settlement` 125 + `dms-integration` 76 + `dms-assistant` 33 + `dms-agent` 87 + `dms-app` 429；`frontend-admin` Vitest 20 文件 109/109 + 构建；`frontend-mobile` 双端构建）；`QUALITY_SCORE.md` 已登记；主计划与 7 份 Spec 归档至 `docs/exec-plans/completed/`；全仓相对 Markdown 链接 dead=0；登记 Draft PR #25 评论 |

### 巡检日志

| 巡检时间 | 触发方式 | 在途任务与已运行时长 | 核对结果 | 处置动作 |
| --- | --- | --- | --- | --- |
| 2026-12-30 16:32 | 5 分钟计时巡检 | B7 约 2 分钟 | B7 live/working，已进入归档移动（`git status` 见 plan/specs 由 active 移往 completed）；未满 25 分钟，不干预 | 继续等待 B7 回报 |
| 2026-12-30 16:28 | 5 分钟计时巡检（B6 派发） | B1–B5 全部完成（约 3–4 分钟/项），B6 约 0 分钟 | B1 `11b433d`、B2 `f67238c`、B3 `d0e263b`、B4 `9d31f95`、B5 `8b937cd` 均已提交且工作树干净；5 个临时分支/worktree 待 B6 合流清理；B6 已派发 `ctx_f4aa15582d15`（主工作树，`claude`） | 续挂下一轮 5 分钟计时 |
| 2026-12-30 16:23 | 派发登记 | B1–B5 约 0 分钟 | 5 项 `worker-start` 回执全部 `ok:true`、`state=ready`（B1/B3 `claude`，B2/B4/B5 `pi`）；工作树已按分支切出 | 已登记台账并挂下一轮 5 分钟计时巡检 |

---

## 结果（完成时填写）

- 实际结果：验收缺陷修复 B1–B7 全部完成。B1 修复宿主 `GlobalExceptionHandler` 对 `AiException`/`AgentRateLimitException` 的映射与 SSE 异常 JSON 响应（High D1）；B2+B3 修复 19 位 `grant.id` JSON 精度丢失（后端 Jackson MixIn 字符串序列化 + 前端 `parseJsonPreservingIds` 双保险，High D-A7-02/D-A9-01）；B4 修复平台端 `superScope=true` 绕过 audience 过滤（Medium D2/D-A8-01）；B5 将新增的 `DistributorReadFacadeImpl` `.last("LIMIT ...")` 改为标准分页（Low-4）；B3 统一前后端业务域中文标签与已授权应用表格列宽（Low-1/Low-2）；B6 完成 B1–B5 合流与跨 Advice/熔断/受众隔离/GrantID 回归单测。全量基础门禁 `make verify` 退出码 0，后端 10 模块 1426/1426、`frontend-admin` Vitest 20 文件 109/109、双端构建通过。当前状态为「已修复并通过门禁，待下一轮 `codex` 定向复测闭环（真实隔离环境重测为 `Not measured`）」，未宣称验收 Passing。
- 验证证据：`export JAVA_HOME=/opt/homebrew/opt/openjdk@21 && PATH="/opt/homebrew/opt/openjdk@21/bin:$PATH" make verify` → 退出码 0：`build-knowledge` chunks=98 helpDocs=7 specDocs=1 routes=23 glossary=37 unsupported=0 guards=0（`manifest.sha256=6c7e8bf53017d44d18f434616a0656f39c16057e54a6e3551e1ba138ba4678a2`）；`generate-db-schema` 31 tables（`sha256=244b985a17129e52e7cc35c95e87fa509a3e1a47cb01694f6bcbcba3adc961b2`）无漂移；`verify-demo-seed` 一致；`verify-backend` 1426/1426（`dms-common` 64 + `dms-tenant-iam` 152 + `dms-distributor` 118 + `dms-order` 138 + `dms-commission` 204 + `dms-settlement` 125 + `dms-integration` 76 + `dms-assistant` 33 + `dms-agent` 87 + `dms-app` 429，0 failures/errors/skipped）；`verify-frontend` admin `vue-tsc --noEmit` + Vitest 20 文件 109/109 + `vite build`（built in 2.59s），mobile `vue-tsc --noEmit` + `build:h5`/`build:mp-weixin` 均 DONE Build complete；全仓相对 Markdown 链接校验 dead=0；B6 定向回归 `mvn -B -ntp -pl dms-app -Dtest=AssistantSecurityAndOfflineTest,AgentMcpOAuthSecurityTest,GlobalExceptionHandlerTest test` 31/31 通过（见 `docs/QUALITY_SCORE.md` 2026-12-30 验收缺陷修复验证记录）。
- 与计划的偏差：无范围或实现偏差；按计划未在本阶段重跑整套 A0–A10 隔离环境 242 项黑盒集成验收，真实隔离环境重测留待下一轮 `codex` 定向复测；`frontend-admin` 1440×900 视口仅做静态列宽求和核对（含管理员列总宽 1100px ≤ 1145px），未做真实浏览器截图验证。
- 遗留技术债：非目标观察项保持不改——kit 公共 DTO 未暴露 `userId/username`，管理员视角已授权应用「所属账号」列仍显示 `-`；历史存量 `.last(` 与无关业务模块未动；A0–A10 定向复测（真实 MySQL/Redis/隔离浏览器，含 D1/D-A7-02/D-A9-01/D2 及 Low-1/Low-2/Low-4 复验）与真实外网 LLM 压测、非 Chromium/移动端真实浏览器 E2E 仍为 `Not measured`。
