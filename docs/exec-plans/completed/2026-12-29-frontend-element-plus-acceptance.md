# frontend-admin Element Plus 迁移独立集成验收计划（Issue #13 / PR #14）

- **状态**：Completed（A0–A3 全部完成，最终判定 Passing，已归档至 `docs/exec-plans/completed/`）
- **主协调者**：主任务协调者（负责测试环境搭建维护、台账登记、主任务对话内 5 分钟巡检、25/30 分钟熔断与最终汇总清理）
- **独立验收执行体**：`codex` 智能体（只验不改代码，严禁碰测试环境）
- **创建日期**：2026-12-29
- **关联 Issue**：[#13 refactor(frontend-admin): 将 PC 管理端组件库从 Ant Design Vue 4 迁移至 Element Plus](https://github.com/seraphcxl8521/ld-distro-dms/issues/13)
- **关联 Draft PR**：[#14 refactor(frontend-admin): 将 PC 管理端组件库从 Ant Design Vue 4 迁移至 Element Plus (#13)](https://github.com/seraphcxl8521/ld-distro-dms/pull/14)
- **主工作树**：`/Volumes/Data_Mac/Workspace/orca/workspaces/ld-distro-dms-element-plus`
- **验收分支**：`feat/frontend-element-plus`（基线提交 `e5d0ae1`）
- **子任务 Spec 目录**：`docs/exec-plans/completed/2026-12-29-frontend-element-plus-acceptance-specs/`
- **关联文档**：[已完成迁移执行计划](../completed/2026-12-29-frontend-element-plus-migration.md)、[DESIGN.md](../../DESIGN.md)、[FRONTEND.md](../../FRONTEND.md)、[SECURITY.md](../../SECURITY.md)、[QUALITY_SCORE.md](../../QUALITY_SCORE.md)

## 验收目标与大范围覆盖边界

对 `frontend-admin` 从 Ant Design Vue 4 全量迁移至 Element Plus 的实现代码（54 个迁移 `.vue` 文件 + 底座/样式/权威文档同步）执行大范围独立集成验收，确认静态零残留、Apple HIG 浅色视觉基线、平台端与租户端 6 大业务域核心页面与复杂交互、受控 CSV 导出与 429 限流、高危二次确认护栏、RBAC 403 与 PII 销毁语义全部 1:1 等价且无回归缺陷。

- **独立验收原则**：`codex` 验收子任务**只验不改代码**，只输出结构化断言、实测证据与缺陷清单。
- **大范围边界（不要求全覆盖）**：覆盖静态/构建门禁、Apple HIG 视觉、双通道登录与布局、平台端与租户端 6 大业务域核心列表/分页/抽屉/复杂表单/树形/合计行、受控导出实时草稿与限流、高危确认弹窗、跨组勾选与低权限 RBAC 403、PII 销毁；不穷举非 Chromium 浏览器、无障碍专项、所有次要筛选组合及未改动的后端全量分支。

## 测试环境管理与防冲突红线

- **主任务独占环境管理**：由主任务在 Wave A0 统一拉起并健康检查一套隔离测试环境，Wave A3 彻底销毁，端口与宿主机默认端口完全隔离：
  - 隔离 MySQL：`127.0.0.1:18701`（独立临时容器，导入 Flyway V1 与 `db/demo/demo_seed.sql`）
  - 隔离 Redis：`127.0.0.1:18702`（独立临时容器）
  - 隔离后端 `dms-app`：`http://127.0.0.1:18703`（先 `mvn -DskipTests install` 再打包 `dms-app`，避免内嵌旧快照）
  - 隔离前端 `frontend-admin`：`http://127.0.0.1:18704`（Vite 代理 `/api` → `:18703`）
- **子智能体环境禁令（防冲突、防错杀组件）**：
  1. 严禁执行 `docker`、`kill`/`pkill`、`make demo-up`、启停或重启后端/前端进程；
  2. 严禁清库、删表、修改核心演示账号密码或停用核心演示租户；
  3. 浏览器验收一律使用**独立无痕上下文**，互不共享 `localStorage`；
  4. 所有验收子任务均**不开新工作树**，在主工作树只读执行。
- **并行与串行分层依据**：
  - **Wave A1（5 并发只读并行）**：`A1.1–A1.5` 均为静态门禁或只读/纯计算页面验收，零写库、零限流桶竞争；
  - **Wave A2（2 项串行独占）**：`A2.1` 触发共享 Redis 10 秒导出限流桶，`A2.2` 创建并清理临时角色/低权限账号/临时分销商，必须串行独占防互相污染。

## 验收子任务总表

### Wave A0：隔离测试环境搭建与基线探针（主任务独占，串行）

- [x] **A0**：启动隔离 MySQL(`:18701`)、Redis(`:18702`)、后端 `dms-app`(`:18703`)、前端 `frontend-admin`(`:18704`)，导入 Flyway V1 与 `demo_seed.sql`，确认 `/actuator/health` 200 与双端登录 `code=0`，生成本机临时凭据文件（不入库）。

### Wave A1：静态合规与大范围只读集成验收（5 并发，只读，不开新工作树）

| 状态 | 编号 | 验收子任务名称 | 预估时长 | 难度 | 工作树 | 委派智能体 | Spec |
| --- | --- | --- | --- | --- | --- | --- | --- |
| [ ] | A1.1 | 静态合规、零残留、前端门禁与文档一致性 | 4 分钟 | 2 | 主工作树（只读） | `codex` | [A1.1](2026-12-29-frontend-element-plus-acceptance-specs/A1.1-static-and-docs.md) |
| [ ] | A1.2 | 双通道认证、布局外壳、工作台、平台端与 Apple HIG 视觉 | 5–6 分钟 | 2 | 主工作树（只读） | `codex` | [A1.2](2026-12-29-frontend-element-plus-acceptance-specs/A1.2-auth-layout-platform-hig.md) |
| [ ] | A1.3 | 分销商域与订单域大范围只读集成 | 6–7 分钟 | 3 | 主工作树（只读） | `codex` | [A1.3](2026-12-29-frontend-element-plus-acceptance-specs/A1.3-distributor-and-order.md) |
| [ ] | A1.4 | 分润域复杂组件大范围集成（只读 + 纯计算试算） | 6–7 分钟 | 3 | 主工作树（只读） | `codex` | [A1.4](2026-12-29-frontend-element-plus-acceptance-specs/A1.4-commission-complex.md) |
| [ ] | A1.5 | 结算财务域与系统集成域大范围只读集成 | 5–6 分钟 | 2 | 主工作树（只读） | `codex` | [A1.5](2026-12-29-frontend-element-plus-acceptance-specs/A1.5-settlement-and-system.md) |

### Wave A2：共享限流桶与受控写操作护栏验收（串行独占，不开新工作树）

| 状态 | 编号 | 验收子任务名称 | 预估时长 | 难度 | 工作树 | 委派智能体 | Spec |
| --- | --- | --- | --- | --- | --- | --- | --- |
| [ ] | A2.1 | 单据筛选栏、实时草稿导出与 429 限流倒计时 | 5–6 分钟 | 3 | 主工作树（只读） | `codex` | [A2.1](2026-12-29-frontend-element-plus-acceptance-specs/A2.1-filter-export-ratelimit.md) |
| [ ] | A2.2 | 高危弹窗护栏、角色跨组勾选、RBAC 403 与 PII 销毁 | 6–7 分钟 | 3 | 主工作树（只读） | `codex` | [A2.2](2026-12-29-frontend-element-plus-acceptance-specs/A2.2-danger-rbac-pii.md) |

### Wave A3：验收汇总判定与隔离环境销毁（主任务独占，串行）

- [x] **A3**：汇总 `A1.1–A2.2` 全部断言与缺陷定级，输出 Passing / Failing 判定并登记至 `docs/QUALITY_SCORE.md`，彻底停止并销毁隔离前端、后端、MySQL、Redis 容器及临时凭据文件，确认端口 `18701–18704` 清空，更新 Draft PR #14 验收结论评论。

## 主任务对话内 5 分钟巡检与 25/30 分钟熔断治理协议

1. **派发即登记台账**：每次派发 `codex` 子任务即刻在下表登记 `dispatchId/sessionId`、`startedAt` 与状态。
2. **每 5 分钟在主任务对话内巡检（严禁派完结束回合、严禁无超时死等）**：定时巡检核对所有在途子任务状态、已运行时长与环境端口健康，并直接在主任务对话内播报巡检结果、同步写入下方巡检日志。
3. **第 25 分钟预警交接**：运行满 25 分钟仍未完成时，主任务立即要求子智能体停止新用例，将已执行用例、已确认断言、已发现问题与剩余项写入对应 Spec 的「已完成记录」节。
4. **第 30 分钟硬熔断 + 强制留痕 + 再拆细**：满 30 分钟强制熔断停止；停止前确保已完成工作已留痕（未回报则由主任务提取输出代为补全），随后针对剩余部分二次拆细重派，跳过已完成用例，不重复执行。

## 运行台账与巡检日志

### 运行台账（派发即登记）

| 任务编号 | dispatchId / sessionId | 验收范围 | startedAt | 状态 | 断言统计 / 备注 |
| --- | --- | --- | --- | --- | --- |
| A0 | -（主任务独占） | 隔离环境搭建与基线探针 | 2026-12-29 19:23 | Done | 隔离环境 18701–18704 就绪（MySQL/Redis 容器、后端 18703、前端 18704），health 200，平台/租户登录 code=0；临时凭据 `/private/tmp/dms-epacc/creds.env` |
| A1.1 | ctx_96e710e4acbc | 静态合规、零残留、前端门禁与文档一致性 | 2026-12-29 19:23 | Done | 28 PASS / 0 FAIL，0 缺陷 |
| A1.2 | ctx_f12dda686234 | 双通道认证、布局外壳、工作台、平台端与 Apple HIG 视觉 | 2026-12-29 19:23 | Done | 38 PASS / 0 FAIL，0 缺陷（观察：favicon 404 既有） |
| A1.3 | ctx_07415d8136b3 | 分销商域与订单域大范围只读集成 | 2026-12-29 19:23 | Done | 30 PASS / 0 FAIL，0 缺陷（3 项非阻断观察） |
| A1.4 | ctx_590837f946dd | 分润域复杂组件大范围集成（只读 + 纯计算试算） | 2026-12-29 19:23 | Done | 30 PASS / 0 FAIL，1 Low：RuleOverrideSection 覆盖抽屉层级序号 el-input 内宽 2px（缺 prepend/append padding 覆写） |
| A1.5 | ctx_5b7f3dc6847c | 结算财务域与系统集成域大范围只读集成 | 2026-12-29 19:23 | Done | 87 PASS / 1 FAIL（Low：结算账户详情抽屉用自定义 detail-meta 网格而非 el-descriptions，基线即如此，非回归） |
| A2.1 | ctx_045db38856bc | 单据筛选栏、实时草稿导出与 429 限流倒计时 | 2026-12-29 19:47 | Done | 47 PASS / 0 FAIL，0 缺陷 |
| A2.2 | ctx_c1a1f6b40781 | 高危弹窗护栏、角色跨组勾选、RBAC 403 与 PII 销毁 | 2026-12-29 20:06 | Done | 56 PASS / 0 FAIL，0 缺陷；临时数据已清理 |
| A3 | -（主任务独占） | 结果汇总与隔离环境销毁 | - | Pending | 待启动 |

### 巡检日志

| 巡检时间 | 触发方式 | 在途任务与已运行时长 | 核对结果 | 处置动作 |
| --- | --- | --- | --- | --- |
| 19:23:44 | A0 完成 + Wave A1 派发（主任务） | A1.1–A1.5 0m | 隔离环境 18701–18704 全部 LISTEN（java 18703、node 18704、mysql/redis 容器转发 18701/18702），后端 health 200、前端 200，平台/租户登录 code=0；5 个 codex worker start ready | 继续；已设 5 分钟巡检 cron（首次 19:30）；无 25m 预警 |
| 19:29:53 | 定时巡检（cron，主任务对话） | A1.3 6.1m / A1.4 6.1m / A1.5 6.1m | A1.1（28 PASS）、A1.2（38 PASS）已完成；A1.3 `ctx_07415d8136b3` 正在测子树 el-tree 默认展开；A1.4 `ctx_590837f946dd` 正在跑试算脚本；A1.5 `ctx_5b7f3dc6847c` 首次探针脚本因未 export 环境变量报错，已自行修正重跑；隔离端口 18701–18704 全部 LISTEN，后端 health 200、前端 200 | 继续；无 25m 预警 |

## 结果（完成时填写）

- 最终判定：**Passing**（0 Blocker / 0 High / 0 Medium，2 项 Low 非阻断；A1.1–A2.2 全部完成，A3 汇总清理完成）
- 断言统计：A1.1 28/28 PASS + A1.2 38/38 PASS + A1.3 30/30 PASS + A1.4 30/30 PASS + A1.5 87/88 PASS（1 FAIL Low）+ A2.1 47/47 PASS + A2.2 56/56 PASS = **317 项断言：316 PASS / 1 FAIL**；全部子任务 `pageerror=0`（仅既有 `/favicon.ico` 404 噪声）。
- 缺陷清单与定级：
  - **Low-1（迁移引入，非阻断）**：`frontend-admin/src/views/tenant/commission/components/RuleOverrideSection.vue` 覆盖抽屉「定制比例（%）/按件固定金额」模式下，层级序号 `el-input`（`addon-before="第"` / `addon-after="级"`，外层 `width: 132px`）缺少 `.el-input-group__prepend/append` padding 覆写，内部输入区仅 2px，序号值视觉上几乎不可见；主编辑页 `CommissionRuleEditView.vue` 的 `.rate-row` 已有同款覆写（`:deep(.el-input-group__prepend), :deep(.el-input-group__append){ padding: 0 10px }`）。建议在 `RuleOverrideSection.vue` 的 `.entry-row` 补充同类覆写。证据：`/private/tmp/dms-epacc/A1.4/03-override-drawer.png`（临时目录已随环境清理）。
  - **Low-2（基线既有，非本次迁移回归）**：`frontend-admin/src/views/tenant/settlement/components/SettlementAccountDetailDrawer.vue` 使用自定义 `.detail-meta` 网格而非 `el-descriptions`；`main` 基线原文件同样无 `a-descriptions`（迁移前即如此），功能与视觉正常，记为观察。
  - 非阻断观察：`/favicon.ico` 404（既有）、导出成功后按钮不主动预置冷却（429 后进入倒计时，与 Issue #11 复测 O2 一致）、演示子树仅两层、调级/移线日志与回调 `resultSummaryJson` 演示数据为空。
- 隔离环境清理核验：已停止隔离后端进程（:18703）与隔离前端进程（:18704），`docker rm -f ld-distro-dms-epacc-mysql ld-distro-dms-epacc-redis`，删除 `/private/tmp/dms-epacc`（含临时凭据）；复核端口 18701–18704 无监听、无 epacc 容器残留；隔离库内 `acc_ep_tmp_` 活跃记录为 0，演示基线 3 角色 / 2 账号 / 3 分销商 / 4 订单未受损（A2.2 已复核，append-only `cmn_outbox_event` 中 3 条临时事件随隔离库销毁一并清除）。
| 19:34:44 | 定时巡检（cron，主任务对话） | A1.3 11.0m / A1.4 11.0m / A1.5 11.0m | A1.3 已跑完脚本（截图 10 张，pageerror=0），正在复核结果 JSON；A1.4 已 30/30 断言通过（试算合计 700 分=¥7.00、明细 ¥5.00+¥2.00），正在目检截图；A1.5 已执行大部分断言，favicon 404 定性为既有非缺陷，正在补 422/42200 前端 ElMessage 提示探针；隔离端口 18701–18704 全部 LISTEN，后端 health 200、前端 200 | 继续；无 25m 预警 |
| 19:39:43 | 定时巡检（cron，主任务对话） | A1.4 16.0m / A1.5 16.0m | A1.3 完成（30 PASS）；A1.4 正在目检截图（已 30/30 断言通过），尚未写 Spec；A1.5 已写完 Spec 已完成记录（结算账户/流水/系统域只读断言 PASS），待回报；隔离端口 18701–18704 全部 LISTEN，后端 health 200、前端 200 | 继续；无 25m 预警 |
| 19:44:44 | 定时巡检（cron，主任务对话） | A1.4 21.0m | A1.1/A1.2/A1.3/A1.5 完成；A1.4 30/30 断言已通过、已补拍试算合计行 ¥7.00 与明细抽屉证据截图（summary MoneyText tabular-nums），尚未写 Spec；已 send 提醒立即写记录并回报；隔离端口 18701–18704 全部 LISTEN，后端 health 200、前端 200 | 继续；19:48 起若未交付发交接预警 |
| 19:49:43 | 定时巡检（cron，主任务对话） | A2.1 2.4m | Wave A1 全部完成（A1.1–A1.5：213 PASS / 1 FAIL，2 Low 非阻断）；A2.1 `ctx_045db38856bc` 运行中，已搭建隔离 headless Chrome CDP 脚本并进入登录页；隔离端口 18701–18704 全部 LISTEN，后端 health 200、前端 200 | 继续；等待 A2.1 完成；无 25m 预警 |
| 19:54:44 | 定时巡检（cron，主任务对话） | A2.1 7.5m | A2.1 `ctx_045db38856bc` 运行中：已通过筛选栏快捷按钮展示/传参格式与 [from,to) 跨度断言（近 7 天 / 近 30 天等），正在推进导出与 429 场景；隔离端口 18701–18704 全部 LISTEN，后端 health 200、前端 200 | 继续；无 25m 预警 |
| 19:59:45 | 定时巡检（cron，主任务对话） | A2.1 12.5m | A2.1 `ctx_045db38856bc` 运行中：脚本已跑完订单页筛选/导出与 429 倒计时（逐秒 9→0），正在辨别两处采集疑点（CDP 响应体未见 BOM、未收到 download 事件）是产品问题还是采集方式问题；隔离端口 18701–18704 全部 LISTEN，后端 health 200、前端 200 | 继续；无 25m 预警（20:12） |
| 20:04:43 | 定时巡检（cron，主任务对话） | A2.1 17.4m | A2.1 `ctx_045db38856bc` 运行中：已写完 Spec 完成记录（47 PASS / 0 FAIL，0 缺陷；订单/资金流水/提现三页筛选与草稿导出、93 天拦截 0 请求、BOM EF BB BF、429 Retry-After=9 倒计时 9→0 全部 PASS），尚未 worker_done；隔离端口 18701–18704 全部 LISTEN，后端 health 200、前端 200 | 继续；等待 A2.1 回报后串行派发 A2.2；无 25m 预警（20:12） |
| 20:09:45 | 定时巡检（cron，主任务对话） | A2.2 3.5m | A2.1 完成（47 PASS）；A2.2 `ctx_c1a1f6b40781` 运行中，正在阅读分销商创建/角色权限后端代码以准备受控临时写操作；隔离端口 18701–18704 全部 LISTEN，后端 health 200、前端 200 | 继续；无 25m 预警（20:31） |
| 20:14:44 | 定时巡检（cron，主任务对话） | A2.2 8.5m | A2.2 `ctx_c1a1f6b40781` 运行中：正在准备受控写库工具（`/private/tmp/dms-epacc/A2.2/DbTool.java`）以创建 `acc_ep_tmp_` 前缀临时角色/账号/分销商并核验清理；隔离端口 18701–18704 全部 LISTEN，后端 health 200、前端 200 | 继续；无 25m 预警（20:31） |
| 20:19:44 | 定时巡检（cron，主任务对话） | A2.2 13.5m | A2.2 `ctx_c1a1f6b40781` 运行中：已写好 `DbTool.java` 与 `run.mjs` 验收脚本，正在核对临时账号密码变量（疑似被脱敏处理，长度 14 非占位符）；隔离端口 18701–18704 全部 LISTEN，后端 health 200、前端 200 | 继续；无 25m 预警（20:31） |
| 20:24:43 | 定时巡检（cron，主任务对话） | A2.2 18.5m | A2.2 `ctx_c1a1f6b40781` 运行中：Part 1 高危弹窗护栏与 Part 2a 角色跨组勾选/回显已 24 PASS / 0 FAIL（截图 01–04），当前脚本在创建临时账号时卡在角色下拉（`el-select` 点击未展开），worker 正在调整脚本选择器；隔离端口 18701–18704 全部 LISTEN，后端 health 200、前端 200 | 继续；无 25m 预警（20:31） |
| 20:29:44 | 定时巡检（cron，主任务对话） | A2.2 23.5m | A2.2 `ctx_c1a1f6b40781` 运行中：已产出截图 05-rbac-403 / 06-pii-revealed / 07-pii-destroyed-reopen，正在复核 D1–D6 等高危弹窗与 RBAC/PII 断言；隔离端口 18701–18704 全部 LISTEN，后端 health 200、前端 200 | 继续；满 25m（20:31）未交付即发交接预警 |
| 20:34:44 | 定时巡检（cron，主任务对话） | A2.2 28.5m | A2.2 `ctx_c1a1f6b40781` 运行中：正在目检 PII 明文截图（19936259193、30s 后隐藏、隐藏明文按钮），尚未写 Spec；已发交接预警（要求立即收尾写记录、清理 acc_ep_tmp_ 临时数据并回报）；隔离端口 18701–18704 全部 LISTEN，后端 health 200、前端 200 | 30 分钟硬熔断线 20:36:16 |
| 20:44 | A2.2 完成（56 PASS）+ A3 汇总与清理（主任务） | 0m（全部完成） | A2.2 于 20:36 前完成（56 PASS / 0 FAIL，0 缺陷，临时数据已清理；主任务独立复核隔离库：角色 3、账号 2、分销商 3、acc_ep_tmp_ 活跃 0、outbox 临时 0）；A3：汇总 317 项断言 316 PASS / 1 FAIL（Low），判定 Passing；已停止隔离后端/前端进程，`docker rm -f ld-distro-dms-epacc-mysql ld-distro-dms-epacc-redis`，删除 `/private/tmp/dms-epacc`，复核 18701–18704 无监听、无 epacc 容器、curl 000；已登记 QUALITY_SCORE 并归档至 completed | 完成；删除验收巡检 cron |
