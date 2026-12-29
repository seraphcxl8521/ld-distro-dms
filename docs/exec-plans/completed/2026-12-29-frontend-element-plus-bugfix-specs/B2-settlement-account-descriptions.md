# B2：结算账户详情抽屉元数据区统一改为 `el-descriptions`

## 任务元数据

- **任务编号**：B2（Wave 1 并行）
- **关联 Issue / PR**：Issue #13 / Draft PR #14
- **预估完成时长**：4 分钟
- **难度评分**：1 / 4
- **委派智能体**：`pi`
- **工作树**：新开独立工作树 `../ld-distro-dms-ep-bug-b2`
- **分支**：`fix/ep-bug-b2-account-desc`（基于 `feat/frontend-element-plus` 切出）
- **所属主计划**：[2026-12-29-frontend-element-plus-bugfix.md](../2026-12-29-frontend-element-plus-bugfix.md)

## 问题背景

Element Plus 迁移独立集成验收（A1.5）记录了 1 项 Low FAIL（Low-2，基线既有）：
- `frontend-admin/src/views/tenant/settlement/components/SettlementAccountDetailDrawer.vue` 的账户基础信息区目前采用自定义 `<section class="detail-meta apple-card">` 网格渲染，而结算域/订单域其他详情抽屉统一使用 `<el-descriptions>`，导致组件风格不统一并触发 A1.5 断言失败。

## 精准改动清单

1. 修改 `frontend-admin/src/views/tenant/settlement/components/SettlementAccountDetailDrawer.vue`：
   - 将模板中 `<section class="detail-meta apple-card">...</section>` 替换为 `<el-descriptions :column="2" border size="small">`，保留全部 4 个字段与原有展示语义：
     - `分销商 ID`：`<span class="tabular-nums">{{ account.distributorId }}</span>`
     - `账户 ID`：`<span class="tabular-nums">{{ account.accountId }}</span>`
     - `账户状态`：`<StatusBadge :tone="account.status === 'FROZEN' ? 'warning' : 'success'" :label="account.status === 'FROZEN' ? '已止付' : '正常'" />`
     - `更新时间`：`<span class="tabular-nums">{{ formatDateTime(account.updatedAt) }}</span>`
   - 保持下方 4 余额卡片 `<section class="bucket-grid">`（冻结余额、可提现余额、提现中金额、待抵扣欠款，均使用 `MoneyText`）与底部提示 `<p class="detail-hint">` 完全不变；
   - 清理因移除 `.detail-meta` 产生的无用 scoped CSS（`.detail-meta`、`.meta-item`、`.meta-label`、`.meta-value`），避免留下死样式；
   - 确认 Apple HIG 浅色风格与等宽数字（`tabular-nums`）样式完整保留。

## 禁止改动范围

- 严禁修改 `getSettlementAccount` 接口调用、Props/Emits 定义、`watch` 刷新逻辑或 `MoneyText`/`StatusBadge` 组件；
- 严禁触碰分润域或其他业务域文件；
- 严禁引入任何 `ant-design-vue` 依赖或 `.ant-` 类名。

## 基础范围自检与交付标准

在独立工作树中完成修改后，执行以下基础验证（均须退出码 0）：

```bash
cd frontend-admin && pnpm type-check && pnpm test:unit -- --run
```

验证通过后在临时分支 `fix/ep-bug-b2-account-desc` 提交改动，并更新本 Spec 下方「已完成记录」节。

## 熔断与交接要求

- 若收到主任务第 25 分钟交接预警或第 30 分钟熔断指令，**立即停止新改动**，将已完成的文件改动、已跑通过的命令及剩余未完成项如实写入下方「已完成记录」节，方便后续跳过已完成部分、避免重复执行。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Completed
- 已完成改动：`frontend-admin/src/views/tenant/settlement/components/SettlementAccountDetailDrawer.vue` 将 `.detail-meta apple-card` 自定义网格替换为 `<el-descriptions :column="2" border size="small">`，保留分销商 ID、账户 ID、账户状态 `StatusBadge`、更新时间 `tabular-nums` 4 个字段；`.bucket-grid` 与 `.detail-hint` 未改；删除 `.detail-meta`、`.meta-item`、`.meta-label`、`.meta-value` 死样式；接口调用、Props/Emits、watch、`MoneyText`/`StatusBadge` 未改。
- 验证命令与结果：`cd frontend-admin && pnpm type-check` 通过（exit 0）；`package.json` 无 `test:unit` 脚本，改跑 `pnpm test -- --run`（等价 `vitest run`）通过，9 个测试文件 55/55（exit 0）。
- 剩余未完成项：无。
