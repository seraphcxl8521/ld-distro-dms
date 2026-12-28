你是阶段 2 泳道 C 子任务 T6a 的执行智能体（结算域业务时间字段落库）。

## 任务目标
按照 `docs/design-docs/013-document-query-time-fields-and-controlled-export.md` 第 2 节与 Issue #9，在 `dms-settlement` 补齐提现申请单的 `paid_at`/`terminated_at` 与打款执行单的 `failed_at` 字段映射、状态流转回写逻辑与视图展示。

## 允许修改的文件范围（严禁修改 `dms-order`、`dms-commission`、`dms-integration`、`dms-common`、`dms-app`）
- `dms-settlement/**`

## 具体变更要求
1. **实体与视图字段补齐**：
   - `WithdrawalRequestEntity` 补齐 `paidAt`、`terminatedAt`（对应 `stl_withdrawal_request.paid_at`、`terminated_at`）。
   - `PayoutOrderEntity` 补齐 `failedAt`（对应 `stl_payout_order.failed_at`）。
   - 在 `WithdrawalSummaryView`、`WithdrawalDetailView` 及打款单视图 DTO 中暴露 `paidAt`、`terminatedAt`、`failedAt`。
2. **状态流转回写时间**：
   - 当打款执行单确认成功（`PAID`）并同步推进提现申请单至 `PAID` 时，将打款成功时间回写到 `stl_withdrawal_request.paid_at`（与 `stl_payout_order.paid_at` 保持一致）。
   - 当租户财务对 `PAY_FAILED` 提现单执行人工终止（`TERMINATED`）时，写入 `stl_withdrawal_request.terminated_at`。
   - 当打款执行单确认失败（`PAY_FAILED`）时，写入 `stl_payout_order.failed_at`。
3. **测试验证**：
   - 补充/更新单元测试验证打款成功回写提现 `paid_at`、人工终止写入 `terminated_at`、打款失败写入 `failed_at`。
   - 运行 `mvn -pl dms-settlement -am test` 全部通过。
4. 使用中文 commit message 在当前子分支提交全部改动（不 push）。

## 交付与汇报
完成后汇报：改动文件清单、测试命令与通过数、commit hash。
Placement: this machine (local), the user named it.
