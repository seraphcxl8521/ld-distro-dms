# T0：底座依赖与 Apple HIG 变量初始化

- **关联 Issue**：[#13](https://github.com/seraphcxl8521/ld-distro-dms/issues/13)
- **所属波次**：Wave 0（串行底座）
- **工作树 / 分支**：主工作树 `/Volumes/Data_Mac/Workspace/orca/workspaces/ld-distro-dms-element-plus` / `feat/frontend-element-plus`（不开新工作树）
- **预估时长**：5 分钟
- **难度打分**：3
- **委派智能体**：`claude`
- **参考权威文档**：`docs/DESIGN.md`、`docs/FRONTEND.md`

## 目标

安装 `element-plus`（2.x 稳定版）与 `@element-plus/icons-vue`，完成 Element Plus 全局中文 locale、Apple HIG CSS 变量与 `api/http.ts` 全局提示迁移，并提交基线 commit 供 Wave 1/2 并行工作树分叉。

## 允许修改的文件边界

- `frontend-admin/package.json`、`frontend-admin/pnpm-lock.yaml`
- `frontend-admin/src/main.ts`
- `frontend-admin/src/App.vue`
- `frontend-admin/src/api/http.ts`
- `frontend-admin/src/styles/apple-theme.scss`、`frontend-admin/src/styles.css`

## 实现要求

1. 安装 `element-plus` 与 `@element-plus/icons-vue`；**过渡期暂保留 `ant-design-vue` 与 `@ant-design/icons-vue` 不卸载**（留待 `T3.1` 合流后统一卸载），确保 Wave 1/2 各并行工作树可独立通过 `pnpm type-check`。
2. 在 `src/main.ts` 中引入 `ElementPlus`、`element-plus/dist/index.css` 与 `element-plus/es/locale/lang/zh-cn`，注册 `app.use(ElementPlus, { locale: zhCn })`（过渡期保留 Antd 注册不破坏未迁移页面）。
3. 在 `src/App.vue` 中接入 `<el-config-provider :locale="zhCn">`（过渡期外层可暂保留 `<a-config-provider>`，由 `T3.1` 清理）。
4. 在 `src/api/http.ts` 将 `message` 替换为 `ElMessage`，保持 401 并发防抖提示与 `TENANT_SUSPENDED` / `40305` 处理逻辑完全等价。
5. 在 `src/styles/apple-theme.scss` 中补充 Element Plus CSS 变量覆盖（`--el-color-primary: #0071e3`、`--el-color-primary-light-3`、`--el-color-success: #34c759`、`--el-color-warning: #ff9500`、`--el-color-danger: #ff3b30`、`--el-border-color: #e5e5ea`、`--el-text-color-primary: #1d1d1f`、`--el-text-color-secondary: #6e6e73`、`--el-text-color-placeholder: #86868b`、`--el-border-radius-base: 8px`、`--el-font-family` 等）以及 `.apple-table` 对应 `.el-table` / `.el-pagination` 的紧凑样式与 `tabular-nums`。

## 验收标准

- `cd frontend-admin && pnpm install && pnpm type-check && pnpm test && pnpm build` 全部通过。
- `git commit` 干净落盘至 `feat/frontend-element-plus`，作为 Wave 1/2 分叉基线。

## 已完成记录（用于超时熔断续接）

- 已新建/修改文件：
  - `frontend-admin/package.json`、`frontend-admin/pnpm-lock.yaml`：新增 `element-plus@^2.14.10`、`@element-plus/icons-vue@^2.3.2`（`pnpm add`），保留 `ant-design-vue` 与 `@ant-design/icons-vue` 不卸载。
  - `frontend-admin/src/main.ts`：引入 `ElementPlus`、`element-plus/dist/index.css`、`zhCn`（`element-plus/es/locale/lang/zh-cn`），注册 `app.use(ElementPlus, { locale: zhCn })`；过渡期保留 `Antd` 注册与 `reset.css`。
  - `frontend-admin/src/App.vue`：外层新增 `<el-config-provider :locale="elementZhCn">`，保留内层 `<a-config-provider>`。
  - `frontend-admin/src/api/http.ts`：`message` 替换为 `ElMessage`（`warning` / `error` 调用点不变），`notify` 防抖与 `handleAuthFailure` 的 401 / 40302 / 40305 / 普通 403 逻辑未改动。
  - `frontend-admin/src/styles/apple-theme.scss`：`:root` 补充 Element Plus CSS 变量（primary/success/warning/danger/error、border、text、bg、radius、font-family），新增 `.el-table` 与 `.el-pagination__total` 紧凑样式及 `tabular-nums`；原 `.ant-*` 规则过渡期保留。
  - `frontend-admin/src/styles.css`：未改动（已通过 `@import './styles/apple-theme.scss'` 引入变量）。
- 已通过检查：
  - `cd frontend-admin && pnpm install` → `Already up to date`（Done in 153ms）。
  - `pnpm type-check`（`vue-tsc --noEmit`）→ 通过，无输出。
  - `pnpm test`（`vitest run`）→ 9 个测试文件 55/55 通过（Duration 696ms）。
  - `pnpm build`（`vue-tsc --noEmit && vite build`）→ `✓ built in 3.95s`，仅有 >500 kB chunk 体积提示（Element Plus 全量引入所致，非阻断）。
- 尚未完成项与接续点：
  - 无 T0 遗留；`ant-design-vue` / `@ant-design/icons-vue`、`.ant-*` 样式及 `a-config-provider` 留待 `T3.1` 清理。
