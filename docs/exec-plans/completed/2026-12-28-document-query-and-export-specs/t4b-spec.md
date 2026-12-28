你是阶段 2 泳道 A 子任务 T4b 的执行智能体（订单域统一查询增强与订单行独立分页查询）。

## 任务目标
在 T4a 基础上，按照 `docs/design-docs/013-document-query-time-fields-and-controlled-export.md` 第 3 节与 Issue #9，在 `dms-order` 与 `dms-app` 的订单 Controller 中：
1. 将分销订单（租户端与分销商端）与逆向订单（租户端）列表查询统一支持 `timeField`/`from`/`to`/`sortBy`/`sortDir` 服务端白名单。
2. 新增租户端与分销商端的**分销订单行（`ord_order_item`）独立分页查询接口**：`GET /api/tenant/v1/orders/items` 与 `GET /api/distributor/v1/orders/items`。
3. 提供与列表查询复用同一套过滤条件构建逻辑的 `count` / 批次拉取查询方法（`batchSize <= 1000`），供 T4c 直接接入流式 CSV 导出。

## 允许修改的文件范围（严禁修改 `dms-commission`、`dms-settlement`、`dms-integration`、`dms-common`、`dms-app/export` 核心执行器）
- `dms-order/**`
- `dms-app/src/main/java/com/ld/dms/app/controller/tenant/TenantOrderController.java`
- `dms-app/src/main/java/com/ld/dms/app/controller/distributor/DistributorOrderController.java`
- `dms-app/src/test/java/com/ld/dms/app/controller/tenant/TenantOrderControllerTest.java`（若有或新建）
- `dms-app/src/test/java/com/ld/dms/app/controller/distributor/DistributorOrderControllerTest.java`（若有或新建）

## 具体变更要求
1. **统一时间维度与排序白名单**（复用 `dms-common` 的 `TimeRangeValidator.validateOptionalRange(from, to)` 与 `SortDir.parse(sortDir)`；严禁 `${...}` 拼接 SQL，100% 参数化 + 枚举白名单映射，统一追加 `id` 次级稳定排序）：
   - **分销订单（`ord_distribution_order`）与分销订单行（主单时间维度）**：
     - `timeField` 白名单：`createdAt`、`paidAt`、`shippedAt`、`receivedAt`、`expectedSettleAt`、`settledAt`、`closedAt`（缺省 `createdAt`，非法抛 `400`）。
     - `sortBy` 白名单：`createdAt`、`paidAt`、`shippedAt`、`receivedAt`、`expectedSettleAt`、`settledAt`、`closedAt`、`totalPaidAmount`、`commissionableAmount`（订单行支持主单时间 + `paidAmount`/`commissionableAmount`；缺省 `createdAt`，非法抛 `400`）。
   - **逆向订单（`ord_reverse_order`）**：
     - `timeField` 白名单：`createdAt`、`appliedAt`、`refundedAt`、`closedAt`（缺省 `createdAt`，非法抛 `400`）。
     - `sortBy` 白名单：`createdAt`、`appliedAt`、`refundedAt`、`closedAt`、`refundAmount`（缺省 `createdAt`，非法抛 `400`）。
2. **新增分销订单行独立分页查询**（注意：仅允许在 `dms-order` 模块内联查本模块的 `ord_order_item` 与 `ord_distribution_order`，严禁跨模块表 JOIN，严禁使用 `${...}`）：
   - 租户端：`GET /api/tenant/v1/orders/items`（权限 `order:read`），筛选参数：`orderNo`、`externalOrderNo`、`distributorId`、`orderStatus`、`settlementHold`、`externalSkuId`、`externalCategoryId`、`timeField`、`from`、`to`、`sortBy`、`sortDir`、`pageNo`、`pageSize`。
   - 分销商端：`GET /api/distributor/v1/orders/items`（强制限定当前登录分销商 `distributorId`），筛选参数：`orderStatus`、`externalSkuId`、`externalCategoryId`、`timeField`、`from`、`to`、`sortBy`、`sortDir`、`pageNo`、`pageSize`。
   - 返回视图 `OrderItemRowView`（或 `TenantOrderItemView`/`DistributorOrderItemView`）携带行字段（`itemId`、`orderId`、`externalItemId`、`externalSkuId`、`externalCategoryId`、`skuName`、`quantity`、`paidAmount`、`commissionableAmount`、`refundedQuantity`、`refundedAmount`）与主单关键字段（`orderNo`、`externalOrderNo`、`channelCode`、`distributorId`、`orderStatus`、`paidAt`、`shippedAt`、`receivedAt`、`settledAt`、`closedAt`、`orderCreatedAt`）。
   - 排序字段可在 Mapper XML/注解中通过 `<choose><when test="sortBy == '...'">` 静态分支映射物理列（0 处 `${...}`，确保 `SourceArchitectureGuardTest` 通过！）。
3. **导出复用方法**：
   - 在 `TenantOrderQueryService` 提供 `countOrders`/`listOrdersBatch`、`countOrderItems`/`listOrderItemsBatch`、`countReverseOrders`/`listReverseOrdersBatch`。
   - 在 `DistributorOrderQueryService` 提供 `countMyOrders`/`listMyOrdersBatch`、`countMyOrderItems`/`listMyOrderItemsBatch`。
4. **测试验证**：
   - 补充单测验证所有 `timeField`/`sortBy`/`sortDir` 白名单、非法值 `400`、`from >= to` 返回 `400`、租户/分销商订单行分页与过滤、以及运行 `SourceArchitectureGuardTest` 确认 0 `${...}`。
   - 运行 `JAVA_HOME=/opt/homebrew/opt/openjdk@21 PATH="/opt/homebrew/opt/openjdk@21/bin:$PATH" mvn -pl dms-order,dms-app -am -Dtest=*Order*Test,SourceArchitectureGuardTest -Dsurefire.failIfNoSpecifiedTests=false test` 全部通过。
5. 使用中文 commit message 在当前子分支提交全部改动（不 push）。

## 交付与汇报
完成后汇报：改动文件清单、可供 T4c 导出直接调用的 count/batch 查询方法与视图签名、测试命令与通过数、commit hash。
Placement: this machine (local), the user named it.
