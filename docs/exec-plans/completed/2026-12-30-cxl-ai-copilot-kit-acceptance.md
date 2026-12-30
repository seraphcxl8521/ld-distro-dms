# `cxl-ai-copilot-kit` 全量接入独立集成验收计划（Issue #24 / PR #25）

- **状态**：Completed（2026-12-30，A0–A10 全部执行；最终判定 **Failing**，进入缺陷修复与定向复测）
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

- [x] **A0**（主任务｜~4m，已完成 2026-12-30 15:33）：隔离 MySQL `:18801`（Flyway V1 31 表 + demo_seed 1040 单 + 12 个 `acc_ai_*` 账号与 `ACC_AI_TMP_T6` 临时租户）与 Redis `:18802`（DB0 主实例 / DB1 低限流）就绪；主后端 `:18803` 与低限流后端 `:18805`（prod profile，`/actuator/health/readiness`=200，DB0/DB1 键已分别写入），隔离前端 `:18804`（`/.well-known/oauth-authorization-server` 200，issuer=`http://127.0.0.1:18804`）；生产 Fail-Fast 探针 exit=1 且报「生产环境启用 OAuth 时必须注入至少 32 字节的非占位密钥」；Nginx 渲染模板 `nginx -t` 通过、`/oauth/consent` 返回本地 200、`/.well-known/oauth-authorization-server` 反代 200；真实隔离库 `make verify-integration` 等价命令 `mvn -pl dms-app -am test -Dgroups=integration` 43/43 通过（独立库 `ld_distro_dms_it`）；凭据与只读查询辅助脚本位于 `/private/tmp/dms-aiacc/`。：确认 `../cxl-ai-copilot-kit` 本地产物就绪；拉起隔离 MySQL(`:18801`) 与 Redis(`:18802`)，执行 Flyway 31 表 + 导入 `demo_seed.sql`，预置 `A2`–`A9` 专属账号与 `A6` 专属临时租户写入 `/private/tmp/dms-aiacc/creds.env`；打包并启动主后端(`:18803`, Redis DB 0)、低限流后端(`:18805`, Redis DB 1)、隔离前端(`:18804`) 并记录专属 PID；完成健康探针、生产 Fail-Fast 拒启探针、Nginx `/oauth/consent` 防劫持探针与真实库 `make verify-integration`。

### 阶段 1：大范围独立集成验收（9 项均委派 `codex`，拆任务不限并发，执行最大 5 并发，不开新工作树）

| 状态 | 编号 | 优先级 | 目标实例 | 验收子任务名称 | 预估时长 | 难度分 | 委派智能体 | Spec |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| [x] | A1 | P0 | 只读源码/库 | 静态合规、10 模块边界、Schema/知识包与文档审计 | 4 分钟 | 2 | `codex` | [A1](2026-12-30-cxl-ai-copilot-kit-acceptance-specs/A1-static-boundary-schema-and-knowledge.md) |
| [x] | A2 | P0 | `:18803` | 应用内帮助助手（L0）双通道隔离、离线 SSE 与持久化 | 5 分钟 | 2 | `codex` | [A2](2026-12-30-cxl-ai-copilot-kit-acceptance-specs/A2-assistant-dual-channel-sse-and-store.md) |
| [x] | A3 | P0 | `:18803` | 外部 Agent OAuth 2.1 发现、受控 DCR、PKCE 与轮换撤销 | 5 分钟 | 3 | `codex` | [A3](2026-12-30-cxl-ai-copilot-kit-acceptance-specs/A3-oauth-discovery-dcr-pkce-and-revoke.md) |
| [x] | A4 | P0 | `:18803` | MCP `/mcp` & 薄 REST 协议 + L1 工具组 A（7 工具） | 5 分钟 | 3 | `codex` | [A4](2026-12-30-cxl-ai-copilot-kit-acceptance-specs/A4-mcp-rest-and-tools-group-a.md) |
| [x] | A5 | P0 | `:18803` | L1 工具组 B（6 工具）、跨租户隔离、PII 脱敏与审计落库 | 5 分钟 | 3 | `codex` | [A5](2026-12-30-cxl-ai-copilot-kit-acceptance-specs/A5-tools-group-b-isolation-pii-audit.md) |
| [x] | A6 | P1 | `:18803` | 秒级熔断与权限实时回收黑盒验收 | 5 分钟 | 3 | `codex` | [A6](2026-12-30-cxl-ai-copilot-kit-acceptance-specs/A6-circuit-breaker-and-realtime-rbac.md) |
| [x] | A7 | P1 | `:18805`（独占 DB 1） | 真实 Redis 三类限流（`429 + Retry-After`）黑盒验收 | 4 分钟 | 2 | `codex` | [A7](2026-12-30-cxl-ai-copilot-kit-acceptance-specs/A7-redis-ratelimit-429.md) |
| [x] | A8 | P1 | `:18804`（无痕浏览器） | 真实浏览器应用内帮助助手双通道与 Apple HIG 视觉 | 6 分钟 | 3 | `codex` | [A8](2026-12-30-cxl-ai-copilot-kit-acceptance-specs/A8-browser-assistant-drawer-and-hig.md) |
| [x] | A9 | P1 | `:18804`（无痕浏览器） | 真实浏览器 OAuth 授权页、已授权应用与操作日志筛选 | 6 分钟 | 3 | `codex` | [A9](2026-12-30-cxl-ai-copilot-kit-acceptance-specs/A9-browser-oauth-consent-grants-audit.md) |

