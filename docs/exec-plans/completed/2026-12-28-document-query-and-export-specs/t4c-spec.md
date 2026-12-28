你是阶段 2 泳道 A 子任务 T4c 的执行智能体（订单域双端流式 CSV 导出与 Controller 接入）。

## 任务目标
在 T4a + T4b（已提交 `b4e5b47`）基础上，按照 `docs/design-docs/013-document-query-time-fields-and-controlled-export.md` 第 3–4 节与 Issue #9，在 `TenantOrderController` 与 `DistributorOrderController` 接入 5 个受控流式 CSV 导出接口，并配齐 Controller 单元测试。

## 允许修改的文件范围（严禁修改 `dms-commission`、`dms-settlement`、`dms-integration`、`dms-common`、`dms-app/export` 核心执行器）
- `dms-app/src/main/java/com/ld/dms/app/controller/tenant/TenantOrderController.java`
- `dms-app/src/main/java/com/ld/dms/app/controller/distributor/DistributorOrderController.java`
- `dms-app/src/test/java/com/ld/dms/app/controller/tenant/TenantOrderControllerTest.java`
- `dms-app/src/test/java/com/ld/dms/app/controller/distributor/DistributorOrderControllerTest.java`

## 可直接复用的基础设施与查询方法
- `com.ld.dms.app.export.CsvExportExecutor.export(ExportRequestContext ctx, LongSupplier countSupplier, BiFunction<Integer,Integer,List<T>> batchFetcher, List<String> headers, Function<T,List<CsvCell>> rowMapper, HttpServletResponse response)`
- `com.ld.dms.app.export.ExportRequestContext(long tenantId, ExportChannel channel, long operatorId, String documentType, String fileNamePrefix, String filterSummary, LocalDateTime from, LocalDateTime to)`
- `com.ld.dms.common.export.ExportFormatters.formatYuan(Long)`、`formatDateTime(LocalDateTime)`，`CsvCell.text(String)`、`CsvCell.number(String)`
- `TenantOrderQueryService`：`countOrders`/`listOrdersBatch`、`countOrderItems`/`listOrderItemsBatch`、`countReverseOrders`/`listReverseOrdersBatch`
- `DistributorOrderQueryService`：`countMyOrders`/`listMyOrdersBatch`、`countMyOrderItems`/`listMyOrderItemsBatch`
- （请先读取 `TenantOrderController.java`、`DistributorOrderController.java` 与 `TenantOrderQueryService.java` 确认准确视图字段与租户/操作人获取方式）

## 具体变更要求
1. **租户端 3 个导出接口**（全部要求 `@SaCheckPermission(value = {"order:read", "export:execute"}, mode = SaMode.AND, type = IamStpKit.TYPE_TENANT)`，筛选/排序参数与对应列表接口一致）：
   - `GET /api/tenant/v1/orders/export`（`documentType = "ORDER"`，`fileNamePrefix = "distribution-orders"`）：
     - 列头：订单ID、系统订单号、外部订单号、渠道编码、归因分销商ID、是否自购、实付总额（元）、运费（元）、可分润金额（元）、已退金额（元）、订单状态、结算挂起、支付时间、发货时间、确认收货时间、预计结算时间、实际结算时间、关闭时间、创建时间
   - `GET /api/tenant/v1/orders/items/export`（`documentType = "ORDER_ITEM"`，`fileNamePrefix = "order-items"`）：
     - 列头：订单行ID、订单ID、系统订单号、外部订单号、渠道编码、归因分销商ID、订单状态、外部订单行ID、外部SKU ID、外部类目ID、SKU名称、购买数量、行实付金额（元）、行分润基数（元）、已退数量、已退金额（元）、支付时间、发货时间、确认收货时间、实际结算时间、关闭时间、订单创建时间
   - `GET /api/tenant/v1/reverse-orders/export`（`documentType = "REVERSE_ORDER"`，`fileNamePrefix = "reverse-orders"`）：
     - 列头：逆向单ID、系统逆向单号、外部售后单号、关联订单ID、逆向类型、状态、退款金额（元）、是否含行明细、售后申请时间、退款完成时间、关闭时间、创建时间
2. **分销商端 2 个受限导出接口**（严格限定当前登录分销商本人数据，`ExportChannel.DISTRIBUTOR`，不开放逆向订单导出）：
   - `GET /api/distributor/v1/orders/export`（`documentType = "ORDER"`，`fileNamePrefix = "my-orders"`）
   - `GET /api/distributor/v1/orders/items/export`（`documentType = "ORDER_ITEM"`，`fileNamePrefix = "my-order-items"`）
3. **注意事项**：
   - 金额列使用 `CsvCell.number(ExportFormatters.formatYuan(...))`；数量列使用 `CsvCell.number(...)`；其他文本列使用 `CsvCell.text(...)`。
   - `filterSummary` 仅记录非 PII 的筛选条件摘要（不要包含外部买家标识等敏感内容）。
4. **单元测试**：
   - 补齐 `TenantOrderControllerTest` 与 `DistributorOrderControllerTest`：验证 5 个导出端点路由、租户端 `order:read` + `export:execute` AND 权限注解、调用 `CsvExportExecutor.export`、CSV 表头与行映射（金额转元、时间格式、无 PII 泄露）。
   - 运行 `JAVA_HOME=/opt/homebrew/opt/openjdk@21 PATH="/opt/homebrew/opt/openjdk@21/bin:$PATH" mvn -pl dms-app -am -Dtest=*Order*Test -Dsurefire.failIfNoSpecifiedTests=false test` 全部通过。
5. 使用中文 commit message 在当前子分支提交全部改动（不 push）。

## 交付与汇报
完成后汇报：改动文件清单、测试命令与通过数、commit hash。
Placement: this machine (local), the user named it.
