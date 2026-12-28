你是阶段 2 泳道 A 子任务 T4a 的执行智能体（订单与开放回调业务时间落库）。

## 任务目标
按照 `docs/design-docs/013-document-query-time-fields-and-controlled-export.md` 第 2 节与 Issue #9，在 `dms-order`、`dms-integration`（及 `dms-app` 中对应的 `OpenOrderCallbackController`）补齐分销订单与逆向订单的业务时间字段落库及开放回调可选时间参数扩展。

## 允许修改的文件范围（严禁修改 `dms-commission`、`dms-settlement`、`dms-common` 及非开放回调的 `dms-app` 导出类）
- `dms-order/**`
- `dms-integration/**`
- `dms-app/src/main/java/com/ld/dms/app/controller/open/**`
- `dms-app/src/test/java/com/ld/dms/app/controller/open/**`（若有）

## 具体变更要求
1. **实体与查询视图字段补齐（`dms-order`）**：
   - `DistributionOrderEntity` 补齐 `paidAt`、`shippedAt`、`closedAt`（对应 `V1__init_schema.sql` 中已新增的 `paid_at`、`shipped_at`、`closed_at`）。
   - `ReverseOrderEntity` 补齐 `appliedAt`、`closedAt`（对应 `V1__init_schema.sql` 中已新增的 `applied_at`、`closed_at`）。
   - 同步在 `OrderSummaryView`、`OrderDetailView`、`DistributorOrderSummaryView`、`DistributorOrderDetailView`、`ReverseOrderSummaryView` 等视图中暴露新增的业务时间字段（注意不要破坏跨模块对外 Facade 兼容性，如有引用请同步调整）。
2. **开放回调可选时间扩展与落库规则**：
   - 在 `OpenOrderCallbackController`、`dms-integration` 回调 DTO/分发器与 `dms-order` 命令（`OrderPaidCommand`、`OrderShippedCommand`、`OrderReceivedCommand`、`OrderClosedCommand`、`ReverseCreatedCommand`/`ReverseRefundedCommand`/`ReverseClosedCommand` 等，以仓库实际类名为准）中新增**可选** ISO-8601 `LocalDateTime` 时间入参：`paidAt`、`shippedAt`、`receivedAt`、`closedAt`、`appliedAt`、`refundedAt`。
   - **缺省回退**：上游未传时回退为服务端当前时间（完全向后兼容既有调用方）。
   - **结算时间计算**：确认收货时，`expected_settle_at` 必须基于**最终落库的 `received_at + settlement_window_days`** 计算。
   - 订单关闭时写入 `closed_at`；逆向单创建时写入 `applied_at`（默认当前时间）、关闭时写入 `closed_at`、退款完成时写入 `refunded_at`（优先回调入参）。
3. **测试验证**：
   - 补充/更新单元测试验证：开放回调传入自定义时间时按传入时间落库；未传时回退当前时间；`expected_settle_at` 基于传入 `received_at` 准确偏移 `settlement_window_days`；`closed_at`/`applied_at` 正确落库。
   - 运行 `mvn -pl dms-order,dms-integration -am test`（以及 `dms-app` 中 open callback 相关测试）全部通过。
4. 使用中文 commit message 在当前子分支提交全部改动（不 push）。

## 交付与汇报
完成后汇报：改动文件清单、执行的测试命令与通过数、commit hash、以及留给 T4b 的注意事项。
Placement: this machine (local), the user named it.
