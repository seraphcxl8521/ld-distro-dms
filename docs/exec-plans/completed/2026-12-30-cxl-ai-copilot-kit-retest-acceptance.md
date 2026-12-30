# `cxl-ai-copilot-kit` 缺陷修复定向复测与大范围回归独立集成验收计划（Issue #24 / PR #25）

- **状态**：Completed（2026-12-30，R0–R9 全部执行；最终判定 **Passing**，424 断言 420 PASS / 4 FAIL 为 R5 Low 口径观察）
- **创建日期**：2026-12-30
- **关联 Issue**：[#24 feat(ai): 全量接入 cxl-ai-copilot-kit（应用内帮助助手、构建期知识包与外部 Agent MCP / OAuth 2.1 网关）](https://github.com/seraphcxl8521/ld-distro-dms/issues/24)
- **关联 Draft PR**：[#25 feat(ai): 全量接入 cxl-ai-copilot-kit（应用内帮助助手、知识包与外部 Agent MCP / OAuth 2.1 网关） (#24)](https://github.com/seraphcxl8521/ld-distro-dms/pull/25)
- **关联历史报告与修复**：
  - 首轮独立集成验收（判定 **Failing**，220 PASS / 22 FAIL）：[2026-12-30-cxl-ai-copilot-kit-acceptance.md](../completed/2026-12-30-cxl-ai-copilot-kit-acceptance.md)
  - 验收缺陷修复实现计划（`B1`–`B7` 已完成，基线 `7dfbc24` / `73d9d4a`）：[2026-12-30-cxl-ai-copilot-kit-acceptance-bugfix.md](../completed/2026-12-30-cxl-ai-copilot-kit-acceptance-bugfix.md)
- **主协调者**：主任务（独占管理与维护隔离测试环境、派发登记台账、主任务对话内 5 分钟巡检、25/30 分钟硬熔断及最终汇总销毁）
- **独立验收执行体**：全部验收子任务（`R1`–`R8`）委派 **`codex` 智能体** 独立执行（只验不改源码、不提交业务代码、绝不动测试环境）
- **验收工作树**：`/Volumes/Data_Mac/Workspace/orca/workspaces/ld-distro-dms/接入AI-copilot`
- **验收分支**：`seraphcxl8521/接入AI-copilot`（基线 `73d9d4a`）
- **子任务 Spec 目录**：`docs/exec-plans/active/2026-12-30-cxl-ai-copilot-kit-retest-acceptance-specs/`（8 份：`R1`–`R8`）
- **关联文档**：[ADR 015](../../design-docs/015-cxl-ai-copilot-kit-integration.md)、[SECURITY.md](../../SECURITY.md)、[FRONTEND.md](../../FRONTEND.md)、[DESIGN.md](../../DESIGN.md)、[RELIABILITY.md](../../RELIABILITY.md)、[QUALITY_SCORE.md](../../QUALITY_SCORE.md)

---

## 验收目标与大范围覆盖边界

在真实 MySQL 8.0 + Redis 7 + 独立无痕 Chromium 浏览器隔离环境下，对 Issue #24 / Draft PR #25 在 `B1`–`B7` 缺陷修复后的代码执行独立集成复测与大范围回归，验证首轮暴露的 **2 High + 1 Medium 真实产品缺陷** 及 **3 项 Low 观察项** 已彻底闭环且未引入回归，确认是否将 PR `#25` 验收结论由 `Failing` 转为 `Passing`。

### 必验闭环项

1. **High｜D1**：宿主 `GlobalExceptionHandler` 显式映射 `AiException`（400/401/403/404 非 500，SSE 端点异常清除 `PRODUCIBLE_MEDIA_TYPES_ATTRIBUTE` 后返回非空 `application/json`）与 `AgentRateLimitException`（`429 + Retry-After` + JSON）。
2. **High｜D-A7-02 = D-A9-01**：`GET /api/agent/grants` 中 19 位雪花 `id` 以 JSON 字符串无损返回 + 前端 `parseJsonPreservingIds` 双保险，浏览器 `/tenant/profile/agent-grants` 撤销请求携带精确 19 位 ID 返回 `200 REVOKED`，旧 Token `/mcp` 立即 `401`。
3. **Medium｜D2 = D-A8-01**：平台端 `DmsPrincipalResolver.resolvePlatform()` 设 `superScope=false`，平台端 API 与浏览器帮助抽屉提问（含租户业务问题）返回 `0` 条 `/tenant/*` 路由、`0` 条 `TENANT` 受众文档块，点击路由不跳 `/tenant/login`。
4. **Low-1 / Low-2 / Low-4**：`/oauth/consent` 与 `/tenant/profile/agent-grants` 5 个业务域中文标签与后端 `DmsAgentDomains` 一致（`分销商 / 订单与售后 / 分润 / 结算与提现 / 系统与集成`）；1440×900 视口下已授权应用表格无需横向滚动即可直接显示「状态」与「操作」列；`DistributorReadFacadeImpl` 全文 0 处 `.last(` 改用 MyBatis-Plus 标准分页。

### 大范围回归边界（不要求全覆盖）

- **覆盖**：静态合规与 10 模块边界、Schema 31 表与知识包门禁、真实隔离库 `mvn -pl dms-app -am test -Dgroups=integration`、L0 双通道隔离/离线 POST SSE/MySQL 持久化、OAuth 2.1 发现/受控 DCR/PKCE S256/令牌轮换与撤销、MCP `/mcp` & 薄 REST 5 大业务域代表工具/跨租户隔离/PII 脱敏/`cmn_audit_log`（`channel='agent'`）审计、5 类秒级熔断、三类真实 Redis 429 限流、全部 4 个新增前端页面真实浏览器交互。
- **不要求全覆盖**：不测真实外网收费 LLM API 压测、不做非 Chromium 跨浏览器与无障碍专项、不在真实 `192.168.0.200` 生产机部署、不对 13 工具次要参数做笛卡尔积穷举；已知非目标观察项（管理员视角「所属账号」列因 kit 公共 DTO 未暴露 `userId/username` 仍显示 `-`）不计失败。

---

## 并行拆分判断、二次拆细记录与测试环境防冲突红线

- **可并行性判断**：高度可并行。**拆任务不设并发限制**，按故障域与环境隔离边界拆细为 **8 个 4–5 分钟独立子任务（`R1`–`R8`）**；执行期由主任务按 **固定最大 5 并发流水线调度**（`R0` 就绪后开局先派 `R1`–`R5`，每完成 1 项即补位 `R6` → `R7` → `R8`，全部完成后由主任务执行 `R9` 汇总与环境销毁）。
- **超限 / 4 分二次拆细记录**：
  1. 原「后端五类秒级熔断 + 三类真实 Redis 429 限流复验」（跨 `:18803` 与 `:18805` 双实例，初评 3 分 / 10 分钟）→ 拆细为 `R5`（`:18803` 独占临时租户五类秒级熔断，5 分钟 / 3 分）与 `R6`（`:18805` 独占 Redis DB 1 三类 429 限流，4 分钟 / 2 分）。
  2. 原「真实浏览器全量 AI 页面复验（抽屉隔离 + 授权页 + 撤销 + 标签/列宽 + 审计）」（跨 2 个独立登录态与多页面交互，初评 4 分 / 11 分钟）→ 拆细为 `R7`（无痕上下文 A：帮助助手双通道隔离与 HIG，5 分钟 / 3 分）与 `R8`（无痕上下文 B：`/oauth/consent`、`/tenant/profile/agent-grants` 19 位 ID 撤销/布局与操作日志 `agent` 筛选，5 分钟 / 3 分）。
- **工作树策略**：`R1`–`R8` 为独立只读验收，**全部不开新工作树**，仅允许回写各自专属 Spec 文件底部「已完成记录」节，文件 0 重叠。
- **主任务独占管理测试环境（子智能体严禁动环境、防错杀组件）**：
  - 隔离 MySQL 8.0 容器：`127.0.0.1:18801`（`ld-distro-dms-airetest-mysql`，Flyway `V1` 31 表 + `demo_seed.sql` + `R0` 预置 `retest_r2_*`..`retest_r8_*` 专属账号与 `ACC_AI_RETEST_T5` 临时租户，SQL 实查角色/用户/租户 ID 后写入 `/private/tmp/dms-airetest/creds.env`，不入库）
  - 隔离 Redis 7 容器：`127.0.0.1:18802`（`ld-distro-dms-airetest-redis`，**DB 0** 供主后端实例、**DB 1** 专供低限流实例，限流桶物理隔离）
  - 隔离后端主实例：`127.0.0.1:18803`（连 Redis DB 0，默认限流，关闭 Outbox 调度，`DMS_AI_API_KEY` 留空测离线 BM25，配置 32B+ `JWT_SECRET`、`ISSUER=http://127.0.0.1:18804`、`DCR_ENABLED=true`，显式对齐 `demo_seed` 的 `MOBILE_HMAC_SALT` 与 `DMS_CORS_ALLOWED_ORIGIN_PATTERNS=http://127.0.0.1:18804`，专属 PID）
  - 隔离后端低限流实例：`127.0.0.1:18805`（连 Redis DB 1，低限流 3/3/3 per min，**专供 `R6` 独占触发 `429 + Retry-After`**，专属 PID）
  - 隔离前端实例：`127.0.0.1:18804`（`frontend-admin` 代理协议路径 → `:18803`，不代理 `/oauth/consent`，专属 PID）
- **子智能体（`codex`）环境铁律**：
  1. 严禁执行 `docker`、`kill`/`pkill`/`killall`、`make demo-up` 或启停/重启任何服务进程，严禁 `FLUSHDB`/清空整表；
  2. 一律使用 `R0` 预置的各自专属临时账号/租户（`R5` 独占临时租户执行停用/改密/撤权），严禁修改 `DEMO_TENANT` / `DEMO_TENANT_B` 基线数据或演示核心账号密码；
  3. 浏览器验收（`R7`、`R8`）各自使用独立无痕 Chromium `user-data-dir`，不共享 `localStorage`/Cookie；
  4. 只验不改业务源码与配置，不提交 Git commit。

---

## 验收任务总表

### 阶段 0：隔离测试环境搭建与前置探针（主任务独占，串行）

- [x] **R0**（主任务｜~4m，已完成 2026-12-30 16:43）：确认 `../cxl-ai-copilot-kit` 零脏改动且本地产物就绪；拉起隔离 MySQL(`:18801`) 与 Redis(`:18802`)，执行 Flyway 31 表 + 导入 `demo_seed.sql`，预置 `R2`–`R8` 专属账号与 `R5` 专属临时租户 `ACC_AI_RETEST_T5`（SQL 实查真实 ID 写入 `/private/tmp/dms-airetest/creds.env`）；打包并启动主后端(`:18803`, Redis DB 0，对齐 `MOBILE_HMAC_SALT` 与 `DMS_CORS_ALLOWED_ORIGIN_PATTERNS=http://127.0.0.1:18804`)、低限流后端(`:18805`, Redis DB 1)、隔离前端(`:18804`) 并记录专属 PID；探针验证：健康就绪、分销商 T1 登录 `200`、带 `Origin: http://127.0.0.1:18804` 登录 `200`、`/.well-known/oauth-authorization-server` `200`、真实隔离库 `mvn -pl dms-app -am test -Dgroups=integration` 回归。

### 阶段 1：独立集成复测与大范围回归（8 项均委派 `codex`，拆任务不限并发，执行最大 5 并发，不开新工作树）

| 状态 | 编号 | 优先级 | 目标实例 | 对应闭环缺陷 / 回归范围 | 验收子任务名称 | 预估时长 | 难度分 | 委派智能体 | Spec |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| [x] | R1 | P0 | 只读源码/库 | Low-4 + B1–B6 合规回归 | 静态红线、`DistributorReadFacadeImpl` 标准分页、双 Advice 回归与门禁基线审计 | 4 分钟 | 2 | `codex` | [R1](2026-12-30-cxl-ai-copilot-kit-retest-acceptance-specs/R1-static-low4-and-gate-audit.md) |
| [x] | R2 | P0 | `:18803` | **High D1** + **Medium D2** + L0 回归 | 应用内帮助助手（L0）语义状态码、SSE JSON 异常、平台端受众严格隔离与离线持久化复验 | 5 分钟 | 2 | `codex` | [R2](2026-12-30-cxl-ai-copilot-kit-retest-acceptance-specs/R2-assistant-d1-d2-and-sse-retest.md) |
| [x] | R3 | P0 | `:18803` | **High D1** + **High D-A7-02** + OAuth 回归 | 外部 Agent OAuth 2.1 异常语义状态码、19 位字符串 `grant.id` 无损撤销与 PKCE 轮换复验 | 5 分钟 | 3 | `codex` | [R3](2026-12-30-cxl-ai-copilot-kit-retest-acceptance-specs/R3-oauth-d1-and-grant-id-string-retest.md) |
| [x] | R4 | P0 | `:18803` | **High D1** + MCP/REST 大范围回归 | MCP `/mcp` & 薄 REST 越权/超限语义状态码、5 业务域代表工具、跨租户/PII/审计回归 | 5 分钟 | 3 | `codex` | [R4](2026-12-30-cxl-ai-copilot-kit-retest-acceptance-specs/R4-mcp-rest-d1-and-tools-regression.md) |
| [x] | R5 | P0 | `:18803`（独占临时租户） | **High D1** + 5 类熔断回归 | 五类秒级熔断（租户停用 suggestions 403、撤销、改密、停用、RBAC 实时回收）复验 | 5 分钟 | 3 | `codex` | [R5](2026-12-30-cxl-ai-copilot-kit-retest-acceptance-specs/R5-circuit-breaker-d1-retest.md) |
| [x] | R6 | P0 | `:18805`（独占 Redis DB 1） | **High D1 / D-A7-01** + 三类限流 | 真实 Redis 三类 429 限流（Agent 工具 `429 + Retry-After`、助手 429、DCR 429 与 DB 隔离）复验 | 4 分钟 | 2 | `codex` | [R6](2026-12-30-cxl-ai-copilot-kit-retest-acceptance-specs/R6-redis-ratelimit-429-d1-retest.md) |
| [x] | R7 | P0 | `:18804`（无痕上下文 A） | **Medium D-A8-01** + 抽屉回归 | 真实浏览器帮助助手双通道受众隔离（平台 0 `/tenant/*` 路由卡片）、离线 SSE 与 HIG 复验 | 5 分钟 | 3 | `codex` | [R7](2026-12-30-cxl-ai-copilot-kit-retest-acceptance-specs/R7-browser-assistant-d2-isolation-retest.md) |
| [x] | R8 | P0 | `:18804`（无痕上下文 B） | **High D-A9-01** + Low-1 + Low-2 + 审计 | 真实浏览器 `/oauth/consent` 标签、`/tenant/profile/agent-grants` 19 位 ID 撤销与 1440×900 列宽、操作日志 `agent` 筛选复验 | 5 分钟 | 3 | `codex` | [R8](2026-12-30-cxl-ai-copilot-kit-retest-acceptance-specs/R8-browser-oauth-grants-revoke-and-layout-retest.md) |

### 阶段 2：汇总判定、质量登记与隔离环境彻底销毁（主任务独占，串行）

- [x] **R9**（主任务｜已完成 2026-12-30 17:09）：汇总 `R1`–`R8` 断言与缺陷定级（判定 **Passing / Failing**）；按专属 PID 停止 `:18803`/`:18804`/`:18805`，销毁隔离 MySQL/Redis 容器与 `/private/tmp/dms-airetest`，核验端口 `18801`–`18805` 0 监听与容器 0 残留；登记实测证据至 `docs/QUALITY_SCORE.md` 与 `AGENTS.md`，归档本验收计划并评论 Draft PR `#25`。

---

## 验证与判定标准

- **Passing**：`0` Blocker / `0` High / `0` Medium 缺陷；D1、D-A7-02/D-A9-01、D2/D-A8-01 与 Low-1/Low-2/Low-4 在真实隔离环境全部验证闭环，大范围回归通过，隔离环境与临时数据 `0` 残留。
- **Failing**：发现任一未修复或新引入的 Blocker / High / Medium 真实产品缺陷，完整保留请求/响应/DB/截图复现证据，整体保持 `Failing` 并进入下一轮缺陷修复。

---

## 主任务巡检台账与 25 / 30 分钟熔断治理协议

1. **派发即登记台账**：每派发一个 `codex` 子任务，立即在下表登记 `dispatchId / sessionId`、验收范围、难度分、`startedAt` 与状态。
2. **每 5 分钟在主任务对话内巡检**：严禁派完就结束回合、严禁无超时死等；每 5 分钟核对所有在途 `codex` 子任务进度、已运行时长与隔离端口 `:18801`–`:18805` 健康状态，直接发在主任务对话里并同步写入巡检日志。
3. **第 25 分钟预警交接**：单任务运行满 25 分钟仍未完成时，主任务立即发送预警交接指令，要求子智能体停止新用例，将已完成断言、证据与剩余未测项写入对应 Spec 的「已完成记录」节。
4. **第 30 分钟硬熔断（停止 + 强制留痕 + 再拆细）**：满 30 分钟强制停止；停止前确保已完成工作已写入对应 Spec「已完成记录」（未回报由主任务按输出代为补齐），随后仅对剩余未完成部分**再拆细**重派，绝不重复执行已完成用例。

---

## 运行台账与巡检日志

### 运行台账（派发即登记）

| 任务编号 | dispatchId / sessionId | 验收范围 | 委派智能体（难度） | startedAt | 状态 | 断言统计 / 备注 |
| --- | --- | --- | --- | --- | --- | --- |
| R1 | ctx_68e42cd2349c / task_04d79324c6d6 | 静态合规/Low-4/双 Advice/门禁基线 | `codex`（2） | 2026-12-30 16:44 → 16:52 完成 | Passed | 18 PASS / 0 FAIL / 1 Observation；kit 零脏改动、diff 29 文件 0 越界、Low-4 `.last(` 0 处、0 SQL 拼接/跨模块 Mapper/硬编码密钥、Schema 31 表、知识包 chunks=98、B6 报告 31/31；观察：Spec 所写知识包路径为 `dms-app/src/main/resources/knowledge-bundle/...` 而非 `dms-assistant/.../knowledge/...`，无产品缺陷；只读约束未重跑 Maven |
| R2 | ctx_6e8ef13b22bc / task_07ed8aa0adc4 | 帮助助手 L0 D1/D2/SSE/持久化 | `codex`（2） | 2026-12-30 16:44 → 16:51 完成 | Passed | 43 PASS / 0 FAIL；D1 异常语义状态码/SSE 非空 JSON/4xx 无 ERROR 堆栈与 D2 平台端严格 PLATFORM 受众隔离闭环通过；5 个自建会话已清理 |
| R3 | ctx_4d157614afca / task_82a1845531f8 | OAuth 2.1 D1/19位字符串 grant.id/PKCE | `codex`（3） | 2026-12-30 16:44 → 16:53 完成 | Passed | 58 PASS / 0 FAIL；D1 语义状态码、19 位字符串 `grant.id` 无损撤销、OAuth 2.1 发现/PKCE/刷新轮换/跨租户拒绝全部闭环；观察：Spec 路径笔误、DCR 客户端无删除 API（2 个 `retest-r3` 客户端保留、grant 全 REVOKED，待 R9 销毁） |
| R4 | ctx_6da0c81406f7 / task_5d7cb1675e1f | MCP/REST D1/5 域工具/跨租户/PII/审计 | `codex`（3） | 2026-12-30 16:44 → 17:02 完成 | Passed | 108 PASS / 0 FAIL；High D1 语义状态码（0 处 500）、MCP/REST 5 域 13 工具真数据、跨租户 0 泄漏、PII 脱敏、`cmn_audit_log`（`channel=agent`）与清理均通过；Observation：pageSize 参数被忽略、AGENT_TOOL 审计 detail 中 grantId 为空、DCR 客户端无删除 API（14 个 grant 全 REVOKED 且旧 Token 401、会话 0 残留） |
| R5 | ctx_bc77f7800d1d / task_44ecb162c7dd | 五类秒级熔断（含 D1 租户停用 403） | `codex`（3） | 2026-12-30 16:44 → 16:56 完成 | Passed（含 4 条 Low 口径观察） | 37 PASS / 4 FAIL；5 类熔断全部生效（撤销/改密/停用/RBAC 实时回收均 401/403 非 500，D1 租户停用 suggestions 与 chat/stream 返回语义化 401 JSON `code=40100`、无 500、无 ERROR 堆栈、fail-closed）；4 条 FAIL 均为「停用租户返回 401 vs R5 字面 403」：Agent 路径 `/mcp` 与 `/api/agent/tools` 的 401 与仓内既定单测 `AgentMcpOAuthSecurityTest` 一致，助手路径 401 属口径偏差；协调员裁决：D1「非 500 语义状态码」闭环成立，记为 **Low/Observation（状态码口径 401 vs 403）**，不构成 High/Medium 产品缺陷，不阻塞；tenant 920/账号/角色/grant/会话已恢复清理，4 个 `r5-retest-*` DCR 客户端待 R9 销毁 |
| R6 | ctx_9d9ff93aacb9 / task_52b9e1a47050 | 三类真实 Redis 429（含 D1 Agent 429） | `codex`（2） | 2026-12-30 16:51 → 17:00 完成 | Passed | 44 PASS / 0 FAIL；`:18805`/Redis DB1 上 DCR 3×201→429、REST 工具 3×200→429 `code=42900`+`Retry-After: 60`、MCP tools/call 3×200→429、助手 SSE 3×200→429 JSON；19 位字符串 grant.id 撤销 200 REVOKED；DB1 限流键与 TTL 真实写入、DB0 0 污染；High D1/D1-A7-01 闭环；2 个 grant 已撤销、3 个会话删除，3 个 `retest-r6-*` DCR 客户端待 R9 销毁 |
| R7 | ctx_7c489249fd14 / task_079e858c29f6 | 浏览器帮助助手 D-A8-01 平台隔离与 HIG | `codex`（3） | 2026-12-30 16:52 → 17:07 完成 | Passed | 79 PASS / 0 FAIL；独立无痕 Chrome 1440×900 平台/租户双端：平台提平台问题与 2 个租户业务问题均 0 条 `/tenant/*` 路由卡片、0 条 `/tenant/*` 正文链接、0 条 TENANT 文档引用，点击路由留在 `/platform/*` 不跳 `/tenant/login`（D-A8-01 闭环）；租户端仅 `/tenant/*` 路由、离线 SSE、反馈与历史恢复持久化、0 console.error/pageerror/5xx；3 个自建会话已软删除清理 |
| R8 | ctx_25a6094d49d2 / task_977e3d53b229 | 浏览器授权页/19位 ID 撤销/1440px 列宽/审计 | `codex`（3） | 2026-12-30 16:54 → 17:06 完成 | Passed | 33 PASS / 0 FAIL；`/oauth/consent` 5 域中文标签与 `DmsAgentDomains` 一致（Low-1 闭环）、PKCE 换码 + MCP 工具调用审计；1440×900 表格 `scrollWidth=1145<=clientWidth=1145` 状态与操作列无遮挡（Low-2 闭环）；撤销请求 19 位 `grantId=2138199796315086850` 与库逐位一致、返回 200、旧 Token `/mcp` 401（D-A9-01 闭环）；操作日志 `agent` 筛选、`console.error`/`pageerror`/5xx 均 0；观察：管理员所属账号显示 `-`、OPERATOR 角色含 `iam:user:read` 致成员视角同为管理员布局、无 `iam:user:read` 的严格非管理员视角未单独观测、3 个 `retest-r8-*` DCR 客户端待 R9 销毁 |
| R9 | 主任务 | 汇总判定/质量登记/环境销毁 | - | 2026-12-30 17:08 → 17:09 完成 | Done | 判定 **Passing**；424 断言 420 PASS / 4 FAIL（R5 Low 口径观察）；`QUALITY_SCORE.md`/`AGENTS.md`/`PLANS.md` 更新，计划与 8 份 Spec 归档，PR #25 评论；隔离环境销毁并核验 0 残留 |

### 巡检日志

| 巡检时间 | 触发方式 | 在途任务与已运行时长 | 核对结果 | 处置动作 |
| --- | --- | --- | --- | --- |
| 2026-12-30 16:43 | R0 环境验证 | R0 约 3 分钟 | MySQL `:18801`（`ld-distro-dms-airetest-mysql`）Flyway V1 31 表 + `demo_seed.sql` 1040 单 + 13 个 `retest_*` 账号与临时租户 `ACC_AI_RETEST_T5`(920)；Redis `:18802`（`ld-distro-dms-airetest-redis`）；主后端 `:18803` 与低限流 `:18805` 6 秒就绪；前端 `:18804` 200、`/.well-known/oauth-authorization-server` 200（issuer `http://127.0.0.1:18804`）；分销商 T1 登录 200、带 `Origin: http://127.0.0.1:18804` 登录 200（已配置 CORS 白名单）、经 `:18804` 登录 200；独立库 `mvn -B -ntp -pl dms-app -am test -Dgroups=integration` 43/43 BUILD SUCCESS | 挂下一轮 5 分钟计时 |
| 2026-12-30 17:07 | 5 分钟计时巡检（R7/R8 回报） | R7 约 15 分钟（17:07 完成）、R8 约 13 分钟（17:06 完成） | R7 79 PASS / 0 FAIL、R8 33 PASS / 0 FAIL；全部 R1–R8 完成，无未修复 High/Medium；`:18803`/`:18804` 200；进入 R9 汇总 | 未满 25 分钟，无熔断；启动 R9 |
| 2026-12-30 17:05 | 5 分钟计时巡检 | R7 约 13 分钟；R8 约 11 分钟 | R7/R8 均 live/working；R4/R6 已完成（108/44 PASS）；`:18803`/`:18804` 200；工作区仅 6 份 Spec 记录修改 | 未满 25 分钟，不干预；续挂下一轮 5 分钟计时 |
| 2026-12-30 16:59 | 5 分钟计时巡检 | R4 约 15 分钟；R6 约 8 分钟；R7 约 7 分钟；R8 约 5 分钟 | R4/R6/R7/R8 均 live/working；R5 已完成（37 PASS / 4 FAIL，Low 口径观察）；`:18803`/`:18805`/`:18804` 均 200；工作区仅验收 Spec/计划文档修改 | 未满 25 分钟，不干预；续挂下一轮 5 分钟计时 |
| 2026-12-30 16:54 | 5 分钟计时巡检 | R4/R5 约 10 分钟；R6 约 3 分钟；R7 约 2 分钟；R8 约 0 分钟 | R4–R8 均 live/working；R1–R3 已 Passed（18/58/43 PASS）；`:18803`/`:18805`/`:18804` 均 200 | 未满 25 分钟，不干预；续挂下一轮 5 分钟计时 |
| 2026-12-30 16:49 | 5 分钟计时巡检 | R1–R5 约 5 分钟 | R1–R5 均 state=ready/liveness=live/activity=working；`:18803`/`:18805` 200、`:18804` 200；工作区暂无未提交改动 | 未满 25 分钟，不干预；续挂下一轮 5 分钟计时 |
| 2026-12-30 16:44 | R1–R5 派发登记 | R1–R5 约 0 分钟 | 5 项 `worker-start` 回执全部 `ok:true`、`state=ready`（`codex`） | 已登记台账并挂下一轮 5 分钟计时 |

---

## 结果（完成时填写）

- **实际结果**：**Passing**。
  - 断言统计：8 项独立复测合计 **424 条断言：420 PASS / 4 FAIL**。分项：R1 18 PASS / 0 FAIL（+1 Observation）；R2 43/0；R3 58/0；R4 108/0（+3 Observation）；R5 37 PASS / 4 FAIL（4 条均为「租户停用返回 401 vs R5 字面 403」，见下）；R6 44/0；R7 79/0；R8 33/0。
  - 判定依据：按本计划判定标准，`0` Blocker / `0` High / `0` Medium 真实产品缺陷；首轮 **High D1、High D-A7-02 = D-A9-01、Medium D2 = D-A8-01** 与 **Low-1 / Low-2 / Low-4** 及大范围回归均在真实隔离环境验证闭环；隔离环境与临时数据销毁后 `0` 残留。R5 的 4 条字面 `403` 断言因实际返回语义化 `401`（首轮 `500` 已消除、非空 JSON、无 ERROR 堆栈、fail-closed、0 数据泄漏，且 Agent 路径 `401 invalid_token` 与仓内既定单测 `AgentMcpOAuthSecurityTest` 一致）经协调员裁决归为 **Low 口径观察**，不构成 Blocker/High/Medium，不阻塞 Passing；如实保留 4 FAIL 计数。
- **验证证据**：
  - **High D1（异常语义映射）**：R2（匿名/分销商/错误参数/不存在会话 400/401/403/404 非 500，`POST /api/assistant/chat/stream` 在 `Accept: text/event-stream` 下抛 `AiException` 返回非空 `application/json`，4xx 无 ERROR 堆栈）；R3（OAuth 发现/授权/授权管理异常 4xx 语义状态码 + 19 位字符串 `grant.id` 无损撤销）；R4（MCP `/mcp` 与薄 REST 越权/超限/参数错误 403/400/404，0 处 500）；R5（5 类秒级熔断，租户停用 suggestions 与 chat/stream 返回语义化 `401` JSON `code=40100`、无 500）；R6（Agent 工具第 4 次调用 `429 + Retry-After: 60` + `code=42900`，MCP `tools/call` 429，助手 SSE 429 JSON）；R8（浏览器 0 个 5xx）。
  - **High D-A7-02 = D-A9-01（19 位 grant.id 精度）**：R3 `GET /api/agent/grants` 返回 `"id":"2138..."` 字符串并可精确撤销；R6 字符串 ID 撤销 `200 REVOKED`；R8 浏览器点击撤销 `grantId=2138199796315086850` 与 DB 逐位一致，`200` + UI 已撤销 + 旧 Token `/mcp` `401`。
  - **Medium D2 = D-A8-01（平台端 audience 隔离）**：R2 平台 API 提租户问题返回 0 条 `/tenant/*` 路由、0 条 TENANT 文档；R7 浏览器平台端提问平台问题与 2 个租户业务问题均 0 条 `/tenant/*` 路由卡片/正文链接/TENANT 文档引用，点击路由留在 `/platform/*` 不跳 `/tenant/login`；租户端仅 `/tenant/*` 路由。
  - **Low-1 / Low-2 / Low-4**：R8 `/oauth/consent` 5 个业务域中文标签与 `DmsAgentDomains` 完全一致；1440×900 已授权应用表格 `scrollWidth=1145 <= clientWidth=1145`，状态与操作列无遮挡；R1 `DistributorReadFacadeImpl` 全文 `.last(` 0 处、改用 `Page` + `selectPage`。
  - **大范围回归**：R1 静态红线（kit 零脏改动、diff 29 文件 0 越界、Schema 31 表、知识包 chunks=98、B6 报告 31/31）；R2 助手双通道/SSE/持久化/反馈/软删除；R3 OAuth 2.1 发现/DCR/PKCE S256/轮换/跨租户拒绝；R4 MCP/REST 5 域 13 工具真数据、跨租户 0 泄漏、PII 脱敏、`cmn_audit_log`（`channel=agent`）；R6 三类 Redis 429 与 DB1 限流键、DB0 0 污染；R7/R8 真实浏览器 4 个新增交互面、0 console.error/pageerror/5xx；`mvn -pl dms-app -am test -Dgroups=integration` 43/43；R0 分销商 T1 登录 200、带 `Origin` 登录 200、`/.well-known/oauth-authorization-server` 200。
- **与计划的偏差**：
  - R5 Spec 字面要求停用租户 `403`，实际实现与既有单测为 `401`（`40100 Unauthenticated principal` / `401 invalid_token`），协调员裁决为 Low 口径观察并保留 4 FAIL 计数；建议后续统一 `/api/assistant/*` 与 `/api/tenant/**` 停用租户口径（`401` vs `403/40302`）。
  - R1 发现 Spec 所写知识包路径 `dms-assistant/src/main/resources/knowledge/knowledge-bundle.json.gz` 实际位于 `dms-app/src/main/resources/knowledge-bundle/knowledge-bundle.json.gz`（文档笔误，非产品缺陷）。
  - R7 使用 `codex` 独立无痕 Chrome 通过 Playwright；R8 观察项：`OPERATOR` 角色含 `iam:user:read` 致成员视角与管理員布局相同，未单独观测无 `iam:user:read` 的严格非管理员视角。
  - 环境按计划显式配置 `MOBILE_HMAC_SALT` 对齐 demo 种子与 `DMS_CORS_ALLOWED_ORIGIN_PATTERNS=http://127.0.0.1:18804`，分销商登录与带 Origin 浏览器请求一次通过。
- **遗留技术债 / 观察项（均非阻塞）**：
  - Low：停用租户状态码口径（401 vs 403）统一（见上）。
  - Observation（R4）：`pageSize` 参数被忽略；`AGENT_TOOL` 审计 detail 中 `grantId` 为空；DCR 客户端无删除 API。
  - Observation（R8）：管理员视角「所属账号」列显示 `-`（kit 公共 DTO 未暴露 owner，非目标观察）；`OPERATOR` 角色含 `iam:user:read`；DCR 客户端无删除 API（`retest-r3/r5/r6/r8` 客户端行随环境销毁）。
  - Observation（R1/R3）：R1 Spec 知识包路径笔误；R3 Spec 路径笔误。
  - 未测边界：真实外网 LLM API/限流压测、非 Chromium 浏览器与无障碍专项、真实 `192.168.0.200` 生产机部署、13 工具次要参数笛卡尔积、60s 限流窗口滚动后配额恢复。
- **隔离环境清理核验（2026-12-30 17:09）**：按 PID 停止 `:18803`/`:18805`/`:18804`/`:8080` 进程（`ps` 残留 0）；`docker rm -f ld-distro-dms-airetest-mysql ld-distro-dms-airetest-redis` 成功；删除 `/private/tmp/dms-airetest` 后目录不存在；`lsof` 核验端口 `18801`–`18805` 与 `8080` 监听数均为 0；`docker ps -a` 名称含 `aiacc`/`airetest` 的容器 0 个。
- **证据说明**：过程证据（请求/响应 JSON、截图、日志）落盘于 `/private/tmp/dms-airetest/R*`，随 R9 销毁；关键结论、断言明细与复现命令已回写至 8 份 Spec 的「已完成记录」及 `docs/QUALITY_SCORE.md`。
