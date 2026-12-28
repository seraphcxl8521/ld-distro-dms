你是阶段 2 泳道 C 子任务 T6c 的执行智能体（结算域流式 CSV 导出与 Controller 接入）。

## 任务目标
在 T6a + T6b（已提交 `bde7205`）基础上，按照 `docs/design-docs/013-document-query-time-fields-and-controlled-export.md` 第 3–4 节与 Issue #9，在 `TenantSettlementController` 与 `DistributorSettlementController` 接入 5 个受控流式 CSV 导出接口，并配齐 Controller 单元测试。

## 允许修改的文件范围（严禁修改 `dms-order`、`dms-commission`、`dms-integration`、`dms-common`、`dms-app/export` 核心执行器）
- `dms-app/src/main/java/com/ld/dms/app/controller/tenant/TenantSettlementController.java`
- `dms-app/src/main/java/com/ld/dms/app/controller/distributor/DistributorSettlementController.java`
- `dms-app/src/test/java/com/ld/dms/app/controller/tenant/TenantSettlementControllerTest.java`
- `dms-app/src/test/java/com/ld/dms/app/controller/distributor/DistributorSettlementControllerTest.java`

## 可直接复用的基础设施与查询方法
- `com.ld.dms.app.export.CsvExportExecutor.export(ExportRequestContext ctx, LongSupplier countSupplier, BiFunction<Integer,Integer,List<T>> batchFetcher, List<String> headers, Function<T,List<CsvCell>> rowMapper, HttpServletResponse response)`
- `com.ld.dms.app.export.ExportRequestContext(long tenantId, ExportChannel channel, long operatorId, String documentType, String fileNamePrefix, String filterSummary, LocalDateTime from, LocalDateTime to)`
- `com.ld.dms.common.export.ExportFormatters.formatYuan(Long)`、`formatDateTime(LocalDateTime)`，`CsvCell.text(String)`、`CsvCell.number(String)`
- `TenantSettlementQueryService`：`countLedger`/`listLedgerBatch`、`countWithdrawals`/`listWithdrawalsBatch`、`countPayouts`/`listPayoutsBatch`
- `DistributorSettlementQueryService`：`countMyLedger`/`listMyLedgerBatch`、`countMyWithdrawals`/`listMyWithdrawalsBatch`

## 具体变更要求
1. **租户端 3 个导出接口**（全部要求 `@SaCheckPermission(value = {"settlement:read", "export:execute"}, mode = SaMode.AND, type = IamStpKit.TYPE_TENANT)`，参数与对应列表接口一致）：
   - `GET /api/tenant/v1/settlement/ledger/export`（`documentType = "LEDGER"`，`fileNamePrefix = "settlement-ledger"`）：
     - 列头：流水ID、账户ID、分销商ID、业务类型、业务单号、资金桶、变动金额（元）、变动前余额（元）、变动后余额（元）、记账时间
   - `GET /api/tenant/v1/settlement/withdrawals/export`（`documentType = "WITHDRAWAL"`，`fileNamePrefix = "withdrawal-requests"`）：
     - 列头：提现单ID、提现单号、分销商ID、申请金额（元）、手续费（元）、实到金额（元）、打款渠道、收款信息（脱敏）、状态、审核人ID、审核时间、打款时间、终止时间、驳回/终止原因、申请时间
     - **严禁输出明文收款信息**，仅输出 `payeeInfoMasked`。
   - `GET /api/tenant/v1/settlement/payouts/export`（`documentType = "PAYOUT"`，`fileNamePrefix = "payout-orders"`）：
     - 列头：打款单ID、打款单号、提现单ID、尝试次数、打款渠道、打款金额（元）、通道流水号、状态、失败错误码、失败原因、打款成功时间、打款失败时间、发起时间
2. **分销商端 2 个受限导出接口**（仅当前登录且状态正常的分销商本人数据，`ExportChannel.DISTRIBUTOR`，不开放打款执行单导出）：
   - `GET /api/distributor/v1/settlement/ledger/export`（`documentType = "LEDGER"`，`fileNamePrefix = "my-ledger"`）
   - `GET /api/distributor/v1/settlement/withdrawals/export`（`documentType = "WITHDRAWAL"`，`fileNamePrefix = "my-withdrawals"`，仅脱敏收款信息）
3. **注意事项**：
   - `filterSummary` 仅记录非 PII 的筛选条件摘要（如 `status=PAID,timeField=createdAt`）。
   - 金额列使用 `CsvCell.number(ExportFormatters.formatYuan(...))`（保留负数不被误加单引号）；其他文本列使用 `CsvCell.text(...)`。
4. **单元测试**：
   - 补齐 `TenantSettlementControllerTest` 与 `DistributorSettlementControllerTest`：验证 5 个导出端点的路由映射、权限注解（`settlement:read` + `export:execute` AND 模式）、调用 `CsvExportExecutor.export`、CSV 表头与行映射（金额转元、时间格式、脱敏收款信息、无明文 PII）。
   - 运行 `JAVA_HOME=/opt/homebrew/opt/openjdk@21 PATH="/opt/homebrew/opt/openjdk@21/bin:$PATH" mvn -pl dms-app -am -Dtest=*Settlement*Test -Dsurefire.failIfNoSpecifiedTests=false test` 全部通过。
5. 使用中文 commit message 在当前子分支提交全部改动（不 push）。

## 交付与汇报
完成后汇报：改动文件清单、测试命令与通过数、commit hash。
Placement: this machine (local), the user named it.
