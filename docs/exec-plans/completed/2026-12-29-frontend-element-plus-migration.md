# frontend-admin 组件库迁移至 Element Plus 执行计划

- **状态**：Completed
- **负责人**：待指定
- **开始日期**：2026-12-29
- **关联 Issue**：[#13 refactor(frontend-admin): 将 PC 管理端组件库从 Ant Design Vue 4 迁移至 Element Plus](https://github.com/seraphcxl8521/ld-distro-dms/issues/13)
- **关联文档**：[004-tech-stack-and-infrastructure.md](../../design-docs/004-tech-stack-and-infrastructure.md)、[FRONTEND.md](../../FRONTEND.md)、[DESIGN.md](../../DESIGN.md)、[SECURITY.md](../../SECURITY.md)
- **主工作树**：`/Volumes/Data_Mac/Workspace/orca/workspaces/ld-distro-dms-element-plus`
- **主开发分支**：`feat/frontend-element-plus`（基于 `main` `e1cd8df`）
- **子任务 Spec 目录**：`docs/exec-plans/completed/2026-12-29-frontend-element-plus-migration-specs/`

## 目标

将 `frontend-admin`（PC 管理端）从 Ant Design Vue 4（`ant-design-vue` + `@ant-design/icons-vue`）一次性全量迁移至 **Element Plus**（`element-plus` + `@element-plus/icons-vue`），严格保持 1:1 业务与交互等价及 Apple HIG 浅色视觉基线，迁移完成后彻底移除 Ant Design 依赖与 `.ant-*` 样式残留，通过基础范围验证并同步更新权威文档。

## 背景与约束

1. **全量彻底替换**：涉及 `frontend-admin` 共 58 个 `.vue` 文件（4 个纯原生组件 `MoneyText`/`PercentText`/`PageHeader`/`StatusBadge` 无需改动，实际迁移 54 个 `.vue` 文件）以及 `package.json`、`main.ts`、`api/http.ts`、`styles/apple-theme.scss`；完成后彻底卸载 `ant-design-vue` 与 `@ant-design/icons-vue`。
2. **并行期编译过渡策略**：Wave 0（`T0`）安装 `element-plus` / `@element-plus/icons-vue` 并配置 CSS 变量，**过渡期暂保留 `ant-design-vue` 依赖不卸载**，使 Wave 1 & Wave 2 全部 16 个并行工作树可独立通过 `pnpm type-check` 与 `pnpm test`；Wave 3（`T3.1`）合流全部子分支后再彻底卸载 Ant Design 并执行全仓零残留扫描。
3. **引入方式**：全局引入 `ElementPlus` + `element-plus/dist/index.css` + 中文 locale `zhCn`，图标按需从 `@element-plus/icons-vue` 显式导入，不引入 `unplugin-*` 自动导入插件。
4. **视觉与交互红线**：
   - 严格保留 `docs/DESIGN.md` 的 Apple HIG 浅色视觉基线（主色 `#0071E3`、画布 `#F5F5F7`、卡片 `#FFFFFF`、毛玻璃顶栏、1px `#E5E5EA` 细边框、`tabular-nums` 等宽数字），改用 Element Plus CSS 变量（`--el-color-primary` 等）+ 少量 SCSS 覆写替代 `appleTheme.ts`。
   - 表格与分页（27 处 `a-table`）统一使用原生 `<el-table>` + `<el-table-column>` + 独立 `<el-pagination>`，不做额外抽象封装。
   - `DocumentFilterBar` 使用 `<el-date-picker type="datetimerange" format="YYYY-MM-DD HH:mm:ss" value-format="YYYY-MM-DDTHH:mm:ss" />`，保留外置 4 个快捷按钮（今天 / 近 7 天 / 近 30 天 / 近 90 天）及 `[from, to)` 语义与 `draft-change` 实时同步。
   - 严格保持路由、API 契约、RBAC、高危二次确认校验、`ExportCsvButton` 93 天/42219/42900 倒计时、PII 30 秒自动恢复脱敏与抽屉关闭销毁机制 100% 等价。

## 范围与非目标

- **范围**：`frontend-admin` 全量组件库迁移、基础范围构建/单测/浏览器冒烟验证、权威文档同步（`004`、`FRONTEND.md`、`DESIGN.md`、`AGENTS.md`、`QUALITY_SCORE.md`）。
- **非目标**：不触碰 `frontend-mobile`、后端 Java 代码、数据库迁移脚本、`GLOSSARY.md` 与 `docs/exec-plans/completed/` 历史归档；不做深色模式、国际化或全页面全路径自动化 E2E。

## 并行编排与波次规划（8 并发）

> 委派规则：**难度 4 → `antigravity`**｜**难度 3 → `claude`**｜**难度 2 / 1 → `pi`**

- **Wave 0（串行底座，主工作树）**：`T0`
- **Wave 1（8 并发，各自独立工作树）**：`T1.1`、`T1.2`、`T1.3`、`T1.4`、`T1.5`、`T1.6`、`T1.7`、`T1.8`
- **Wave 2（8 并发，各自独立工作树）**：`T2.1`、`T2.2`、`T2.3`、`T2.4`、`T2.5`、`T2.6`、`T2.7`、`T2.8`
- **Wave 3（串行合流、基础测试与文档同步，主工作树）**：`T3.1` → `T3.2` → `T3.3`

## 子任务台账（派发即登记）

| 编号 | 波次 | 子任务名称 | 新工作树 / 子分支 | 预估时长 | 难度 | 委派智能体 | Spec | 状态 | 派发时间 | 已完成检查点 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| T0 | Wave 0 | 底座依赖与 Apple HIG 变量初始化 | 否（主工作树 / `feat/frontend-element-plus`） | 5 分钟 | 3 | `claude` | [T0](2026-12-29-frontend-element-plus-migration-specs/T0-foundation-and-theme.md) | Done | 2026-12-29 18:23 | a499f60；type-check/test 55/55/build 通过 |
| T1.1 | Wave 1 | 核心业务与安全公共组件 | 是（`feat/ep-t1-1-common-components`） | 5–6 分钟 | 3 | `claude` | [T1.1](2026-12-29-frontend-element-plus-migration-specs/T1.1-common-components.md) | Done | 2026-12-29 18:27 | 5c2626e；type-check/test 55/55/build；零残留 |
| T1.2 | Wave 1 | 布局外壳、登录、工作台与错误页 | 是（`feat/ep-t1-2-layout-auth-workbench`） | 5–6 分钟 | 2 | `pi` | [T1.2](2026-12-29-frontend-element-plus-migration-specs/T1.2-layout-auth-workbench.md) | Done | 2026-12-29 18:27 | 7e2ed79；type-check/test 55/55；零残留 |
| T1.3 | Wave 1 | 平台端租户与管理员模块 | 是（`feat/ep-t1-3-platform`） | 6–7 分钟 | 2 | `pi` | [T1.3](2026-12-29-frontend-element-plus-migration-specs/T1.3-platform.md) | Done | 2026-12-29 18:27 | 186081c；type-check/test 55/55/build；零残留 |
| T1.4 | Wave 1 | 分销商详情、子树与高危弹窗 | 是（`feat/ep-t1-4-distributor-detail`） | 6–7 分钟 | 3 | `claude` | [T1.4](2026-12-29-frontend-element-plus-migration-specs/T1.4-distributor-detail.md) | Done | 2026-12-29 18:27 | 54471e5；type-check/test 55/55；零残留 |
| T1.5 | Wave 1 | 分销商与等级列表及建档 | 是（`feat/ep-t1-5-distributor-lists`） | 5–6 分钟 | 2 | `pi` | [T1.5](2026-12-29-frontend-element-plus-migration-specs/T1.5-distributor-lists.md) | Done | 2026-12-29 18:27 | 4c7117c；type-check/test 55/55/build；零残留 |
| T1.6 | Wave 1 | 分润规则编辑主视图 | 是（`feat/ep-t1-6-commission-rule-edit`） | 6–8 分钟 | 4 | `antigravity` | [T1.6](2026-12-29-frontend-element-plus-migration-specs/T1.6-commission-rule-edit.md) | Done | 2026-12-29 18:27 | cbea165；type-check/test 55/55；零残留 |
| T1.7 | Wave 1 | 分润规则覆盖配置组件 | 是（`feat/ep-t1-7-rule-override`） | 6–7 分钟 | 3 | `claude` | [T1.7](2026-12-29-frontend-element-plus-migration-specs/T1.7-rule-override.md) | Done | 2026-12-29 18:27 | cf464d6；type-check/test 55/55；零残留 |
| T1.8 | Wave 1 | 分润在线试算面板 | 是（`feat/ep-t1-8-rule-simulate`） | 5–6 分钟 | 3 | `claude` | [T1.8](2026-12-29-frontend-element-plus-migration-specs/T1.8-rule-simulate.md) | Done | 2026-12-29 18:27 | 84a8efd；type-check/test 55/55/build；零残留 |
| T2.1 | Wave 2 | 提现申请与打款执行单 | 是（`feat/ep-t2-1-withdrawal-payout`） | 6–7 分钟 | 3 | `claude` | [T2.1](2026-12-29-frontend-element-plus-migration-specs/T2.1-withdrawal-payout.md) | Done | 2026-12-29 18:33 | c6c911a；type-check/test 55/55；零残留 |
| T2.2 | Wave 2 | 结算账户与资金流水 | 是（`feat/ep-t2-2-settlement-account-ledger`） | 5–6 分钟 | 2 | `pi` | [T2.2](2026-12-29-frontend-element-plus-migration-specs/T2.2-settlement-account-ledger.md) | Done | 2026-12-29 18:33 | 12d6a7d；type-check/test 55/55；零残留 |
| T2.3 | Wave 2 | 业务配置与外部渠道 | 是（`feat/ep-t2-3-setting-channel`） | 6–7 分钟 | 3 | `claude` | [T2.3](2026-12-29-frontend-element-plus-migration-specs/T2.3-setting-channel.md) | Done | 2026-12-29 18:33 | f53c4c2；type-check/test 55/55/build；零残留 |
| T2.4 | Wave 2 | 运营账号与角色权限 | 是（`feat/ep-t2-4-iam-user-role`） | 6–7 分钟 | 3 | `claude` | [T2.4](2026-12-29-frontend-element-plus-migration-specs/T2.4-iam-user-role.md) | Done | 2026-12-29 18:33 | 84d10c6；type-check/test 55/55/build；零残留 |
| T2.5 | Wave 2 | 回调日志与详情抽屉 | 是（`feat/ep-t2-5-callback-log`） | 4–5 分钟 | 2 | `pi` | [T2.5](2026-12-29-frontend-element-plus-migration-specs/T2.5-callback-log.md) | Done | 2026-12-29 18:33 | 88b26a8；type-check/test 55/55；零残留 |
| T2.6 | Wave 2 | 分销订单列表与详情抽屉 | 是（`feat/ep-t2-6-order-main`） | 5–6 分钟 | 2 | `pi` | [T2.6](2026-12-29-frontend-element-plus-migration-specs/T2.6-order-main.md) | Done | 2026-12-29 18:33 | 7c77b5d；type-check/test 55/55；零残留 |
| T2.7 | Wave 2 | 订单行明细与逆向订单列表 | 是（`feat/ep-t2-7-order-sub`） | 4–5 分钟 | 1 | `pi` | [T2.7](2026-12-29-frontend-element-plus-migration-specs/T2.7-order-sub.md) | Done | 2026-12-29 18:33 | 26f12c3；type-check/test 55/55；零残留 |
| T2.8 | Wave 2 | 分润规则/明细/冲正列表与详情 | 是（`feat/ep-t2-8-commission-lists`） | 5–6 分钟 | 2 | `pi` | [T2.8](2026-12-29-frontend-element-plus-migration-specs/T2.8-commission-lists.md) | Done | 2026-12-29 18:33 | 0fe8d17；type-check/test 55/55/build；零残留 |
| T3.1 | Wave 3 | 分支合流、卸载 Ant Design 与零残留清理 | 否（主工作树 / `feat/frontend-element-plus`） | 5–6 分钟 | 3 | `claude` | [T3.1](2026-12-29-frontend-element-plus-migration-specs/T3.1-merge-cleanup.md) | Done | 2026-12-29 18:54 | 2921568；16 分支合流；零残留；type-check/test 55/55/build；子工作树与分支已清理 |
| T3.2 | Wave 3 | 基础范围验证与浏览器冒烟测试 | 否（主工作树 / `feat/frontend-element-plus`） | 5–6 分钟 | 2 | `pi` | [T3.2](2026-12-29-frontend-element-plus-migration-specs/T3.2-basic-verification.md) | Done | 2026-12-29 18:57 | 007401b；make verify-frontend 通过；浏览器冒烟全 PASS，console 0 error；未改业务源码 |
| T3.3 | Wave 3 | 权威文档同步与结果登记 | 否（主工作树 / `feat/frontend-element-plus`） | 4–5 分钟 | 1 | `pi` | [T3.3](2026-12-29-frontend-element-plus-migration-specs/T3.3-docs-sync.md) | Done | 2026-12-29 19:07 | 权威文档同步；计划与 Spec 已归档至 `completed/`；文档核对无过时表述 |

## 主任务巡检与超时熔断协议

1. **派发即登记台账**：每次派发子任务后，立即更新上表中的「状态」「派发时间」与子工作树路径。
2. **每 5 分钟巡检并播报**：主任务必须开启 5 分钟定时巡检，并在**主任务对话中直接输出巡检进度**（逐项列出运行中/已完成/阻塞子任务及最近产出），严禁派发后直接结束回合或无超时死等。
3. **第 25 分钟预警交接**：任意子任务运行满 25 分钟仍未交付时，主任务立即发出交接预警，要求子智能体暂停新改动、提交已完成文件并整理剩余清单。
4. **第 30 分钟硬熔断 + 强制留痕 + 再拆细**：
   - 满 30 分钟强制熔断停止该子任务；
   - **停止前强制要求智能体记录已完成工作**（写入对应 Spec 的「已完成记录」节并提交已有改动），以便主任务二次拆分时直接识别并跳过已完成文件，避免重复执行；
   - 主任务针对剩余文件进一步拆细（≤ 5 分钟粒度）后重新派发。

## 验证

- 命令与检查：
  - `rg -n 'ant-design-vue|@ant-design|<a-|\.ant-' frontend-admin/src` 返回 0 命中；
  - `make verify-frontend`（包含 `frontend-admin` 的 `pnpm type-check`、`pnpm test` 55 项单测、`pnpm build` 及 `frontend-mobile` 构建）；
  - 浏览器基础冒烟验证（双通道登录、工作台、单据筛选与导出、分销商详情抽屉、高危确认弹窗）。
- 预期结果：全部通过且无控制台未捕获异常，Apple HIG 浅色视觉与原有业务交互等价。

## 风险与回退

- **风险**：`el-table` 列宽/固定列、`el-date-picker` 范围清空返回 `null`、`el-drawer` 关闭销毁时机、`.ant-*` 样式遗漏导致局部排版偏差。
- **回退**：Wave 1/2 均在独立子分支与独立工作树作业，单任务失败可直接回滚或基于已留痕检查点重拆，不影响主分支 `feat/frontend-element-plus` 与 `main`。

## 结果（完成时填写）

- 实际结果：已完成 `frontend-admin` 组件库由 Ant Design Vue 4 全量迁移至 Element Plus：Wave 1/2 共 16 个分支合流（提交 `2921568`），迁移 54 个 `.vue` 文件（4 个纯原生组件未改动），卸载 `ant-design-vue` 与 `@ant-design/icons-vue`，`frontend-admin/src` 零残留；T3.2 基础范围验证与浏览器冒烟全部通过；T3.3 同步 `docs/design-docs/004-tech-stack-and-infrastructure.md`、`docs/FRONTEND.md`、`docs/DESIGN.md`、`AGENTS.md` 与 `docs/QUALITY_SCORE.md`，并按 `docs/PLANS.md` 归档计划与 Spec 至 `docs/exec-plans/completed/`。
- 验证证据：`make verify-frontend` 退出码 0（`frontend-admin` `pnpm type-check` 0 报错 + Vitest 9 文件 55/55 + `vite build` 成功；`frontend-mobile` `type-check` + `build:h5` + `build:mp-weixin` 成功）；`rg -n 'ant-design-vue|@ant-design|<a-|\.ant-' frontend-admin/src` 0 命中；Orca 内置浏览器基础冒烟全 PASS（平台端/租户端登录与工作台、租户管理表格与右侧抽屉、单据筛选栏与快捷按钮/导出预校验、分销商详情树与 PII 明文、高危确认弹窗），console 0 error/warning，`body` 背景 `#F5F5F7`、`--el-color-primary` `#0071e3`；文档核对 `rg -n 'ant-design-vue|Ant Design|ConfigProvider|appleTheme' docs/FRONTEND.md docs/DESIGN.md docs/design-docs/004-tech-stack-and-infrastructure.md`（历史设计决策表述除外）无过时表述；详见 `docs/QUALITY_SCORE.md` 与 `docs/exec-plans/completed/2026-12-29-frontend-element-plus-migration-specs/T3.2-basic-verification.md`。
- 与计划的偏差：无业务实现偏差，T3.2 未修改任何业务源码、样式或依赖；本地演示种子 4001 占位密文导致「查看明文」返回参数错误（占位数据非 UI 缺陷），另以本地临时分销商复验明文展示与 30 秒倒计时；本地演示库保留 1 条本次冒烟临时分销商记录（仅本地容器，未写入仓库）；T3.2 验证环境准备（本地 `.env` 占位副本与演示账号临时密码哈希重置）均未入库。
- 遗留技术债：本次迁移未新增阻断或待修复技术债；未测项为非 Chromium 浏览器、无障碍专项、深色模式（非目标）、全页面全路径深链 E2E 与 `frontend-mobile` 真机/浏览器 E2E（`frontend-mobile` 仅执行构建门禁）；既有 `TD-002`~`TD-006` 保持现状。
