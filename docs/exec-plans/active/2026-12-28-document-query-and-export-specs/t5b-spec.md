你是阶段 2 泳道 B 子任务 T5b 的执行智能体（分润域双端流式 CSV 导出与 Controller 接入）。

## 任务目标
在 T5a（已提交 `04a229f`）基础上，按照 `docs/design-docs/013-document-query-time-fields-and-controlled-export.md` 第 3–4 节与 Issue #9，在 `TenantCommissionController` 与 `DistributorCommissionController` 接入 4 个受控流式 CSV 导出接口，并配齐 Controller 单元测试。

## 允许修改的文件范围（严禁修改 `dms-order`、`dms-settlement`、`dms-integration`、`dms-common`、`dms-app/export` 核心执行器）
- `dms-app/src/main/java/com/ld/dms/app/controller/tenant/TenantCommissionController.java`
- `dms-app/src/main/java/com/ld/dms/app/controller/distributor/DistributorCommissionController.java`
- `dms-app/src/test/java/com/ld/dms/app/controller/tenant/TenantCommissionControllerTest.java`
- `dms-app/src/test/java/com/ld/dms/app/controller/distributor/DistributorCommissionControllerTest.java`

## 可直接复用的基础设施与查询方法
- `com.ld.dms.app.export.CsvExportExecutor.export(ExportRequestContext ctx, LongSupplier countSupplier, BiFunction<Integer,Integer,List<T>> batchFetcher, List<String> headers, Function<T,List<CsvCell>> rowMapper, HttpServletResponse response)`
- `com.ld.dms.app.export.ExportRequestContext(long tenantId, ExportChannel channel, long operatorId, String documentType, String fileNamePrefix, String filterSummary, LocalDateTime from, LocalDateTime to)`
- `com.ld.dms.common.export.ExportFormatters.formatYuan(Long)`、`formatPercent(Integer)`、`formatDateTime(LocalDateTime)`，`CsvCell.text(String)`、`CsvCell.number(String)`
- `CommissionQueryService` 中 T5a 已新增的 `count`/`listBatch` 方法（先读取 `CommissionQueryService.java` 确认准确方法名与签名）

## 具体变更要求
1. **租户端 2 个导出接口**（全部要求 `@SaCheckPermission(value = {"commission:record:read", "export:execute"}, mode = SaMode.AND, type = IamStpKit.TYPE_TENANT)`，筛选/排序参数与对应列表接口完全一致）：
   - `GET /api/tenant/v1/commission/records/export`（`documentType = "COMMISSION_RECORD"`，`fileNamePrefix = "commission-records"`）：
     - 列头：分润明细ID、订单ID、订单行ID、受益分销商ID、分润类型、层级深度、分润基数（元）、分润比例（%）、分润金额（元）、累计冲正金额（元）、状态、结算完成时间、全额冲正时间、生成时间
   - `GET /api/tenant/v1/commission/reversals/export`（`documentType = "COMMISSION_REVERSAL"`，`fileNamePrefix = "commission-reversals"`）：
     - 列头：冲正流水ID、逆向订单ID、订单ID、订单行ID、原分润明细ID、受益分销商ID、冲正金额（元）、冲正来源状态、冲正时间
2. **分销商端 2 个受限导出接口**（严格限定当前登录分销商本人数据，`ExportChannel.DISTRIBUTOR`）：
   - `GET /api/distributor/v1/commission/records/export`（`documentType = "COMMISSION_RECORD"`，`fileNamePrefix = "my-commission-records"`）
   - `GET /api/distributor/v1/commission/reversals/export`（`documentType = "COMMISSION_REVERSAL"`，`fileNamePrefix = "my-commission-reversals"`）
3. **注意事项**：
   - 金额列使用 `CsvCell.number(ExportFormatters.formatYuan(...))`；分润比例列使用 `CsvCell.text(ExportFormatters.formatPercent(...))`；其他文本列使用 `CsvCell.text(...)`。
   - `filterSummary` 仅记录非 PII 的筛选条件摘要。
4. **单元测试**：
   - 补齐 `TenantCommissionControllerTest` 与 `DistributorCommissionControllerTest`：验证 4 个导出端点路由、权限注解（`commission:record:read` + `export:execute` AND 模式）、调用 `CsvExportExecutor.export`、CSV 表头与行映射（金额转元、比例转百分比、时间格式）。
   - 运行 `JAVA_HOME=/opt/homebrew/opt/openjdk@21 PATH="/opt/homebrew/opt/openjdk@21/bin:$PATH" mvn -pl dms-app -am -Dtest=*Commission*Test -Dsurefire.failIfNoSpecifiedTests=false test` 全部通过。
5. 使用中文 commit message 在当前子分支提交全部改动（不 push）。

## 交付与汇报
完成后汇报：改动文件清单、测试命令与通过数、commit hash。
Placement: this machine (local), the user named it.
