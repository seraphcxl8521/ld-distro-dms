# frontend-admin 二次独立集成复测验收计划（Issue #11 / PR #12）

- 状态：Active（待启动执行）
- 主协调者：主任务协调者（负责测试环境搭建维护、台账登记、主任务对话内 5 分钟巡检、25/30 分钟熔断与最终汇总清理）
- 独立验收执行体：`codex` 智能体（只验不改代码，严禁碰测试环境）
- 创建日期：2026-12-29
- 关联 Issue：[seraphcxl8521/ld-distro-dms#11](https://github.com/seraphcxl8521/ld-distro-dms/issues/11)
- 关联 Draft PR：[seraphcxl8521/ld-distro-dms#12](https://github.com/seraphcxl8521/ld-distro-dms/pull/12)
- 主工作树：`/Volumes/Data_Mac/Workspace/orca/workspaces/ld-distro-dms-admin`（Orca identity：`wt2:local:caa79052-a502-4979-a0c1-ca9687b180b6`）
- 验收分支：`feat/frontend-admin-integration`（基线提交 `2635b06`）
- 子任务 Spec 目录：`docs/exec-plans/active/specs/issue-11-retest/`
- 前序文档：[首轮验收报告](../completed/2026-12-29-frontend-admin-acceptance.md)、[缺陷修复计划](../completed/2026-12-29-frontend-admin-acceptance-bugfix.md)、[QUALITY_SCORE.md](../../QUALITY_SCORE.md)

## 验收目标与大范围覆盖边界

对首轮独立集成验收暴露的 **8 项已修复缺陷（B1、M2、M3、M1、M4、L1、L2、L3）** 进行完整闭环复测，并对平台端与租户端大范围核心链路做回归抽检（覆盖高风险大面，不穷举未改动边角），确认无新引入缺陷，支撑最终验收判定转 Passing。

- **独立验收原则**：`codex` 验收子任务**只验不改代码**，只输出结构化断言与缺陷证据。

## 测试环境管理与防冲突红线

- **主任务独占环境管理**：由主任务在 Wave R0 统一拉起并健康检查一套隔离测试环境，Wave R3 彻底销毁，端口与宿主机默认端口错开：
  - 隔离 MySQL：`127.0.0.1:18601`（独立临时容器，导入 Flyway V1 与修复后 `db/demo/demo_seed.sql`）
  - 隔离 Redis：`127.0.0.1:18602`（独立临时容器）
  - 隔离后端 `dms-app`：`http://127.0.0.1:18603`
  - 隔离前端 `frontend-admin`：`http://127.0.0.1:18604`（代理指向 `:18603`）
- **子智能体环境禁令（防冲突、防错杀组件）**：
  1. 严禁执行 `docker`、`kill`/`pkill`、`make demo-up`、启停后端或前端进程；
  2. 严禁清库、删表、修改核心演示账号密码或停用核心演示租户；
  3. 浏览器验收使用独立无痕上下文，互不共享 `localStorage`；
  4. 所有验收子任务均不开新工作树。
- **并行与串行分层依据**：
  - **Wave R1（4 项只读并行，3 并发滚动）**：静态门禁、`B1` 纯计算试算、`M3/L1/M4` 只读查询、`L2` 空手机号只读接口无写库与限流冲突；
  - **Wave R2（2 项串行独占）**：`R2.1`（`M1` 受控导出与 10 秒 Redis 限流桶）与 `R2.2`（`M2` 跨权限组写操作与临时账号 RBAC 403）涉及共享限流桶与写库，必须串行防互相污染。

## 验收子任务总表

### Wave R0：隔离测试环境搭建与基线探针（主任务独占执行）

- [x] **R0**：启动隔离 MySQL(`:18601`)、Redis(`:18602`)、后端 `dms-app`(`:18603`)、前端 `frontend-admin`(`:18604`)，导入 Flyway V1 与修复后 `demo_seed.sql`（核实规则 2001 为 `levelRates` 结构），确认探针与双端登录就绪。

### Wave R1：只读与无副作用闭环复测（并行，3 并发滚动，不开新工作树）

| 状态 | 编号 | 验收子任务名称 | 预估 | 难度 | 工作树 | 委派智能体 | Spec |
| --- | --- | --- | --- | --- | --- | --- | --- |
| [x] | R1.1 | L3 清理复核 + 静态合规与新增回归单测门禁 | 4m | 2 | 主工作树（只读） | `codex` | [R1.1](specs/issue-11-retest/R1.1-static-and-regression-tests.md) |
| [x] | R1.2 | B1（阻断）闭环复测 + 分润域核心回归 | 5m | 3 | 主工作树（只读） | `codex` | [R1.2](specs/issue-11-retest/R1.2-b1-commission-simulate.md) |
| [x] | R1.3 | M3 + L1 + M4 闭环复测 + 分销商/订单/双通道抽检 | 5m | 2 | 主工作树（只读） | `codex` | [R1.3](specs/issue-11-retest/R1.3-m3-l1-m4-distributor-order.md) |
| [x] | R1.4 | L2 闭环复测 + 结算/系统集成只读回归 | 4m | 2 | 主工作树（只读） | `codex` | [R1.4](specs/issue-11-retest/R1.4-l2-user-mobile-and-readonly.md) |

### Wave R2：限流与写操作闭环复测（串行独占，不开新工作树）

| 状态 | 编号 | 验收子任务名称 | 预估 | 难度 | 工作树 | 委派智能体 | Spec |
| --- | --- | --- | --- | --- | --- | --- | --- |
| [x] | R2.1 | M1（中危）闭环复测 + 受控 CSV 导出与 10 秒限流回归 | 5m | 3 | 主工作树（只读） | `codex` | [R2.1](specs/issue-11-retest/R2.1-m1-export-live-query.md) |
| [ ] | R2.2 | M2（中高危）闭环复测 + 高危护栏与 RBAC 403 回归 | 5m | 3 | 主工作树（只读） | `codex` | [R2.2](specs/issue-11-retest/R2.2-m2-role-checkbox-and-rbac.md) |

### Wave R3：汇总判定与隔离环境清理（主任务独占执行）

- [ ] **R3**：汇总 `R1.1`–`R2.2` 全部断言与 8 项缺陷闭环状态，给出最终判定（Passing / Failing），登记至 `docs/QUALITY_SCORE.md`，彻底停止并清理隔离前端、后端、MySQL 与 Redis 容器，确认零残留。

## 主任务对话内 5 分钟巡检与 25/30 分钟熔断治理协议（强制执行）

1. **派发即登记台账**：每次派发 `codex` 子任务后，立即在下表登记 `dispatchId/sessionId`、`startedAt`（`date +%s`）与状态。
2. **每 5 分钟在主任务对话内巡检（不开独立 automation、严禁派完结束回合、严禁无超时死等）**：
   - 由主任务协调者在**当前主任务对话内**直接执行每 5 分钟巡检（禁止使用阻塞 shell `sleep`/watch 轮询吞掉 `worker_done` 唤醒）；
   - 每次巡检核对 `task-list`、`worker-show` 与真实已运行时长 `elapsed`，并将结果写入「巡检日志」。
3. **第 25 分钟预警交接 + 第 30 分钟硬熔断拆细**：
   - 子任务启动消息前置约定：运行满 25 分钟仍未完成时，先停止新测试，将已执行用例、已确认断言、已发现问题、未执行部分与接续点写入对应 Spec 的「已完成记录」节；
   - 协调者发现运行 ≥ 25 分钟（或连续 2 次巡检无进展）时立即发 `--interrupt` 要求交接，最多等 3 分钟；满 30 分钟无论是否回报，未写入则由协调者读取 `worker-show` 输出代为补全「已完成记录」，再执行 `worker-stop` 停止该子任务并按断点二次拆细重派，跳过已完成部分。
4. **全中文约束**：全部文档、Spec、巡检日志、缺陷记录与 PR 评论一律使用简体中文。

## 运行台账与巡检日志

### 运行台账（派发即登记）

| 任务编号 | dispatchId / sessionId | 验收范围 | startedAt（Unix 秒 / 本地时间） | 状态（running / done / stopped） | 断言统计 / 备注 |
| --- | --- | --- | --- | --- | --- |
| R0 | -（主任务独占） | 隔离环境搭建与基线探针 | - | done | 见下方 R0 说明 |
| R1.1 | ctx_fc943cd9b3a5（task_7675c9b8dc64） | L3 清理复核 + 静态合规与新增回归单测门禁 | 1798522220 / 13:30:20 | done | codex；`make verify-frontend` 0（9 文件 55/55）、后端定向 33/33、L3 已闭环（`download.ts` 无旧 fetch 死代码；`QUALITY_SCORE.md` 种子行数一致；无 `X-Tenant-Id`/硬编码密钥）；13:31 完成 |
| R1.2 | ctx_251de4c624b1（task_705f7b15396c） | B1 闭环复测 + 分润域核心回归 | 1798522220 / 13:30:20 | done | codex；12/12 PASS（`levelRates` `{1:500,2:200}`、配置页 5.00%/2.00%/最大 7.00%、试算 10000 分→700 分=¥7.00、明细 8 条/冲正 1 条/详情 200、pageerror=0；唯一 console 404 为 `/favicon.ico`）；13:33 完成 |
| R1.3 | ctx_203749864f63（task_f30476c40995） | M3+L1+M4 闭环复测 + 分销商/订单/双通道抽检 | 1798522220 / 13:30:20 | done | codex；26 PASS / 1 观察（favicon 404 O1）：M3 8/8（含路由注入 2 层 4001→4002→4004）、L1 3/3、M4 6/6、工作台 1/1、双通道 3/3；pageerror=0；13:38 完成 |
| R1.4 | ctx_d0704626a976（task_8f5837650df1）→ 续测 `ctx_c9ead0b9cc7f`（task_308221e7d5ff） | L2 闭环复测 + 结算/系统集成只读回归 | 1798522316 / 13:31:56（续测 13:38:51） | done | codex；续测 L2 闭环 PASS（`/users/10002/mobile` → HTTP 422 / code 42200「该运营账号未绑定手机号」，浏览器无痕 context fetch 同 422、pageerror=0，无 500/NPE），只读回归沿用 PASS；13:39 完成；结算账户/提现/外部渠道/回调日志只读回归全 PASS，pageerror=0；L2 实测 500 根因是隔离后端 18603 打包时内嵌了旧 `dms-tenant-iam` 快照（主任务 R0 构建顺序问题，非源码缺陷），HEAD 源码与 `target/classes` 含 422 校验；主任务已 `mvn -DskipTests install` + `dms-app` repackage 并验证 jar 内字节码含校验，13:38 重启 18603（新 PID 94772，健康 200）并实测 422/42200「该运营账号未绑定手机号」，已发消息让原 worker 续测 L2 |
| R2.1 | ctx_989f5af0d4d2（task_ad25b0abe4b1） | M1 闭环复测 + 受控 CSV 导出与 10 秒限流回归 | 1798522833 / 13:40:33 | done | codex；13 PASS / 0 FAIL / 0 未测：A 空时间拦截 0 请求、B 旧查询后改超 93 天草稿不点查询拦截 0 请求、C 近 30 天草稿不点查询导出 200 BOM/5 行、资金流水/提现申请一致、429/42900 Retry-After=8 倒计时 7→1 恢复；pageerror=0；13:48 完成 |
| R2.2 | ctx_0ce0c72f0924（task_5e92229e5d4d） | M2 闭环复测 + 高危护栏与 RBAC 403 回归 | 1798523312 / 13:48:32 | running | codex；R2.1 完成释放后串行派发 |

> R0 完成记录（13:29，主协调者）：隔离 MySQL `ld-distro-dms-retest-mysql`（`127.0.0.1:18601`，Flyway V1 迁移 1 项成功、导入修复后 `demo_seed.sql`，`cms_rule` 2001 `rule_config_json` 实测为 `{"levelRates":{"1":500,"2":200},"strategyType":"MULTI_LEVEL_RATE","calculationMode":"RATE_BPS"}`）；隔离 Redis `ld-distro-dms-retest-redis`（`127.0.0.1:18602`，`PING` PONG）；隔离后端 `dms-app`（`127.0.0.1:18603`，由当前 HEAD `2635b06` 重新打包的 jar 启动，`/actuator/health` 200）；隔离前端 `frontend-admin`（`127.0.0.1:18604`，Vite dev 代理 `/api`→`18603`，首页 200，代理登录接口可达）。平台端与租户端登录接口均 `code=0`；演示账号密码仅在隔离库内重置为本地临时值（不写入仓库）。测试凭据文件 `/private/tmp/dms-retest/creds.env`（仅本机临时，权限 600）。

### 巡检日志（主任务对话内每 5 分钟巡检或唤醒时追加）

| 巡检时间 | 触发方式（主任务5分钟巡检 / worker_done / 人工） | 在途任务与已运行时长（分钟） | 核对结果（liveness / 进展） | 处置动作（继续 / 25m 预警 / 30m 熔断） |
| --- | --- | --- | --- | --- |
| 13:29:04（epoch 1798522144） | R0 搭建完成（主任务） | R1 待派发 | 隔离环境 18601–18604 全部就绪（MySQL/Redis 容器、后端 18603、前端 18604），平台/租户登录接口 `code=0`；Orca Run `run_2293c95c9c21` 已创建 | 继续；准备派发 Wave R1（3 并发滚动 R1.1/R1.2/R1.3，R1.4 待槽位） |
| 13:30:20（epoch 1798522220） | 派发登记（主任务） | R1.1–R1.3 0m | 隔离环境 18601–18604 就绪；R1.1/R1.2/R1.3 三个 codex worker 均 start ready（Orca Run `run_2293c95c9c21`）；R1.4 待槽位滚动派发 | 继续；无 25m 预警 |
| 13:31:56（epoch 1798522316） | worker_done 唤醒（R1.1） | R1.2 1.6m / R1.3 1.6m / R1.4 0m | R1.1 完成：`make verify-frontend` 退出码 0（frontend-admin 9 文件 55/55，frontend-mobile 构建成功）；后端定向单测 33/33（DemoSeedSqlTest 5 + TenantUserServiceTest 18 + TenantUserControllerTest 10）；L3 闭环（`utils/download.ts` 无 `exportCsvBlob`/`fetch(` 死代码、现役 `api/http.ts:266`；种子行数 18/3/2 与 `QUALITY_SCORE.md` 一致；`X-Tenant-Id` 在 `api/http.ts:106` 显式 delete；无硬编码密钥）；仅更新 R1.1 Spec 已完成记录；R1.4 派发即 ready | 继续；无 25m 预警 |
| 13:33:46（epoch 1798522426） | worker_done 唤醒（R1.2） | R1.3 3.4m / R1.4 1.8m | R1.2 完成：断言 12/12 PASS，B1 闭环（规则 2001 `levelRates={"1":500,"2":200}`，配置页 5.00%/2.00%/理论最大 7.00%，在线试算 10000 分→2 条 500+200=700 分=¥7.00，明细 total=8、详情 7408/7405 200、冲正 total=1，pageerror=0；唯一 console error 为 `/favicon.ico` 404）；仅更新 R1.2 Spec 已完成记录 | 继续；无 25m 预警 |
| 13:35:24（epoch 1798522524） | 定时巡检（cron，主任务对话） | R1.3 5.1m / R1.4 3.5m | R1.1/R1.2 已 completed；R1.3 `ctx_203749864f63`、R1.4 `ctx_d0704626a976` 均 state=ready、liveness=live、activity=working、lastActivity just now；隔离端口 18601–18604 均 LISTEN（java 18603、node 18604、mysql/redis 经 docker 转发 18601/18602） | 继续；无 25m 预警 |
| 13:37:55（epoch 1798522675） | worker_done 唤醒（R1.4）+ 主任务处置 | R1.3 8.9m | R1.4 回报：只读回归全 PASS，L2 因隔离后端旧包 500（主任务 R0 打包未先 `install`，内嵌旧快照）；主任务定位并修复：`mvn -DskipTests install` 后 `mvn -pl dms-app -DskipTests package spring-boot:repackage`，核对 jar 内 `TenantUserService.decryptUserMobile` 字节码已含 `UNPROCESSABLE_ENTITY` 校验；R1.3 仍 working，待其完成后再重启 18603 并让 R1.4 复测 L2 | 继续；无 25m 预警 |
| 13:38:51（epoch 1798522731） | R1.3 worker_done + 续派 R1.4 复测 | R1.4 复测 0m（13:38:51 起） | R1.3 完成：26 PASS / 1 观察（`/favicon.ico` 404），M3/L1/M4/工作台/双通道全部通过，仅更新其 Spec；主任务用新 jar 重启隔离后端 18603（PID 94772，health 200），直测 `GET /api/tenant/v1/users/10002/mobile` → HTTP 422 `code=42200`「该运营账号未绑定手机号」；已 `send` 让 R1.4 原 worker 续测（reopened，新 dispatch `ctx_c9ead0b9cc7f` / task `task_308221e7d5ff`） | 继续；等待 R1.4 L2 复测回报；无 25m 预警 |
| 13:40:33（epoch 1798522833） | R1.4 续测 worker_done + 派发 R2.1（主任务） | R2.1 0m（13:40:33 起） | Wave R1 全部完成：R1.1（L3 闭环、门禁 55/55 + 后端 33/33）、R1.2（B1 12/12 PASS）、R1.3（26 PASS / 1 观察 favicon 404）、R1.4（L2 续测 422/42200 闭环、只读 PASS）；已串行派发 R2.1 `ctx_989f5af0d4d2`（codex，ready） | 继续；Wave R2 串行独占中（R2.2 待 R2.1 完成后派发）；无 25m 预警 |
| 13:40:55（epoch 1798522855） | 定时巡检（cron，主任务对话） | R2.1 0.4m | R1.1–R1.4 全部 completed；R2.1 `ctx_989f5af0d4d2` state=ready、liveness=live、activity=working、lastActivity just now；隔离端口 18601–18604 全部 LISTEN，后端 health 200、前端 200；工作树干净 | 继续；无 25m 预警 |
| 13:45:42（epoch 1798523142） | 定时巡检（cron，主任务对话） | R2.1 5.2m | R2.1 `ctx_989f5af0d4d2` state=ready、liveness=live、activity=working、lastActivity just now；隔离端口 18601–18604 全部 LISTEN；未收到 worker_done；工作树仅计划文档未提交巡检日志 | 继续；无 25m 预警 |
| 13:48:32（epoch 1798523312） | R2.1 worker_done + 串行派发 R2.2（主任务） | R2.2 0m（13:48:32 起） | R2.1 完成：13 PASS / 0 FAIL / 0 未测，M1 闭环（三场景 + 资金流水/提现一致 + 429/42900 Retry-After=8 倒计时）；仅更新 R2.1 Spec；已串行派发 R2.2 `ctx_0ce0c72f0924`（codex，ready）；隔离端口 18601–18604 仍 LISTEN | 继续；等待 R2.2（Wave R2 最后一项）；无 25m 预警 |

## 结果（完成时填写）

- 最终判定：待执行
- 8 项缺陷闭环矩阵（B1/M2/M3/M1/M4/L1/L2/L3）：待执行
- 断言汇总与新增发现：待执行
- 隔离环境清理确认：待执行
