你是阶段 2 泳道 C 子任务 T6b 的执行智能体（结算域统一查询增强与打款执行单独立分页查询）。

## 任务目标
在 T6a（已提交 `a4d87ae`）基础上，按照 `docs/design-docs/013-document-query-time-fields-and-controlled-export.md` 第 3 节与 Issue #9，在 `dms-settlement` 与 `dms-app` 的结算 Controller 中：
1. 将资金流水账本、提现申请单的租户端与分销商端查询统一支持 `timeField`/`from`/`to`/`sortBy`/`sortDir` 服务端白名单。
2. 新增租户端**打款执行单（`stl_payout_order`）独立分页查询接口** `GET /api/tenant/v1/settlement/payouts`。
3. 预留或提供与分页查询复用同一套过滤条件构建逻辑的 `count` / 批次拉取查询方法，方便 T6c 直接接入流式 CSV 导出。

## 允许修改的文件范围（严禁修改 `dms-order`、`dms-commission`、`dms-integration`、`dms-common`）
- `dms-settlement/**`
- `dms-app/src/main/java/com/ld/dms/app/controller/tenant/TenantSettlementController.java`
- `dms-app/src/main/java/com/ld/dms/app/controller/distributor/DistributorSettlementController.java`
- `dms-app/src/test/java/com/ld/dms/app/**Settlement*Test.java`（若有）

## 具体变更要求
1. **统一时间维度与排序白名单**（复用 `dms-common` 的 `TimeRangeValidator.validateOptionalRange(from, to)` 与 `SortDir.parse(sortDir)`；严禁 `${...}` 拼接 SQL，100% 参数化 + 枚举白名单映射，统一追加 `id` 次级稳定排序）：
   - **资金流水账本（`stl_ledger_entry`）**：
     - `timeField` 白名单：`createdAt`（缺省 `createdAt`，非法抛 `400`）。
     - `sortBy` 白名单：`createdAt`、`deltaAmount`（缺省 `createdAt`，非法抛 `400`）。
   - **提现申请单（`stl_withdrawal_request`）**：
     - `timeField` 白名单：`createdAt`、`reviewedAt`、`paidAt`、`terminatedAt`（缺省 `createdAt`，非法抛 `400`）。
     - `sortBy` 白名单：`createdAt`、`reviewedAt`、`paidAt`、`terminatedAt`、`applyAmount`、`actualAmount`（缺省 `createdAt`，非法抛 `400`）。
   - **打款执行单（`stl_payout_order`）**：
     - `timeField` 白名单：`createdAt`、`paidAt`、`failedAt`（缺省 `createdAt`，非法抛 `400`）。
     - `sortBy` 白名单：`createdAt`、`paidAt`、`failedAt`、`amount`（缺省 `createdAt`，非法抛 `400`）。
2. **新增租户端打款执行单分页查询**：
   - Controller：`GET /api/tenant/v1/settlement/payouts`，权限 `@SaCheckPermission(value = "settlement:read", type = IamStpKit.TYPE_TENANT)`。
   - 查询参数：`payoutNo`、`withdrawalId`、`payoutChannel`、`status`、`channelTradeNo`、`timeField`、`from`、`to`、`sortBy`、`sortDir`、`pageNo`、`pageSize`。
   - 返回 `PageResult<PayoutOrderView>`（含 `paidAt`、`failedAt`、`createdAt` 等完整字段）。
3. **租户端与分销商端既有查询接口升级**：
   - `GET /api/tenant/v1/settlement/ledger`、`GET /api/tenant/v1/settlement/withdrawals`、`GET /api/distributor/v1/settlement/ledger`、`GET /api/distributor/v1/settlement/withdrawals` 均补齐 `timeField`、`sortBy`、`sortDir` 参数（保持可选向后兼容）。
   - 在 `TenantSettlementQueryService` / `DistributorSettlementQueryService` 提供对应的 `count...` 与 `list...Batch`（或直接复用 `list...(pageNo, pageSize)` 支持到 1000 批大小，注意分页 API 的 `PageQuery` 仍强制 `<= 100`，导出专用批次方法单独允许 `batchSize <= 1000`）。
4. **测试验证**：
   - 补充单测覆盖：各单据 `timeField`/`sortBy`/`sortDir` 白名单与非法值 `400`、`from >= to` 返回 `400`、打款执行单多条件分页查询。
   - 运行 `JAVA_HOME=/opt/homebrew/opt/openjdk@21 PATH="/opt/homebrew/opt/openjdk@21/bin:$PATH" mvn -pl dms-settlement,dms-app -am -Dtest=*Settlement*Test -Dsurefire.failIfNoSpecifiedTests=false test` 全部通过。
5. 使用中文 commit message 在当前子分支提交全部改动（不 push）。

## 交付与汇报
完成后汇报：改动文件清单、可供 T6c 导出直接调用的 count/batch 查询方法签名、测试命令与通过数、commit hash。
Placement: this machine (local), the user named it.
