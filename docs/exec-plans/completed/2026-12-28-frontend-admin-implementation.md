# frontend-admin PC 管理端完整实现（Issue #11）

- 状态：Completed
- 负责人：主协调者（Codex）+ 委派智能体（Antigravity / Claude / Pi）
- 开始日期：2026-12-28
- 关联 Issue：[seraphcxl8521/ld-distro-dms#11](https://github.com/seraphcxl8521/ld-distro-dms/issues/11)
- 主工作树：`/Volumes/Data_Mac/Workspace/orca/workspaces/ld-distro-dms-admin`（Orca identity：`wt2:local:caa79052-a502-4979-a0c1-ca9687b180b6`）
- 主集成分支：`feat/frontend-admin-integration`
- 子任务 Spec 目录：`docs/exec-plans/completed/2026-12-28-frontend-admin-implementation-specs/`
- 关联文档：[DESIGN.md](../../DESIGN.md)、[FRONTEND.md](../../FRONTEND.md)、[SECURITY.md](../../SECURITY.md)、[006-api-contract-and-auth.md](../../design-docs/006-api-contract-and-auth.md)、[008-iam-auth-rbac-and-tenant-context.md](../../design-docs/008-iam-auth-rbac-and-tenant-context.md)、[013-document-query-time-fields-and-controlled-export.md](../../design-docs/013-document-query-time-fields-and-controlled-export.md)

## 目标

按 Apple HIG 浅色视觉基线与双通道隔离架构，完整实现 `frontend-admin`（平台超级管理员端 + 租户运营端）全部 14 个后端 Controller 对应的业务页面、RBAC 权限控制、PII 按需明文查看、高危操作二次确认、全仓统一单据时间筛选与受控 CSV 导出，并通过类型检查、基础范围 Vitest 单测、生产构建及真实后端浏览器核心链路验收。

## 编排策略与执行治理

- **三波次 DAG**：
  - **Wave 1（串行底座，6 项）**：在主工作树 `feat/frontend-admin-integration` 顺序完成并提交中文基线 commit（不开新工作树）；按模块拆分 `src/router/modules/*.ts`，保障 Wave 2 文件级零冲突。
  - **Wave 2（全业务域并行，16 项）**：从 Wave 1 基线切出独立 Orca 子工作树与独立分支，按 **3–4 个并发槽位滚动执行**，完成后逐个合入 `feat/frontend-admin-integration` 并清理子工作树。
  - **Wave 3（串行合入与基础验证，3 项）**：回到主工作树完成工作台、基础范围 Vitest 单测、`make verify-frontend` 与真实后端浏览器联调验收。
- **难度与智能体委派映射**：
  - 难度 `4` → `antigravity`
  - 难度 `3` → `claude`
  - 难度 `2` / `1` → `pi`
- **5 分钟巡检与 30 分钟熔断（可执行版）**：
  - **触发机制**：不做 shell 轮询、watch 脚本（Orca 禁止 poll/watch，会吞掉唤醒邮件）。通过 Orca automation 每 5 分钟向本 Run 的协调者发送一次巡检提醒；未配置 automation 时，退化为“每次被 worker 回报或人工询问时巡检”，并在计划中明确标注巡检不是定时保证，不得写成已执行。
  - **每次巡检固定动作**（记录到执行计划的「巡检日志」）：
    1. `orca orchestration task-list --run <run> --brief` 查看全部任务状态；
    2. 对 `dispatched` 的 worker 执行 `orca orchestration worker-show --dispatch <id> --json`，确认 `liveness` 与 `activity`，区分“正常运行”“卡住”“已失联”；
    3. 检查对应子工作树 `git status --short` 与 Spec「已完成记录」是否更新；
    4. 对已运行 ≥ 30 分钟的 worker 进入熔断流程。
  - **30 分钟熔断（worker 自报 + 协调者裁决）**：
    - worker 启动消息必须附带：“若任务运行超过 30 分钟仍未完成，先停止扩展新改动，在 Spec 的『已完成记录』中写明：已完成文件、已通过检查、未完成项、接续点，再向协调者回报；未写续接记录前不得直接结束。”
    - 协调者巡检发现 worker 已运行 ≥ 25 分钟（或连续 2 次巡检无新进展）且未完成：
      1. 立即发 `--interrupt` 要求停止新改动并写入 Spec「已完成记录」；
      2. 最多等待 3 分钟；若满 30 分钟仍未回报或已失联，由协调者直接根据 `worker-show` 输出与子工作树 `git status` / `git diff --stat` 代为补全「已完成记录」；
      3. 执行 `worker-stop`，不直接丢弃已有进度（必要时先提交中文 WIP commit）；
      4. 把剩余工作拆成更小任务（≤ 5 分钟），新 worker 的 Spec 附接续记录并明确“跳过已完成部分”；
      5. 在「巡检日志」登记熔断时间、原因与拆分明细。
  - **本次执行记录（2026-12-28 至 2026-12-29，Issue #11）**：
    - **巡检未执行**：Wave 1（6 项）、Wave 2（16 项）与 Wave 3（T3.1/T3.2）全程依赖 Orca 的 `worker_done`/`status` 唤醒，每次唤醒只做了 `task-list`/`worker-show` 状态核对，没有按 5 分钟节拍主动巡检，也未配置 automation 巡检提醒。此项为计划偏差，如实登记，不补写为已执行。
    - **熔断触发（仅 1 次）**：Wave 1、Wave 2 共 22 项均在数分钟内完成，未触发熔断；T3.3 运行约 31 分钟（自 T3.2 提交 09:10 起算）仍未完成时，协调者按修订后的熔断规则发出 `--interrupt`，要求先写「已完成记录（用于超时熔断续接）」，worker 写完续接记录后继续并最终完成，未执行 `worker-stop` 与拆细。T3.3 启动时未前置附带 30 分钟续接要求，机制自本次修订起生效。
    - **改进落地**：自本修订起，后续 Run 启动 worker 时统一附带 30 分钟续接要求，并优先配置 Orca automation 每 5 分钟巡检；未配置时在计划中如实标注“按唤醒巡检”而非“每 5 分钟巡检”。
- **全中文约束**：所有文档、Spec、Git commit message、代码注释及 Issue/工作树 comment 一律使用简体中文。

## 子任务总表与进度跟踪

### Wave 1：底座与通用组件（主工作树 `feat/frontend-admin-integration`，不开新工作树）

| 状态 | 编号 | 任务名称 | 预估 | 难度 | 工作树 / 分支 | 委派智能体 | Spec |
| --- | --- | --- | --- | --- | --- | --- | --- |
| [ ] | T1.1 | 依赖、Apple HIG 主题 Token 与全局样式底座 | 5m | 2 | 主工作树 / `feat/frontend-admin-integration` | `pi` | [T1.1](2026-12-28-frontend-admin-implementation-specs/T1.1-theme-and-deps.md) |
| [ ] | T1.2 | 纯函数工具层（金额/万分比/时间/93天/RBAC/CSV下载） | 5m | 2 | 主工作树 / `feat/frontend-admin-integration` | `pi` | [T1.2](2026-12-28-frontend-admin-implementation-specs/T1.2-core-utils.md) |
| [ ] | T1.3 | 双通道 HTTP 拦截器、全局防抖与认证 Store | 6m | 3 | 主工作树 / `feat/frontend-admin-integration` | `claude` | [T1.3](2026-12-28-frontend-admin-implementation-specs/T1.3-http-and-auth-stores.md) |
| [ ] | T1.4 | 双登录页、Apple 布局外壳与模块化 RBAC 路由骨架 | 6m | 3 | 主工作树 / `feat/frontend-admin-integration` | `claude` | [T1.4](2026-12-28-frontend-admin-implementation-specs/T1.4-login-layout-router.md) |
| [ ] | T1.5 | 通用展示与安全护栏组件（PII 30s 明文、高危二次确认） | 5m | 2 | 主工作树 / `feat/frontend-admin-integration` | `pi` | [T1.5](2026-12-28-frontend-admin-implementation-specs/T1.5-shared-security-components.md) |
| [ ] | T1.6 | 通用单据筛选栏与受控 CSV 导出按钮组件 | 6m | 3 | 主工作树 / `feat/frontend-admin-integration` | `claude` | [T1.6](2026-12-28-frontend-admin-implementation-specs/T1.6-filter-and-export-components.md) |

### Wave 2：全业务域并行开发（每项独立 Orca 子工作树 + 独立分支，3–4 并发滚动）

| 状态 | 编号 | 任务名称 | 预估 | 难度 | 子分支名 | 委派智能体 | Spec |
| --- | --- | --- | --- | --- | --- | --- | --- |
| [ ] | T2.1 | 平台端：租户管理全功能 | 6m | 3 | `feat/admin-platform-tenants` | `claude` | [T2.1](2026-12-28-frontend-admin-implementation-specs/T2.1-platform-tenants.md) |
| [ ] | T2.2 | 平台端：平台管理员管理 | 4m | 1 | `feat/admin-platform-admins` | `pi` | [T2.2](2026-12-28-frontend-admin-implementation-specs/T2.2-platform-admins.md) |
| [ ] | T2.3 | 租户端：分销商等级管理 CRUD | 5m | 2 | `feat/admin-distributor-tiers` | `pi` | [T2.3](2026-12-28-frontend-admin-implementation-specs/T2.3-distributor-tiers.md) |
| [ ] | T2.4 | 租户端：分销商列表与状态治理 | 7m | 3 | `feat/admin-distributor-list` | `claude` | [T2.4](2026-12-28-frontend-admin-implementation-specs/T2.4-distributor-list.md) |
| [ ] | T2.5 | 租户端：分销商详情抽屉、紧凑子树与日志 | 6m | 3 | `feat/admin-distributor-detail` | `claude` | [T2.5](2026-12-28-frontend-admin-implementation-specs/T2.5-distributor-detail.md) |
| [ ] | T2.6 | 租户端：分销订单列表、详情抽屉与导出 | 6m | 2 | `feat/admin-orders` | `pi` | [T2.6](2026-12-28-frontend-admin-implementation-specs/T2.6-orders.md) |
| [ ] | T2.7 | 租户端：订单行明细与逆向订单页面（含导出） | 5m | 2 | `feat/admin-order-items-reverse` | `pi` | [T2.7](2026-12-28-frontend-admin-implementation-specs/T2.7-order-items-reverse.md) |
| [ ] | T2.8 | 租户端：分润全量 API 与分润规则列表页 | 5m | 2 | `feat/admin-commission-rule-list` | `pi` | [T2.8](2026-12-28-frontend-admin-implementation-specs/T2.8-commission-rule-list.md) |
| [ ] | T2.9 | 租户端：分润规则独立配置页（覆盖 + 交互试算） | 8m | 4 | `feat/admin-commission-rule-editor` | `antigravity` | [T2.9](2026-12-28-frontend-admin-implementation-specs/T2.9-commission-rule-editor.md) |
| [ ] | T2.10 | 租户端：分润明细（含详情抽屉）与分润冲正（含导出） | 5m | 2 | `feat/admin-commission-records` | `pi` | [T2.10](2026-12-28-frontend-admin-implementation-specs/T2.10-commission-records.md) |
| [ ] | T2.11 | 租户端：结算账户（止付/人工核销）与资金流水（含导出） | 6m | 3 | `feat/admin-settlement-accounts` | `claude` | [T2.11](2026-12-28-frontend-admin-implementation-specs/T2.11-settlement-accounts.md) |
| [ ] | T2.12 | 租户端：提现申请（详情/收款人明文/审批打款/导出） | 7m | 3 | `feat/admin-settlement-withdrawals` | `claude` | [T2.12](2026-12-28-frontend-admin-implementation-specs/T2.12-settlement-withdrawals.md) |
| [ ] | T2.13 | 租户端：打款执行单列表与受控 CSV 导出 | 4m | 1 | `feat/admin-settlement-payouts` | `pi` | [T2.13](2026-12-28-frontend-admin-implementation-specs/T2.13-settlement-payouts.md) |
| [ ] | T2.14 | 租户端：业务配置与外部渠道（含一次性密钥弹窗） | 6m | 3 | `feat/admin-system-channels` | `claude` | [T2.14](2026-12-28-frontend-admin-implementation-specs/T2.14-system-channels.md) |
| [ ] | T2.15 | 租户端：外部回调日志列表与详情抽屉 | 4m | 1 | `feat/admin-system-callbacks` | `pi` | [T2.15](2026-12-28-frontend-admin-implementation-specs/T2.15-system-callbacks.md) |
| [ ] | T2.16 | 租户端：运营账号（明文手机号）与角色权限树 | 6m | 3 | `feat/admin-system-iam` | `claude` | [T2.16](2026-12-28-frontend-admin-implementation-specs/T2.16-system-iam.md) |

### Wave 3：合入、基础测试与联调验收（主工作树 `feat/frontend-admin-integration`，不开新工作树）

| 状态 | 编号 | 任务名称 | 预估 | 难度 | 工作树 / 分支 | 委派智能体 | Spec |
| --- | --- | --- | --- | --- | --- | --- | --- |
| [ ] | T3.1 | 合入 Wave 2 全分支、清理子工作树、实现租户运营工作台 | 6m | 3 | 主工作树 / `feat/frontend-admin-integration` | `claude` | [T3.1](2026-12-28-frontend-admin-implementation-specs/T3.1-merge-and-workbench.md) |
| [ ] | T3.2 | 基础范围 Vitest 单测 + `Makefile` 接入与 `make verify-frontend` | 5m | 2 | 主工作树 / `feat/frontend-admin-integration` | `pi` | [T3.2](2026-12-28-frontend-admin-implementation-specs/T3.2-unit-tests-and-verify.md) |
| [ ] | T3.3 | 真实后端 + 浏览器核心链路联调验收与 `QUALITY_SCORE.md` 归档 | 8m | 3 | 主工作树 / `feat/frontend-admin-integration` | `claude` | [T3.3](2026-12-28-frontend-admin-implementation-specs/T3.3-e2e-verification-and-archive.md) |

## 运行台账与巡检日志

### 运行台账（派发即登记，含 `date +%s` 真实时间戳）

| 任务编号 | dispatchId / sessionId | 工作树 / 分支 | startedAt（Unix 秒 / 本地时间） | 状态（running / done / stopped） | 备注 |
| --- | --- | --- | --- | --- | --- |
| _未执行_ | - | - | - | - | 本次未登记运行台账，Wave 1/2/3 的 dispatch 与状态见 Orca Run `run_0fd36fe3b4b6` |

### 巡检日志（每次 automation 触发或唤醒时追加）

| 巡检时间 | 触发方式（automation / worker_done / 人工） | 在途任务与已运行时长（分钟） | 核对结果（liveness / git 变更） | 处置动作（继续 / 预警 / 熔断拆细） |
| --- | --- | --- | --- | --- |
| _未执行定时巡检_ | - | - | - | 本次未按 5 分钟节拍巡检；仅在 T3.3 运行约 31 分钟时人工检查并触发熔断 |

## 已完成记录（用于超时熔断续接）

> 状态：T3.3 已归档完成，本小节为最终交付快照（原熔断续接快照中的“尚未完成项”均已在提交 `c2ef182` 中完成）。

### 1）已完成并已验证

- 本地环境已就绪（未改仓库跟踪文件，`.env` 为本地复制且已在 `.gitignore`）：
  - Colima 已启动；`make demo-up` 已执行：本地 `.env` 从主工作树 `ld-distro-dms/.env` 复制（原 `ld-distro-dms-export` 遗留库已重建为全新 `ld_distro_dms`），MySQL 8.0 + Redis 7 运行中（3306/6379），Flyway V1 迁移 + `db/demo/demo_seed.sql` 导入成功。
  - 后端：`dms-app/target/dms-app-0.1.0-SNAPSHOT.jar` 已通过 `mvn -pl dms-app -DskipTests package spring-boot:repackage` 打包为 63M 可执行 JAR，监听 `127.0.0.1:8080`，`/actuator/health` 200，日志 `/tmp/dms-e2e-backend.log`。
  - 前端：`frontend-admin` Vite dev 监听 `127.0.0.1:5173`（`/api` 代理 8080），日志 `/tmp/dms-e2e-frontend.log`。
  - 本地演示数据（仅改本地库，未改种子文件）：平台超管 `10001`、租户 `DEMO_TENANT` / `demo_admin`、分销商 `13900001234`（id `2137723311162712065`，`stl_account.withdrawable_amount=500000`），并生成提现单 `WD2137723410395750402`（id `2137723410399944706`）；本地演示密码为临时值，不写入仓库文档。
- 浏览器（orca-cli 内置浏览器）已实测通过：
  - 平台端：`/platform/login` 登录 → `/platform/tenants` 租户列表（DEMO_TENANT 行）→ 详情抽屉 → 业务配置快照抽屉 → `/platform/admins` 平台管理员列表。
  - 双通道隔离：浏览器另开标签页 `/tenant/login` 登录；`localStorage` 中 `dms_platform_token` 与 `dms_tenant_token` 同时存在且不相等（`same:false`）。
  - 租户端：运营工作台 4 张待办卡片均加载真实总数；分销商列表/详情抽屉/下级子树；分润规则配置页（额度改为 10% 保存成功升为 v2，执行在线试算得到 ¥10.00 直推分润明细，无控制台异常）。
  - 分销订单：未选时间导出被前端预检拦截（“导出必须同时选择开始时间与结束时间”）；开始时间改 2026-01-15、结束时间 2026-12-30 预检拦截“导出时间跨度不能超过 93 天”；选近 90 天后查询并导出成功（含 UTF-8 BOM CSV 下载）；连续点击触发真实 `429` 限流，按钮置灰并显示“请等待 8s”倒计时与“导出过于频繁，请 9 秒后重试”提示。
  - 提现申请：列表 → 详情抽屉 → 收款人明文查看（`demo-payee@example.test (演示收款人)`，`29s 后隐藏` 倒计时）→ 审批通过打开高危二次确认弹窗（含受影响对象与原因必填，已取消不提交）；拒绝弹窗空原因校验“请填写操作原因”拦截 → 填原因确认后状态变为“已拒绝”。
  - 分销商明文手机号：点击查看后展示 `13900001234` 且显示 `29s 后隐藏` 倒计时。
- 缺陷修复（已修改文件）：
  - **雪花 ID 精度丢失**：后端 Long 雪花 ID（如提现单 id `2137723410399944706`）被浏览器 `JSON.parse` 舍入为 `2137723410399944700`，导致提现详情请求 `/settlement/withdrawals/2137723410399944700` 返回 404“提现申请不存在”。
  - 修复：新增 `frontend-admin/src/utils/json.ts`（`parseJsonPreservingIds` 将超出安全整数的整数字面量保留为字符串），接入 `frontend-admin/src/api/http.ts` axios `transformResponse`；新增 `frontend-admin/src/utils/__tests__/json.spec.ts`（3 个用例）。已通过 `pnpm type-check` 与 `pnpm test`（6 文件 39/39）；浏览器复测提现详情/明文/拒绝均正常。

### 2）已通过检查

- `make verify-frontend` 退出码 0：`frontend-admin` 类型检查 + Vitest 6 文件 39/39 + 生产构建；`frontend-mobile` 类型检查 + H5 + 微信小程序构建。

### 3）未完成项与已知限制（不影响本次验收）

- ~~本地演示库订单/分润明细/打款单为空态，相关页面的有数据渲染未做浏览器实测，仅由单测与构建覆盖。~~ **2026-12-29 已解除**：`demo_seed.sql` 已补充订单 4、订单行 5、归因快照 4、逆向单 1、分润明细 8、分润冲正 1、资金流水 18、提现 3（WD20260001/2/3）、打款执行单 2、回调日志 2、待审核分销商 1 的演示数据（提交 `6048e56`），`DemoSeedSqlTest`（4 项）+ `DemoSeedDataMysqlRedisIntegrationTest`（1 项真实 MySQL+Redis）+ 真实 HTTP 接口均验证各列表返回有数据；浏览器端重跑未做，由 HTTP/查询服务断言覆盖。
- 演示种子分销商密文为非法占位串，明文查看返回 400（非前端缺陷），已用新建本地演示分销商验证通过。
- 跨浏览器与无障碍专项未测；`frontend-admin` 仍有 chunk >500 kB 构建提示。
- 本地联调后端/前端进程已停止，本地 `.env` 与本地库修改未提交。

### 4）接手所需命令与环境信息

- 后端日志 `/tmp/dms-e2e-backend.log`，端口 `8080`；前端 `http://127.0.0.1:5173`，日志 `/tmp/dms-e2e-frontend.log`。
- 重启后端：`set -a; . ./.env; set +a; /opt/homebrew/opt/openjdk@21/bin/java -jar dms-app/target/dms-app-0.1.0-SNAPSHOT.jar --server.port=8080 --spring.profiles.active=dev`。
- 重启前端：`cd frontend-admin && pnpm dev --host 127.0.0.1 --port 5173 --strictPort`。
- 演示账号：平台超管 `10001`；租户 `DEMO_TENANT` / `demo_admin`；本地演示密码与 `.env` 均为本机临时值，不写入仓库文档（需重跑联调时按 `db/demo/demo_seed.sql` 的演示账号初始化流程重新设置）。

## 验证

- 命令或检查：
  - `cd frontend-admin && pnpm type-check && pnpm test && pnpm build`
  - `make verify-frontend`
  - 真实后端 + 浏览器核心链路联调
- 预期结果：
  - 类型检查、基础范围单测与生产构建全部 0 报错；
  - 平台端与租户端核心链路联调通过，无控制台未捕获异常、无跨通道 Token 串号。

## 结果（完成时填写）

- 实际结果：已完成。`frontend-admin` 平台端与租户端核心链路已连接真实本地后端（`127.0.0.1:8080`，MySQL 8.0 + Redis 7 + `db/demo/demo_seed.sql`）在 Orca 内置浏览器中实测通过；联调发现并修复 2 个缺陷（雪花 ID 精度丢失导致提现详情/分销商详情等 ID 查询失效，以及相关 Vue prop 类型告警与 UI 告警）。
- 验证证据：
  - `make verify-frontend` 退出码 0：`frontend-admin` `pnpm install` + `vue-tsc --noEmit` + `vitest run`（6 文件 39/39 通过，含新增 `json.spec.ts` 3 项）+ `vite build`（约 2.9s 构建成功，仅有历史 chunk >500 kB 提示）；`frontend-mobile` `vue-tsc --noEmit` + `build:h5` + `build:mp-weixin` 均成功（仅 wot-design-uni sass 弃用警告）。
  - 浏览器实测（`orca browser`，`http://127.0.0.1:5173` → 代理 `/api` 至 8080）：
    - 平台端：`/platform/login` 超管登录 → `/platform/tenants` 租户列表（DEMO_TENANT）→ 详情抽屉 → 业务配置快照抽屉 → `/platform/admins` 平台管理员列表；
    - 双通道隔离：同浏览器另一标签页 `/tenant/login` 登录 `DEMO_TENANT/demo_admin`，`localStorage` 中 `dms_platform_token` 与 `dms_tenant_token` 同时存在且不同（`same:false`），租户请求头无 `X-Tenant-Id`；
    - 租户端：运营工作台 4 张待办卡片加载真实总数；分销商列表/详情抽屉/下级子树（空态“暂无下级分销商”）/明文手机号查看（`13900001234`，`29s 后隐藏` 倒计时）；分销订单未选时间导出被预检拦截“导出必须同时选择开始时间与结束时间”，跨 2026-01-15~2026-12-30 预检拦截“导出时间跨度不能超过 93 天”，近 90 天导出成功（CSV 下载），连续点击触发真实 `429` 限流并显示“请等待 8s”倒计时与“导出过于频繁，请 9 秒后重试”；分润规则独立配置页保存升为 v2 后在线试算得出 ¥10.00 直推分润明细；提现申请详情抽屉、收款人明文（`demo-payee@example.test (演示收款人)` + `29s 后隐藏`）、审批通过/拒绝高危二次确认弹窗（原因必填校验“请填写操作原因”，填写后确认拒绝 → 状态“已拒绝”）；
    - 浏览器控制台：新建标签页完成详情/子树/提现详情操作后仅剩 `[vite] connecting/connected` debug 日志，无未捕获 JS/Promise 异常与 Vue 告警。
  - 缺陷与修复：
    - 雪花 ID 精度丢失：后端 Long 雪花 ID 超出 JS 安全整数，`JSON.parse` 舍入导致 `/settlement/withdrawals/2137723410399944700` 404“提现申请不存在”；新增 `frontend-admin/src/utils/json.ts`（`parseJsonPreservingIds`）并接入 `frontend-admin/src/api/http.ts` axios `transformResponse`，JSON 中超出安全范围的整数字面量保留为字符串；同步新增 `EntityId = string | number` 类型收敛 API/抽屉 ID 字段与参数，修复 Vue prop 类型告警；`RuleSimulatePanel` 的 `row-key` 去掉 `index` 参数、`WithdrawalDetailDrawer` 与 `DistributorDetailDrawer` 的 `a-descriptions` `span` 配平以消除 ant-design-vue 告警。
  - 本次联调时本地演示库订单/分润明细/打款单数据为空态（库内对应表 0 行）；**2026-12-29 已在 `demo_seed.sql` 补充上述演示数据并验证**（提交 `6048e56`，`make verify-backend` 373/373、`make verify-integration` 39/39、真实 HTTP 列表接口均返回有数据），详见 `docs/QUALITY_SCORE.md` 2026-12-29「演示种子补充与测试验证」记录；演示种子分销商密文为非法占位串，明文查看返回 400 由新建本地演示分销商验证通过（非产品缺陷）。
- 与计划的偏差：原计划“子任务 Spec 目录”随计划归档迁至 `docs/exec-plans/completed/2026-12-28-frontend-admin-implementation-specs/`；巡检与熔断执行情况按「编排策略与执行治理」中已补充的原文保留（巡检未定时执行；T3.3 运行约 31 分钟时按协调者要求在计划中先写入「已完成记录（用于超时熔断续接）」后继续收尾，熔断触发 1 次）。
- 遗留技术债：无新增阻断项。备注：`frontend-admin` 仍有历史 chunk >500 kB 提示，未在本次范围处理。
