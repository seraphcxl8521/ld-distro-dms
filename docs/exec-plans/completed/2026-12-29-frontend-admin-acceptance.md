# frontend-admin 独立集成验收计划（Issue #11 / PR #12）

- 状态：Completed（2026-12-29 验收完成，计划归档）
- 主协调者：主任务协调者（负责测试环境搭建维护、台账登记、5 分钟巡检、25/30 分钟熔断与最终汇总清理）
- 独立验收执行体：`codex` 智能体（只验不改代码，严禁碰测试环境）
- 创建日期：2026-12-29
- 关联 Issue：[seraphcxl8521/ld-distro-dms#11](https://github.com/seraphcxl8521/ld-distro-dms/issues/11)
- 关联 Draft PR：[seraphcxl8521/ld-distro-dms#12](https://github.com/seraphcxl8521/ld-distro-dms/pull/12)
- 主工作树：`/Volumes/Data_Mac/Workspace/orca/workspaces/ld-distro-dms-admin`（Orca identity：`wt2:local:caa79052-a502-4979-a0c1-ca9687b180b6`）
- 验收分支：`feat/frontend-admin-integration`（基线提交 `3ee7650`）
- 子任务 Spec 目录：`docs/exec-plans/completed/2026-12-29-frontend-admin-acceptance-specs/`
- 关联文档：[DESIGN.md](../../DESIGN.md)、[FRONTEND.md](../../FRONTEND.md)、[SECURITY.md](../../SECURITY.md)、[QUALITY_SCORE.md](../../QUALITY_SCORE.md)、[已归档实现计划](../completed/2026-12-28-frontend-admin-implementation.md)

## 验收目标与大范围覆盖边界

对 Issue `#11` 落地的 `frontend-admin` 全部平台端/租户端实现代码、演示种子补充（`6048e56`）以及**已修复缺陷：雪花 ID 精度丢失导致按 ID 查询详情/明文 404 及 Vue 控制台告警（`c2ef182`）**进行大范围独立黑盒与静态集成验收（覆盖核心大面与高风险链路，不要求穷举每个边角字段）。

- **独立验收原则**：`codex` 验收子任务**只验不改代码**，输出结构化断言结果与缺陷记录；发现阻断/高危问题提交缺陷单交由开发修复，不在验收任务中顺手改业务源码。

## 测试环境管理与防冲突红线

- **主任务独占环境管理**：由主任务在 Wave A0 统一拉起并健康检查一套隔离测试环境，Wave A3 彻底销毁，端口与宿主机默认端口错开：
  - 隔离 MySQL：`127.0.0.1:18601`（独立临时容器，执行 Flyway V1 与 `db/demo/demo_seed.sql`）
  - 隔离 Redis：`127.0.0.1:18602`（独立临时容器）
  - 隔离后端 `dms-app`：`http://127.0.0.1:18603`
  - 隔离前端 `frontend-admin`：`http://127.0.0.1:18604`（代理指向 `:18603`）
- **子智能体环境禁令（防冲突、防错杀组件）**：
  1. 严禁执行 `docker`、`kill`/`pkill`、`make demo-up`、启停后端或前端进程；
  2. 严禁清库、删表、修改核心演示账号密码或停用核心演示租户；
  3. 浏览器验收必须使用独立无痕上下文，互不共享 `localStorage`；
  4. 所有验收子任务均不开新工作树。
- **并行与串行分层依据**：
  - **Wave A1（6 项并行，3 并发滚动）**：静态检查、各域只读查询、详情抽屉、雪花 ID 回归、PII 30s 限时展示与分润纯计算试算，均无写库与共享限流冲突；
  - **Wave A2（2 项串行）**：`A2.1`（受控 CSV 导出与 10 秒租户限流桶）与 `A2.2`（隔离写操作与高危二次确认冒烟）涉及共享 Redis 限流或写库，必须串行防互相污染。

## 验收子任务总表

### Wave A0：隔离测试环境搭建与基线探针（主任务独占执行）

- [x] **A0**：已启动隔离 MySQL(`:18601`)、Redis(`:18602`)、后端 `dms-app`(`:18603`)、前端 `frontend-admin`(`:18604`)；Flyway V1 与最新 `demo_seed.sql` 已导入（tenants=1/orders=4/comm_records=8）；`/actuator/health` 200、前端 200、代理 `/api`→18603 正常；平台端与租户端登录接口均返回 code=0；5 分钟巡检按 owner 要求不启用 automation，改由主任务对话内执行（原 automation 已删除）。

### Wave A1：只读与无副作用验收（并行，3 并发滚动，不开新工作树）

| 状态 | 编号 | 验收子任务名称 | 预估 | 难度 | 工作树 | 委派智能体 | Spec |
| --- | --- | --- | --- | --- | --- | --- | --- |
| [x] | A1.1 | 静态合规、构建单测与雪花 ID 修复代码复核 | 5m | 2 | 主工作树（只读） | `codex` | [A1.1](2026-12-29-frontend-admin-acceptance-specs/A1.1-static-and-bugfix-audit.md) |
| [x] | A1.2 | 双通道登录隔离、平台端与租户工作台只读验收 | 5m | 2 | 主工作树（只读） | `codex` | [A1.2](2026-12-29-frontend-admin-acceptance-specs/A1.2-auth-platform-workbench.md) |
| [x] | A1.3 | 分销商域只读、紧凑子树与 PII 30s 限时验收 | 5m | 3 | 主工作树（只读） | `codex` | [A1.3](2026-12-29-frontend-admin-acceptance-specs/A1.3-distributor-and-pii.md) |
| [x] | A1.4 | 订单中心只读筛选与雪花 ID 详情回归（不含导出） | 5m | 2 | 主工作树（只读） | `codex` | [A1.4](2026-12-29-frontend-admin-acceptance-specs/A1.4-order-center-readonly.md) |
| [x] | A1.5 | 分润规则、覆盖展示、在线试算与明细/冲正只读验收 | 6m | 3 | 主工作树（只读） | `codex` | [A1.5](2026-12-29-frontend-admin-acceptance-specs/A1.5-commission-and-simulate.md) |
| [x] | A1.6 | 结算财务（含收款人明文）与系统集成/IAM 只读验收 | 6m | 3 | 主工作树（只读） | `codex` | [A1.6](2026-12-29-frontend-admin-acceptance-specs/A1.6-settlement-and-system-readonly.md) |

### Wave A2：限流与有状态写操作验收（串行，不开新工作树）

| 状态 | 编号 | 验收子任务名称 | 预估 | 难度 | 工作树 | 委派智能体 | Spec |
| --- | --- | --- | --- | --- | --- | --- | --- |
| [x] | A2.1 | 受控 CSV 导出、93 天预检与 10 秒限流 `429` 验收 | 5m | 3 | 主工作树（只读） | `codex` | [A2.1](2026-12-29-frontend-admin-acceptance-specs/A2.1-controlled-csv-export.md) |
| [x] | A2.2 | 隔离写操作冒烟、高危二次确认护栏与 RBAC 403 验收 | 6m | 3 | 主工作树（只读） | `codex` | [A2.2](2026-12-29-frontend-admin-acceptance-specs/A2.2-write-guards-and-rbac.md) |

### Wave A3：汇总判定与隔离环境清理（主任务独占执行）

- [x] **A3**：汇总 `A1.1`–`A2.2` 全部断言与缺陷，给出最终判定（Failing，见「结果」），更新 `docs/QUALITY_SCORE.md`，彻底停止并清理隔离前端、后端、MySQL 与 Redis 容器，确认零残留。

## 5 分钟巡检与 25/30 分钟熔断治理协议（强制执行）

1. **派发即登记台账**：每次派发 `codex` 子任务后，立即在下表登记 `dispatchId/sessionId`、`startedAt`（`date +%s`）与状态。
2. **每 5 分钟巡检（发在主任务里，不开独立 automation；严禁派完结束回合、严禁无超时死等）**：
   - 由主任务协调者在**当前主任务会话内**直接执行每 5 分钟巡检（如在主任务内使用 5 分钟定时唤醒/分段检查），**不要另开独立的 Orca automation**（且严禁使用阻塞 shell `sleep`/watch 轮询吞掉 `worker_done` 唤醒）；
   - 每次巡检核对 `orca orchestration task-list --run <run> --brief` 与 `worker-show --dispatch <id> --json`，用 `date +%s` 计算真实已运行时长，并把核对结果写入「巡检日志」。
3. **25 分钟预警交接 + 30 分钟硬熔断拆细**：
   - 子任务启动消息前置约定：运行满 25 分钟仍未完成时，先停止新测试，将已完成用例、已确认断言、已发现问题、未执行部分与接续点写入对应 Spec 的「已完成记录」节；
   - 协调者发现运行 ≥ 25 分钟（或连续 2 次巡检无进展）时立即发 `--interrupt` 要求交接，最多等 3 分钟；满 30 分钟无论是否回报，未写入则由协调者读取 `worker-show` 输出代为补全「已完成记录」，再执行 `worker-stop` 停止该子任务并按断点拆细重派，跳过已完成部分。
4. **全中文约束**：全部文档、Spec、巡检日志、缺陷记录与 PR 评论均使用简体中文。

## 运行台账与巡检日志

### 运行台账（派发即登记）

| 任务编号 | dispatchId / sessionId | 验收范围 | startedAt（Unix 秒 / 本地时间） | 状态（running / done / stopped） | 断言统计 / 备注 |
| --- | --- | --- | --- | --- | --- |
| A1.1 | ctx_fbde5063d3e3 | 静态合规/构建单测/雪花 ID 修复复核（done，无阻断缺陷） | 1798516409 | done | 验收 Run `run_ff5422c4a4a8` |
| A1.2 | ctx_9f77baa09e46 | 双通道登录隔离/平台端/工作台（done，conditional pass） | 1798516409 | done | 验收 Run `run_ff5422c4a4a8` |
| A1.3 | ctx_abc7af8f7694 | 分销商域/子树/PII 30s（done，17 PASS/2 FAIL：D1 中危面包屑、D2 低危文案/等宽；2 未测） | 1798516409 | done | 验收 Run `run_ff5422c4a4a8` |
| A1.4 | ctx_6c81f02d10c6 | 订单中心只读筛选与雪花 ID 详情回归（done，主流程通过，空态区分缺陷） | - | done | 验收 Run `run_ff5422c4a4a8` |
| A1.5 | ctx_93d197a129fc | 分润规则/覆盖/试算/明细/冲正只读（done，13 PASS/2 FAIL：种子规则 JSON 结构不匹配阻断正数试算） | - | done | 验收 Run `run_ff5422c4a4a8` |
| A1.6 | ctx_fb17fb75f33f | 结算与系统集成/IAM 只读（done，29 PASS / 3 未测，1 低危健壮性观察） | - | done | 验收 Run `run_ff5422c4a4a8` |
| A2.1 | ctx_8077c1322535 | 受控 CSV 导出/93 天预检/10 秒限流 429（done，10 PASS/1 FAIL/2 未测；D1 中危：导出按钮读取上次已应用查询而非当前候选时间，误触一次额外 200 导出） | - | done | A1 完成后串行独占 |
| A2.2 | ctx_d1f3c936b2c6 | 写护栏/RBAC 403/隔离写冒烟（done，35 PASS/1 FAIL/0 未测；D1 中高危：角色表单跨权限组勾选覆盖；临时数据软删复核 6/6 `deleted_at` 非空） | 1798519207（12:40:07） | done | 12:40 派发，12:52 回报 |

### 巡检日志（每次 5 分钟巡检或唤醒时追加）

| 巡检时间 | 触发方式（主任务5分钟巡检 / worker_done / 人工） | 在途任务与已运行时长（分钟） | 核对结果（liveness / 进展） | 处置动作（继续 / 25m 预警 / 30m 熔断） |
| --- | --- | --- | --- | --- |
| 12:00:01（epoch 1798516801） | 人工巡检（主任务） | A1.2 3.5m / A1.3 2.2m / A1.4 2.2m | A1.1 completed；A1.2/A1.3/A1.4 live+working，lastActivity just now | 全部继续，无 25m 预警 |
| 12:10:28（epoch 1798517428） | 人工巡检（主任务对话，已按 owner 要求移除 5 分钟 automation） | A1.6 约 5m | A1.1–A1.5 completed；A1.6 live+working，lastActivity just now | 继续；无 25m 预警 |
| 12:16:41（epoch 1798517801） | 人工巡检（主任务对话，未启用 automation） | A1.6 约 11m（派发约 12:05） | A1.1/A1.2/A1.4 completed（结果仅回消息，Spec 的「已完成记录」仍为待执行）；A1.3/A1.5 已写 Spec 并发现缺陷；A1.6 state=ready、liveness=live、activity=working、lastActivity just now，正在收尾核对并整理报告；隔离后端 `:18603/actuator/health` 200、前端 `:18604` 200 | 继续；无 25m 预警；待 A1.6 完成后进入 Wave A2 |
| 12:24:40（epoch 1798518280） | 对话内定时巡检（cron `a1cd4285`，未启用 automation） | A2.1 约 4m（A1 全部完成后串行派发） | A1.1–A1.6 全部 completed；A1.6 回报 29 PASS / 3 未测（PII 密文占位、打款执行单仅 2 条种子、分页壳用受控响应验证）/ 1 低危观察；A2.1 `ctx_8077c1322535` state=ready、liveness=live、activity=working、lastActivity just now；A2.2 `task_1755a712aeb2` 仍为 ready 待派发；隔离后端 `:18603/actuator/health` 200、前端 `:18604` 200；A1.6 Spec「已完成记录」仍为待执行（仅有 worker_done 消息） | 继续；无 25m 预警；A2.1 独占限流桶期间不派发 A2.2 |
| 12:29:41（epoch 1798518581） | 对话内定时巡检（cron `a1cd4285`，未启用 automation） | A2.1 约 9m（12:20 前后派发） | A2.1 `ctx_8077c1322535` state=ready、liveness=live、activity=working、lastActivity just now，正在测 93 天预检与导出限流；未出现新 worker_done；A2.2 `task_1755a712aeb2` 仍为 ready 待派发；A2.1 Spec 尚未写回；隔离后端 `:18603/actuator/health` 200、前端 `:18604` 200 | 继续；无 25m 预警；A2.1 独占限流桶期间不派发 A2.2 |
| 12:40:07（epoch 1798519207） | worker_done 唤醒（A2.1） | A2.2 0m（12:40 派发） | A2.1 已完成：10 PASS / 1 FAIL / 2 未测，D1 中危（导出按钮读旧 appliedQuery，误触一次额外 200 导出）；A2.2 `ctx_d1f3c936b2c6` state=ready、liveness=live、activity=working、lastActivity just now | A2.1 Spec 已完成记录已由协调者回填；启动 A2.2 并发送环境与红线说明；继续，无 25m 预警 |
| 12:42:47（epoch 1798519367） | 主任务对话内巡检 | A2.2 约 2.7m | A2.2 `ctx_d1f3c936b2c6` state=ready、liveness=live、activity=working、lastActivity just now | 继续；无 25m 预警 |
| 12:46:54（epoch 1798519614） | 主任务对话内巡检 | A2.2 约 6.8m | A2.2 `ctx_d1f3c936b2c6` 仍为 ready+live+working，正在写隔离临时渠道/角色/账号 | 继续；无 25m 预警 |
| 12:51:02（epoch 1798519862） | 主任务对话内巡检 | A2.2 约 11m | A2.2 `ctx_d1f3c936b2c6` 仍为 ready+live+working，正在做 RBAC 403 与清理复核 | 继续；无 25m 预警 |
| 12:52:21（epoch 1798519941） | worker_done 唤醒（A2.2） | 0m（无在途） | A2.2 完成：35 PASS / 1 FAIL（D1 中高危角色表单跨组覆盖）/ 0 未测；临时渠道/角色/账号 0 残留（协调者用隔离 MySQL 复核 6 条 `acc_tmp_` 记录 `deleted_at` 均非空）；隔离环境 18601–18604 均 LISTEN | 进入 Wave A3：补齐 4 份 Spec 完成记录、写最终判定、清理环境并归档 |
| 12:54:08（epoch 1798520048） | 最终汇总（主任务） | 0m | 全部 8 个子任务已完成或失败回报；A2.2、A2.1、A1.3、A1.4、A1.5、A1.6、A1.1、A1.2 的 Spec 已完成记录均已回填 | 写最终判定 Failing；清理隔离前端/后端/MySQL/Redis；更新 `docs/QUALITY_SCORE.md`；归档计划 |

## 结果（完成时填写）

- 最终判定：**Failing**（本轮按验收红线只验不改源码；存在 1 个阻断缺陷与 3 个中/中高危前端缺陷，修复并复测后才能转 Passing）。
- 断言汇总：A1.1 静态与门禁全过（`make verify-frontend` 退出码 0、`make verify-backend` 1209/1209、`DemoSeedSqlTest` 4/4、`SchemaGateTest` 10/10，无阻断）；A1.2 62/62 鉴权请求通过且 `X-Tenant-Id` 0 次（conditional pass）；A1.3 17 PASS / 2 FAIL / 2 未测；A1.4 订单中心主流程通过（9 项中 8 项通过，1 项空态区分缺陷）；A1.5 13 PASS / 2 FAIL；A1.6 29 PASS / 3 未测 / 1 低危观察；A2.1 10 PASS / 1 FAIL / 2 未测；A2.2 35 PASS / 1 FAIL / 0 未测。有明确计数的子任务合计 **104 PASS / 6 FAIL / 7 未测**（另有 A1.1 门禁、A1.2 62 项鉴权、A1.4 主流程通过）。
- 发现缺陷清单：
  - **阻断 B1（A1.5）**：`dms-app/src/main/resources/db/demo/demo_seed.sql:33` 的规则 `rule_config_json` 使用 `levels` 数组，而后端 `RuleConfigCodec` 只解析 `levelRates` 对象，导致演示规则 2001 `levelRates:{}`、面板显示 0.00%、在线试算恒返回 0 条/0 分。修复：种子改为 `{"strategyType":"MULTI_LEVEL_RATE","calculationMode":"RATE_BPS","levelRates":{"1":500,"2":200}}` 后重建隔离库复测。
  - **中高危 M2（A2.2）**：`frontend-admin/src/views/tenant/system/components/TenantRoleFormDrawer.vue` 内每个权限组都渲染一份 `<a-checkbox-group v-model:value="selectedCodes">`，跨组勾选互相覆盖，最终只保留最后点击组的 1 项；管理员无法通过 UI 配置跨组多权限点角色。
  - **中危 M3（A1.3）**：`frontend-admin/src/views/tenant/distributor/components/DistributorDetailDrawer.vue:84` 在 `loadDetail()` 成功后把 `trail` 重置为单节点，覆盖 `handleSubtreeSelect()` 预设的面包屑栈；点击下级节点后无法返回上一节点。
  - **中危 M1（A2.1）**：`frontend-admin/src/views/tenant/order/OrderListView.vue` 的 `ExportCsvButton` 读取上次已应用的 `appliedQuery`，未点击「查询」时忽略筛选栏当前候选时间——无历史范围时误报「必须选择起止时间」，有历史 90 天范围时按旧范围发出 200 导出（验收中因此误触一次额外导出）。
  - **中低危 M4（A1.4）**：`frontend-admin/src/views/tenant/order/OrderItemListView.vue:323` 与 `ReverseOrderListView.vue:288` 以 `hasLoaded` 判断空态，首次加载后无筛选空数据也显示「当前筛选条件下无匹配记录」，未按 `hasActiveFilters` 区分「暂无数据」。
  - **低危 L1（A1.3）**：`TierListView.vue:138-148`、`TierFormDrawer.vue:149` 使用「直属活跃分销商数」而列表/详情使用「直推有效分销商数」，术语不统一，且晋升条件容器未套 `tabular-nums`。
  - **低危 L2（A1.6）**：`GET /users/{id}/mobile` 在目标用户未填写手机号时返回 HTTP 500/code 50000，疑似应转为业务 400。
  - **低危 L3（A1.1）**：`frontend-admin/src/utils/download.ts` 保留未被生产调用的旧 `exportCsvBlob` fetch 路径（仅历史/测试引用）。
  - **观察**：A1.2 租户 ID 仅 seed 值 1 无法实证雪花 ID 不 404、配置快照抽屉只读加载但保留可编辑控件；A1.5 登录后出现 1 次 `ResizeObserver loop completed with undelivered notifications.`。
  - **未测**：真实雪花 ID 数据（分销商/订单/分润/结算，受种子限制）；可解密 PII 密文与运营账号真实手机号（种子占位/缺手机号）；A2.1 订单 CSV 无比例/PII 列；A1.1 真实 MySQL+Redis 的 `DemoSeedDataMysqlRedisIntegrationTest`（只读红线未启 3306/6379）。
- 隔离环境清理确认：已停止后端 PID 75045（:18603）与前端 PID 75057（:18604），`docker rm -f ld-distro-dms-accept-mysql ld-distro-dms-accept-redis` 删除临时容器；复核 18601–18604 无监听、无 accept 容器、前后端进程已退出；临时 `acc_tmp_` 渠道/角色/账号 6 条记录 `deleted_at` 均非空（接口复核 0 残留）。
