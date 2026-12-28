你是阶段 2 泳道 B 子任务 T5a 的执行智能体（分润域 `reversed_at` 落库与查询参数全仓统一）。

## 任务目标
按照 `docs/design-docs/013-document-query-time-fields-and-controlled-export.md` 第 2–3 节与 Issue #9，在 `dms-commission`（及 `dms-app` 的分润查询 Controller）落库 `cms_commission_record.reversed_at`，并将分润明细与冲正流水查询接口参数全仓统一为 `timeField`/`from`/`to`/`sortBy`/`sortDir`。

## 允许修改的文件范围（严禁修改 `dms-order`、`dms-settlement`、`dms-integration`、`dms-common`）
- `dms-commission/**`
- `dms-app/src/main/java/com/ld/dms/app/controller/tenant/TenantCommissionController.java`
- `dms-app/src/main/java/com/ld/dms/app/controller/distributor/DistributorCommissionController.java`
- `dms-app/src/test/java/com/ld/dms/app/**Commission*Test.java`（含既有分润 Controller/集成测试的参数适配）

## 具体变更要求
1. **`reversed_at` 实体映射与写入**：
   - 在 `CommissionRecordEntity` 补齐 `reversedAt` 字段映射（对应 `cms_commission_record.reversed_at`），修复因 T1 新增列导致的 `CommissionEntitiesMappingTest` 失败。
   - 在逆向冲正逻辑中，当分润明细状态转为 `FULLY_REVERSED` 时写入 `reversedAt`（使用 `LocalDateTime.now()` 或事件时间，保持一致）。
   - 在 `CommissionRecordView` / `CommissionRecordDetailView` 中暴露 `reversedAt`。
2. **查询参数全仓统一**：
   - 将 `CommissionRecordQuery`、`CommissionReversalQuery` 及 `TenantCommissionController`、`DistributorCommissionController` 的查询参数从旧的 `createdFrom`/`createdTo`/`sortOrder` 统一收敛为：
     - `timeField`（服务端枚举白名单，缺省 `createdAt`；分润明细允许 `createdAt`/`settledAt`/`reversedAt`，冲正流水允许 `createdAt`；非法值抛 `400`）
     - `from`、`to`（左闭右开 `[from, to)`，复用 `dms-common` 的 `TimeRangeValidator.validateOptionalRange(from, to)`）
     - `sortBy`（服务端枚举白名单，缺省 `createdAt`；分润明细允许 `createdAt`/`settledAt`/`reversedAt`/`commissionAmount` 等安全列，冲正流水允许 `createdAt`/`reversalAmount`；非法值抛 `400`）
     - `sortDir`（复用 `dms-common` 的 `SortDir.parse(sortDir)`，默认 `DESC`，非法值抛 `400`，并追加 `id` 作为次级稳定排序键）
   - 严禁使用 `${...}` 或字符串拼接 SQL，100% 参数化 + 枚举白名单映射。
3. **测试验证**：
   - 补充单测覆盖 `reversed_at` 落库、`timeField` 切换（`settledAt`/`reversedAt`）、非法 `timeField`/`sortBy`/`sortDir` 返回 `400`、`from >= to` 返回 `400`。
   - 同步更新既有分润 Controller / 查询单测中的旧参数名。
   - 运行 `mvn -pl dms-commission -am test` 与 `dms-app` 中分润相关测试全部通过。
4. 使用中文 commit message 在当前子分支提交全部改动（不 push）。

## 交付与汇报
完成后汇报：改动文件清单、`CommissionQueryService` 暴露的查询/计数方法签名（供 T5b 导出直接复用）、测试命令与通过数、commit hash。
Placement: this machine (local), the user named it.