### 阶段 2：汇总判定、质量登记与隔离环境彻底销毁（主任务独占，串行）

- [x] **A10**（主任务｜已完成 2026-12-30 16:12）：汇总 `A1`–`A9` 断言与缺陷定级（判定 **Passing / Failing**）；按专属 PID 停止 `:18803`/`:18804`/`:18805`，销毁隔离 MySQL/Redis 容器与 `/private/tmp/dms-aiacc`，核验端口 `18801`–`18805` 0 监听与容器 0 残留；登记实测证据至 `docs/QUALITY_SCORE.md`，归档验收计划并评论 Draft PR `#25`。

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
| A1 | ctx_612bd0c6a9d5 / task_22878bfe470f | 静态合规/边界/Schema/知识包/文档 | `codex`（2） | 2026-12-30 15:33 | Passed | 16 PASS / 0 FAIL；观察项：7 处数值型 `.last("...")` 拼接、历史 QUALITY_SCORE 演示密码引用 |
| A2 | ctx_516ef9fe3b21 / task_316d8414e93e | 帮助助手 L0 双通道/SSE/持久化 | `codex`（2） | 2026-12-30 15:33 | Failing | 23 PASS / 5 FAIL；**High D1（同根因）** + **Medium D2**：平台端 superScope 绕过 audience 过滤（平台回答含 /tenant/* 路由，平台 Token 问租户问题返回租户文档与路由）；E1 分销商 Token 因 A0 盐不一致未测 |
| A3 | ctx_63df477a7a80 / task_d92362cda8df | OAuth 2.1 发现/DCR/PKCE/撤销 | `codex`（3） | 2026-12-30 15:33 | Failing | 16 PASS / 3 FAIL / 1 未测；**High D1**：AiException 被宿主兜底为 HTTP 500（应 401/403/400）；分销商 Token 用例因 A0 `MOBILE_HMAC_SALT` 与 demo_seed 不匹配未测 |
| A4 | ctx_0b596681ef86 / task_57014667310b | MCP/REST + 工具组 A（7 工具） | `codex`（3） | 2026-12-30 15:33 | Failing | 36 PASS / 4 FAIL；**High D-A4-01（同根因 D1）**：REST 工具/授权管理 AiException 被宿主 GlobalExceptionHandler 转 500；MCP 工具与 7 工具真数据/域裁剪/脱敏均 PASS |
| A5 | ctx_2fdde33193bf / task_760967f0c8c9 | 工具组 B（6 工具）/隔离/PII/审计 | `codex`（3） | 2026-12-30 15:33 | Failing | 30 PASS / 4 FAIL；**High（同根因 D1）**：AiException/AgentRateLimitException 未映射，越权/超上限/限流返回 500 而非 4xx/429；跨租户 0 串读、PII 脱敏、审计落库均 PASS |
| A6 | ctx_fd81765a996f / task_4521552d73c8 | 秒级熔断/权限实时回收 | `codex`（3） | 2026-12-30 15:43 | Failing | 19 PASS / 1 FAIL；**High D1（同根因）**：租户停用后 `/api/assistant/suggestions` 返回 500 而非 403；5 类熔断主链路通过；备注：creds.env 中 `A6_TEMP_ROLE_ID` 应为 `9100102`（已修正） |
| A7 | ctx_cbba2778344f / task_b936fd748b84 | 三类 Redis 限流 429 | `codex`（2） | 2026-12-30 15:49 | Failing | 20 PASS / 2 FAIL；**High D-A7-01（同根因 D1）**：Agent 限流应 429+Retry-After 实则 500；**High D-A7-02（超清单发现）**：19 位 grant id 经 JSON.parse 精度丢失致 revoke 失败；助手 429 与 DCR 429 提交通过，Redis DB1 真实写入 |
| A8 | ctx_c52fcf04439b / task_15a700ab3ddc | 浏览器帮助助手/HIG | `codex`（3） | 2026-12-30 15:52 | Failing | 39 PASS / 1 FAIL；**Medium D-A8-01（同 A2 D2）**：平台端路由卡片混入 `/tenant/*`，点击跳 `/tenant/login`；租户/平台双通道、离线 SSE、反馈持久化、HIG、0 pageerror 均 PASS；CORS 阻塞属环境已修复 |
| A9 | ctx_f5b4151d69ce / task_5f93c107a320 | 浏览器 OAuth 授权页/已授权应用/操作日志 | `codex`（3） | 2026-12-30 15:55 | Failing | 21 PASS / 1 FAIL；**High D-A9-01（与 D-A7-02 同根因，A9 独立复现于浏览器）**：`/tenant/profile/agent-grants` 撤销确认后请求 19 位 ID 精度丢失（真实 `2138183355545260034` → JS `2138183355545260000`）→ 404 被 D1 兜底成 500，页面无法撤销；用精确 ID 调 API 撤销成功、旧 Token `/mcp` 401；授权页裁剪/PKCE 换码/审计 `agent` 筛选/0 pageerror 均 PASS；Low 观察：业务域中文标签前后端不一致、1440px 表格溢出、管理员视角所属账号显示 `-` |

### 巡检日志

| 巡检时间 | 触发方式 | 在途任务与已运行时长 | 核对结果 | 处置动作 |
| --- | --- | --- | --- | --- |
| 2026-12-30 16:07 | 5 分钟计时巡检 | A9 约 12 分钟 | A9 live/working，无 waitingOnHuman；`:18803`/`:18805` 200、`:18804` 200；A8 已完成（Failing，Medium D-A8-01） | 未满 25 分钟，不干预；续挂下一轮 5 分钟计时 |
| 2026-12-30 16:01 | 5 分钟计时巡检 | A8 约 9 分钟（含阻塞后重跑）；A9 约 6 分钟 | A8/A9 均 live/working；A8 已进入截图与页面检查；A9 复核确认 D-A7-02（19 位 grant id 在浏览器 JSON 解析精度丢失→撤销 404 被兜底成 500）；`:18803` UP、`:18804` 200 | 未满 25 分钟，不干预；续挂下一轮 5 分钟计时 |
| 2026-12-30 15:56 | 5 分钟计时巡检 | A6 约 13 分钟；A7 约 7 分钟；A8 约 4 分钟；A9 约 1 分钟 | A6/A7/A8/A9 均 live/working；A6 正在调试临时角色权限回收脚本，A7 正在核对限流逻辑；`:18803`/`:18805` UP、`:18804` 200 | 未满 25 分钟，不干预；续挂下一轮 5 分钟计时 |
| 2026-12-30 15:57 | A8 环境阻塞报警（escalation） | A6/A7/A8/A9 在途 | A8 报 UI 经 `:18804` 代理登录 `:18803` 被生产 CORS 拒绝 403（`DMS_CORS_ALLOWED_ORIGIN_PATTERNS` 为空）；`curl` 复现 403 | 修改 `/private/tmp/dms-aiacc/proxy-8080.mjs` 转发前删除 `Origin` 头并重启代理；经 `:18804` 带 `Origin: http://127.0.0.1:18804` 登录返回 200；已 `reply` A8 并通知 A9 重跑 |
| 2026-12-30 15:51 | 5 分钟计时巡检 | A2/A5 约 18 分钟；A6 约 8 分钟；A7/A8 约 2–3 分钟 | A2/A5/A6/A7/A8 均 live/working；`worker-read` 显示 A2/A5 已在整理断言与 Spec 记录（A2 出现 23 PASS/5 FAIL、A5 出现 500 超限缺陷），A6 在编写分项熔断脚本；`:18803`/`:18805` UP、`:18804` 200 | 未满 25 分钟，不干预；续挂下一轮 5 分钟计时 |
| 2026-12-30 15:46 | 5 分钟计时巡检 | A2–A6 在途约 13 分钟（A6 约 3 分钟） | A2/A3/A4/A5/A6 均 state=ready/liveness=live/activity=working；`:18803`/`:18805` UP、`:18804` 200、MySQL alive、Redis PONG | 未满 25 分钟，不干预；续挂下一轮 5 分钟计时 |
| 2026-12-30 15:41 | 5 分钟计时巡检 | A1–A5 在途约 8 分钟 | 5 个 codex 全为 state=ready/liveness=live/activity=working；`:18803`/`:18805` readiness=UP，`:18804`=200，MySQL/Redis 容器存活（非 HTTP 端口）；工作区仅验收计划文档修改 | 未满 25 分钟，不干预；续挂下一轮 5 分钟计时 |

---

## 结果（完成时填写）

- **最终判定**：**Failing**。按判定标准「发现任一 Blocker / High / Medium 真实产品缺陷即 Failing」，本轮发现 2 项 High + 1 项 Medium 真实产品缺陷（均保留请求/响应/DB/截图/日志 traceId 证据），进入缺陷修复与定向复测；本轮验收只读，未修改产品代码。
- **断言统计**：9 项验收子任务合计 **242 条断言：220 PASS / 22 FAIL**。
  - A1 16 PASS / 0 FAIL；A2 23 PASS / 5 FAIL；A3 16 PASS / 4 FAIL（原 1 项「分销商 Token 隔离子项因 E1 未测」，E1 环境修复后协调员补测，业务层确认被 `AiException: Unauthenticated principal` 拒绝，仅状态码受 D1 影响为 500，计入 FAIL）；A4 36 PASS / 4 FAIL；A5 30 PASS / 4 FAIL；A6 19 PASS / 1 FAIL；A7 20 PASS / 2 FAIL；A8 39 PASS / 1 FAIL；A9 21 PASS / 1 FAIL。
  - 证据说明：各子任务过程证据（请求/响应 JSON、截图、日志摘录）原本落盘于 `/private/tmp/dms-aiacc/A*` 与 `/private/tmp/dms-aiacc/logs/`，已随 A10 隔离环境销毁；关键结论、断言明细、traceId 与复现命令已回写至 9 份 Spec 的「已完成记录」。
  - 通过面：静态合规与 10 模块边界、Schema 31 表与知识包门禁、租户端/平台端双通道租户侧受众与会话隔离、离线 POST SSE、MySQL 持久化与反馈/软删除、OAuth 2.1 发现/受控 DCR/PKCE S256/令牌轮换与撤销、MCP `/mcp` 与薄 REST、13 个 L1 只读工具真数据/业务域裁剪/跨租户 0 串读/PII 脱敏/`cmn_audit_log`（`channel='agent'`）落库、5 类秒级熔断、助手与 DCR 三类 Redis 429（DB1 真实写入、DB0 未污染）、真实浏览器帮助抽屉与 Apple HIG、`/oauth/consent`、`agent` 通道操作日志筛选、0 pageerror。
- **缺陷清单与定级**：
  - **High｜D1（A2/A3/A4/A5/A6/A7/A9 同根因）**：宿主 `dms-app/.../web/GlobalExceptionHandler` 未映射 kit `AiException` / `AgentRateLimitException`，仅 `@ExceptionHandler(Exception.class)` 兜底，导致 401/403/404/400/429 一律返回 HTTP `500` `{"code":50000,"message":"服务内部错误"}`。实测受影响：匿名/分销商 Token 调助手 suggestions 与 chat/stream；平台 Token 或分销商 Token 调 `consent-context`/`authorize/decision`/`grants`；非法 `code_challenge_method=plain`；REST 工具越权/参数错误与授权管理；租户停用后 suggestions；Agent 限流第 4 次调用无 `429 + Retry-After`；错误 grant ID 撤销（404 被兜底成 500）。注：业务层拒绝/校验本身生效，无鉴权绕过、无越权数据返回。
  - **High｜D-A7-02 = D-A9-01（19 位雪花 ID JSON 精度丢失）**：`OAuthModels.GrantView.id` 以 JSON number 返回 19 位雪花 ID（如 `2138183355545260034` > `Number.MAX_SAFE_INTEGER`），浏览器 `JSON.parse` 后变为 `2138183355545260000`，`/tenant/profile/agent-grants` 撤销请求发往错误 ID → 用户无法在 UI 撤销任何已授权 AI 应用（安全回收控制失效）。用精确 ID 调 API 撤销成功（`200 REVOKED`、旧 Token `/mcp` 401），确认仅前端 ID 精度问题；A7 API 侧亦独立观测到同一精度丢失路径。
  - **Medium｜D2 = D-A8-01（平台端 superScope 绕过 audience 过滤）**：平台端 `DmsPrincipalResolver.resolvePlatform()` 设 `superScope=true`，kit L0 `audienceVisible/routeVisible` 对 `superScope` 直接放行全部 audience，导致平台端回答的 `routes`/正文链接包含 `/tenant/settlement/accounts`、`/tenant/system/users`（A8 浏览器路由卡片可点击跳 `/tenant/login`），平台 Token 以租户问题提问会返回 TENANT 受众文档与 5 条 `/tenant/*` 路由。平台超管本身为最高权限，不构成越权数据读取，但违反双通道受众隔离契约（`docs/SECURITY.md` / ADR 015）。
  - **观察项（非缺陷，不计失败）**：A1 发现 7 处数值型 `.last("...")` LIMIT 拼接（1 处新增于 `DistributorReadFacadeImpl`）、历史 `QUALITY_SCORE` 演示密码引用；A9 Low：授权页业务域中文标签前后端不一致、1440px 视口下已授权应用表格状态列需横向滚动、管理员视角「所属账号」列显示 `-`；DCR 客户端无公开删除 API，验收创建的 `acc-a3/a4/a5/a6/a7/a9` 客户端行（授权均已撤销）随隔离环境销毁；A0 环境自身问题均已修复：`MOBILE_HMAC_SALT` 与 demo 种子占位盐不一致（已对齐并补测分销商 Token 隔离）、生产 CORS 白名单为空致浏览器登录 403（本地验收代理剥离 Origin 头绕过，未计入产品缺陷）。
- **隔离环境清理核验（2026-12-30 16:12）**：按 PID 停止 `:18803`/`:18805`/`:18804`/`:8080` 进程（`ps` 残留 0）；`docker rm -f ld-distro-dms-aiacc-mysql ld-distro-dms-aiacc-redis` 成功；删除 `/private/tmp/dms-aiacc` 后目录不存在；`lsof` 核验端口 `18801`–`18805` 与 `8080` 监听数均为 0；`docker ps -a` 名称含 `aiacc` 的容器 0 个。
