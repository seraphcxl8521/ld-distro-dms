# `cxl-ai-copilot-kit` 全量接入独立集成验收计划（Issue #24 / PR #25）

- **状态**：Active（验收计划已确认并建档，尚未启动环境与验收执行）
- **创建日期**：2026-12-30
- **关联 Issue**：[#24 feat(ai): 全量接入 cxl-ai-copilot-kit（应用内帮助助手、构建期知识包与外部 Agent MCP / OAuth 2.1 网关）](https://github.com/seraphcxl8521/ld-distro-dms/issues/24)
- **关联 Draft PR**：[#25 feat(ai): 全量接入 cxl-ai-copilot-kit（应用内帮助助手、知识包与外部 Agent MCP / OAuth 2.1 网关） (#24)](https://github.com/seraphcxl8521/ld-distro-dms/pull/25)
- **主协调者**：主任务（独占管理与维护隔离测试环境、台账登记、主任务对话内 5 分钟巡检、25/30 分钟熔断及最终汇总销毁）
- **独立验收执行体**：全部验收子任务委派 **`codex` 智能体** 独立执行（只验不改源码、不提交业务代码、绝不动测试环境）
- **验收工作树**：`/Volumes/Data_Mac/Workspace/orca/workspaces/ld-distro-dms/接入AI-copilot`
- **验收分支**：`seraphcxl8521/接入AI-copilot`（基线 `fb83565`）
- **子任务 Spec 目录**：`docs/exec-plans/active/2026-12-30-cxl-ai-copilot-kit-acceptance-specs/`（9 份：`A1`–`A9`）
- **关联文档**：[已完成实现计划](../completed/2026-12-30-cxl-ai-copilot-kit-integration.md)、[ADR 015](../../design-docs/015-cxl-ai-copilot-kit-integration.md)、[SECURITY.md](../../SECURITY.md)、[FRONTEND.md](../../FRONTEND.md)、[DESIGN.md](../../DESIGN.md)、[RELIABILITY.md](../../RELIABILITY.md)、[QUALITY_SCORE.md](../../QUALITY_SCORE.md)

---

## 验收目标与大范围覆盖边界

对 Issue #24 / Draft PR #25 全量接入 `cxl-ai-copilot-kit` 的实现代码（10 模块后端、`V1` 31 表、构建期帮助知识包、应用内帮助助手 L0、外部 Agent MCP / OAuth 2.1 网关与 13 个 L1 只读工具、`frontend-admin` 新增 4 个交互面、Nginx/Docker BuildKit 配置与权威文档）在真实 MySQL 8.0 + Redis 7 + 独立无痕 Chromium 浏览器环境下执行大范围独立黑盒集成验收。

- **独立验收原则**：`codex` 子任务**只验不改代码、不提交 Git commit、绝对不动测试环境**，只输出结构化断言、实测证据与缺陷清单。
- **大范围边界（不要求全覆盖）**：
  - 覆盖静态合规与 10 模块边界、Schema 31 表与知识包门禁、应用内帮助助手双通道隔离/离线 POST SSE/MySQL 持久化、OAuth 2.1/PKCE/DCR/轮换撤销、MCP `/mcp` & 薄 REST `/api/agent/tools`、13 个 L1 只读工具真数据与权限/业务域裁剪、跨租户隔离、PII 脱敏、5 类秒级熔断、三类真实 Redis 429 限流、`cmn_audit_log`（`channel='agent'`）落库与全部 4 个新增前端页面真实浏览器交互；
  - 不测真实外网收费 LLM API 压测、不做非 Chromium 跨浏览器与无障碍专项、不在真实 `192.168.0.200` 生产机部署、不对 13 工具次要参数做笛卡尔积穷举。

---

## 并行拆分判断与测试环境防冲突红线

- **可并行性判断**：高度可并行。**拆任务不设并发限制**，按职责与环境隔离边界拆细为 **9 个 4–6 分钟独立验收子任务（`A1`–`A9`）**；执行期由主任务按 **固定最大 5 并发流水线调度**（`A0` 环境就绪后开局先拉 5 项，每完成 1 项即补位下一项，全部完成后由主任务执行 `A10` 汇总与环境销毁）。
- **超限 / 4 分二次拆细记录**：
  1. 原「后端应用内助手 + 外部 Agent OAuth/MCP + 13 工具 + 熔断 + 限流全链路集成验收」（初评 4 分 / 35 分钟）→ 拆细为 `A2`（5 分钟 / 2 分）、`A3`（5 分钟 / 3 分）、`A4`（5 分钟 / 3 分）、`A5`（5 分钟 / 3 分）、`A6`（5 分钟 / 3 分）、`A7`（4 分钟 / 2 分）。
  2. 原「真实浏览器新增全部 AI 界面端到端验收」（初评 4 分 / 15 分钟）→ 拆细为 `A8`（6 分钟 / 3 分）与 `A9`（6 分钟 / 3 分）。
- **主任务独占管理测试环境（子智能体严禁动环境、防错杀组件）**：
  - 隔离 MySQL 8.0 容器：`127.0.0.1:18801`（`ld-distro-dms-aiacc-mysql`，Flyway `V1` 31 表 + `demo_seed.sql` + `A0` 预置 `acc_ai_a2`..`a9` 专属账号与 `ACC_AI_TMP_T6` 临时租户，凭据存 `/private/tmp/dms-aiacc/creds.env`，不入库）
  - 隔离 Redis 7 容器：`127.0.0.1:18802`（`ld-distro-dms-aiacc-redis`，**DB 0** 供主后端实例、**DB 1** 专供低限流实例，限流桶物理隔离）
  - 隔离后端主实例：`127.0.0.1:18803`（连 Redis DB 0，默认限流 10/30/30 per min，关闭 Outbox 调度，`DMS_AI_API_KEY` 留空测试离线 BM25，配置测试 32B+ `JWT_SECRET`、`ISSUER=http://127.0.0.1:18804`、`DCR_ENABLED=true`，专属 PID）
  - 隔离后端低限流实例：`127.0.0.1:18805`（连 Redis DB 1，低限流 3/3/3 per min，**专供 `A7` 独占触发 `429 + Retry-After`**，专属 PID）
  - 隔离前端实例：`127.0.0.1:18804`（`frontend-admin` Vite 代理协议路径 → `:18803`，不代理 `/oauth/consent`，专属 PID）
- **子智能体（`codex`）环境铁律**：
  1. 严禁执行 `docker`、`kill`/`pkill`/`killall`、`make demo-up` 或启停/重启任何服务进程，严禁 `FLUSHDB`/清空整表；
  2. 一律使用 `A0` 预置的各自专属临时账号/租户，严禁修改 `DEMO_TENANT` / `DEMO_TENANT_B` 演示基线数据或核心演示账号密码；
  3. 浏览器验收（`A8`、`A9`）各自使用独立无痕 Chromium `user-data-dir`，不共享 `localStorage`/Cookie；
  4. 全部验收子任务**不开新工作树**，在主工作树只读执行（仅回写自己专属 Spec 文件的「已完成记录」节，零文件重叠）。

---

## 验收任务总表

### 阶段 0：隔离测试环境搭建与前置探针（主任务独占，串行）

- [ ] **A0**（主任务｜~4m）：确认 `../cxl-ai-copilot-kit` 本地产物就绪；拉起隔离 MySQL(`:18801`) 与 Redis(`:18802`)，执行 Flyway 31 表 + 导入 `demo_seed.sql`，预置 `A2`–`A9` 专属账号与 `A6` 专属临时租户写入 `/private/tmp/dms-aiacc/creds.env`；打包并启动主后端(`:18803`, Redis DB 0)、低限流后端(`:18805`, Redis DB 1)、隔离前端(`:18804`) 并记录专属 PID；完成健康探针、生产 Fail-Fast 拒启探针、Nginx `/oauth/consent` 防劫持探针与真实库 `make verify-integration`。

### 阶段 1：大范围独立集成验收（9 项均委派 `codex`，拆任务不限并发，执行最大 5 并发，不开新工作树）

| 状态 | 编号 | 优先级 | 目标实例 | 验收子任务名称 | 预估时长 | 难度分 | 委派智能体 | Spec |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| [ ] | A1 | P0 | 只读源码/库 | 静态合规、10 模块边界、Schema/知识包与文档审计 | 4 分钟 | 2 | `codex` | [A1](2026-12-30-cxl-ai-copilot-kit-acceptance-specs/A1-static-boundary-schema-and-knowledge.md) |
| [ ] | A2 | P0 | `:18803` | 应用内帮助助手（L0）双通道隔离、离线 SSE 与持久化 | 5 分钟 | 2 | `codex` | [A2](2026-12-30-cxl-ai-copilot-kit-acceptance-specs/A2-assistant-dual-channel-sse-and-store.md) |
| [ ] | A3 | P0 | `:18803` | 外部 Agent OAuth 2.1 发现、受控 DCR、PKCE 与轮换撤销 | 5 分钟 | 3 | `codex` | [A3](2026-12-30-cxl-ai-copilot-kit-acceptance-specs/A3-oauth-discovery-dcr-pkce-and-revoke.md) |
| [ ] | A4 | P0 | `:18803` | MCP `/mcp` & 薄 REST 协议 + L1 工具组 A（7 工具） | 5 分钟 | 3 | `codex` | [A4](2026-12-30-cxl-ai-copilot-kit-acceptance-specs/A4-mcp-rest-and-tools-group-a.md) |
| [ ] | A5 | P0 | `:18803` | L1 工具组 B（6 工具）、跨租户隔离、PII 脱敏与审计落库 | 5 分钟 | 3 | `codex` | [A5](2026-12-30-cxl-ai-copilot-kit-acceptance-specs/A5-tools-group-b-isolation-pii-audit.md) |
| [ ] | A6 | P1 | `:18803` | 秒级熔断与权限实时回收黑盒验收 | 5 分钟 | 3 | `codex` | [A6](2026-12-30-cxl-ai-copilot-kit-acceptance-specs/A6-circuit-breaker-and-realtime-rbac.md) |
| [ ] | A7 | P1 | `:18805`（独占 DB 1） | 真实 Redis 三类限流（`429 + Retry-After`）黑盒验收 | 4 分钟 | 2 | `codex` | [A7](2026-12-30-cxl-ai-copilot-kit-acceptance-specs/A7-redis-ratelimit-429.md) |
| [ ] | A8 | P1 | `:18804`（无痕浏览器） | 真实浏览器应用内帮助助手双通道与 Apple HIG 视觉 | 6 分钟 | 3 | `codex` | [A8](2026-12-30-cxl-ai-copilot-kit-acceptance-specs/A8-browser-assistant-drawer-and-hig.md) |
| [ ] | A9 | P1 | `:18804`（无痕浏览器） | 真实浏览器 OAuth 授权页、已授权应用与操作日志筛选 | 6 分钟 | 3 | `codex` | [A9](2026-12-30-cxl-ai-copilot-kit-acceptance-specs/A9-browser-oauth-consent-grants-audit.md) |

### 阶段 2：汇总判定、质量登记与隔离环境彻底销毁（主任务独占，串行）

- [ ] **A10**（主任务｜~3m）：汇总 `A1`–`A9` 断言与缺陷定级（判定 **Passing / Failing**）；按专属 PID 停止 `:18803`/`:18804`/`:18805`，销毁隔离 MySQL/Redis 容器与 `/private/tmp/dms-aiacc`，核验端口 `18801`–`18805` 0 监听与容器 0 残留；登记实测证据至 `docs/QUALITY_SCORE.md`，归档验收计划并评论 Draft PR `#25`。

---

## 验证与判定标准

- **Passing**：0 Blocker / 0 High / 0 Medium 缺陷，全部核心黑盒与静态断言通过，隔离环境与临时数据 0 残留。
- **Failing**：发现任一 Blocker / High / Medium 真实产品缺陷，完整保留请求/响应/DB/截图复现证据，整体判定 `Failing`，进入缺陷修复与定向复测。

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
| _待启动_ | - | - | - | - | Pending | 验收计划已确认并建档，尚未启动环境与执行 |

### 巡检日志

| 巡检时间 | 触发方式 | 在途任务与已运行时长 | 核对结果 | 处置动作 |
| --- | --- | --- | --- | --- |
| _待启动_ | - | - | - | 尚未派发验收子任务 |

---

## 结果（完成时填写）

- 最终判定：待执行
- 断言统计：待执行
- 缺陷清单与定级：待执行
- 隔离环境清理核验：待执行
