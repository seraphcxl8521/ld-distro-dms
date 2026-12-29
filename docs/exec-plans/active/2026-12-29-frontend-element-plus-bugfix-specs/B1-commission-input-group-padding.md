# B1：修复分润覆盖抽屉与试算链路窄组合输入框 padding 压缩

## 任务元数据

- **任务编号**：B1（Wave 1 并行）
- **关联 Issue / PR**：Issue #13 / Draft PR #14
- **预估完成时长**：4 分钟
- **难度评分**：1 / 4
- **委派智能体**：`pi`
- **工作树**：新开独立工作树 `../ld-distro-dms-ep-bug-b1`
- **分支**：`fix/ep-bug-b1-override-input`（基于 `feat/frontend-element-plus` 切出）
- **所属主计划**：[2026-12-29-frontend-element-plus-bugfix.md](../2026-12-29-frontend-element-plus-bugfix.md)

## 问题背景

Element Plus 迁移独立集成验收（A1.4）发现 Low-1 缺陷：
- `frontend-admin/src/views/tenant/commission/components/RuleOverrideSection.vue` 覆盖抽屉在「定制比例（%）」与「按件固定金额」模式下，`.entry-row` 中的层级序号 `el-input`（`style="width: 132px"`，带 `#prepend>第` 与 `#append>级`）与等级序号 `el-input`（`style="width: 132px"`，带 `#prepend>等级 L`）未覆写 Element Plus 默认的 `.el-input-group__prepend` / `.el-input-group__append` padding（默认 `0 20px`），导致内部输入区被压缩至约 `2px`，序号值几乎不可见。
- 主编辑页 `frontend-admin/src/views/tenant/commission/CommissionRuleEditView.vue` 的 `.rate-row` 已有标准覆写：
  ```css
  .rate-row :deep(.el-input-group__prepend),
  .rate-row :deep(.el-input-group__append) {
    padding: 0 10px;
  }
  ```
- 同域的 `frontend-admin/src/views/tenant/commission/components/RuleSimulatePanel.vue` 中 `.chain-row` 也存在宽 `124px` 的 `#prepend>等级 L` 组合输入框，应一并补齐同款紧凑 padding 覆写，保持分润域输入行视觉一致。

## 精准改动清单

1. 修改 `frontend-admin/src/views/tenant/commission/components/RuleOverrideSection.vue`：
   - 在 `<style scoped>` 中紧邻 `.entry-row` 补充：
     ```css
     .entry-row :deep(.el-input-group__prepend),
     .entry-row :deep(.el-input-group__append) {
       padding: 0 10px;
     }
     ```
   - 核对 `.entry-row` 中层级序号与等级序号输入框宽度与对齐，确保输入内容清晰可读（不破坏右侧 `flex: 1` 数值输入框、`.scaled-preview` 与删除按钮布局）。
2. 修改 `frontend-admin/src/views/tenant/commission/components/RuleSimulatePanel.vue`：
   - 在 `<style scoped>` 中紧邻 `.chain-row` 补充同款覆写：
     ```css
     .chain-row :deep(.el-input-group__prepend),
     .chain-row :deep(.el-input-group__append) {
       padding: 0 10px;
     }
     ```
   - 确认不改变试算表单逻辑、事件与文案。

## 禁止改动范围

- 严禁修改任何业务逻辑、API 调用、校验正则或后端代码；
- 严禁触碰 `SettlementAccountDetailDrawer.vue` 或其他业务域文件；
- 严禁引入任何 `ant-design-vue` 依赖或 `.ant-` 类名。

## 基础范围自检与交付标准

在独立工作树中完成修改后，执行以下基础验证（均须退出码 0）：

```bash
cd frontend-admin && pnpm type-check && pnpm test:unit -- --run
```

验证通过后在临时分支 `fix/ep-bug-b1-override-input` 提交改动，并更新本 Spec 下方「已完成记录」节。

## 熔断与交接要求

- 若收到主任务第 25 分钟交接预警或第 30 分钟熔断指令，**立即停止新改动**，将已完成的文件改动、已跑通过的命令及剩余未完成项如实写入下方「已完成记录」节，方便后续跳过已完成部分、避免重复执行。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Completed
- 已完成改动：
  - `frontend-admin/src/views/tenant/commission/components/RuleOverrideSection.vue`：在 `.entry-row` 紧邻补充 `:deep(.el-input-group__prepend), :deep(.el-input-group__append) { padding: 0 10px; }`；
  - `frontend-admin/src/views/tenant/commission/components/RuleSimulatePanel.vue`：在 `.chain-row` 紧邻补充同款 `padding: 0 10px` 覆写。
  - 未修改任何业务逻辑、模板结构、事件、文案或其他文件。
- 验证命令与结果：
  - `cd frontend-admin && pnpm type-check && pnpm test`：退出码 0，`vue-tsc --noEmit` 通过，Vitest 9 个测试文件 55/55 通过（注：`package.json` 无 `test:unit` 脚本，仅有 `test: vitest run`，故使用 `pnpm test` 执行同等单测）；
- 剩余未完成项：无（待主任务 B3 合流与归档）。
