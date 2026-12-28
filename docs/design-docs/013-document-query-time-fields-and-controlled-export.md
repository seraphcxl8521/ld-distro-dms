# 013 业务单据时间补齐、统一查询与受控导出设计

- **状态**：Accepted
- **最近更新**：2026-12-28
- **关联需求**：[GitHub Issue #9](https://github.com/seraphcxl8521/ld-distro-dms/issues/9)
- **关联文档**：[GLOSSARY.md](../../GLOSSARY.md)、[ARCHITECTURE.md](../../ARCHITECTURE.md)、[SECURITY.md](../SECURITY.md)、[005-database-schema-design.md](005-database-schema-design.md)、[006-api-contract-and-auth.md](006-api-contract-and-auth.md)、[010-order-lifecycle-snapshot-and-reverse-flow.md](010-order-lifecycle-snapshot-and-reverse-flow.md)、[011-settlement-ledger-withdrawal-and-payout-flow.md](011-settlement-ledger-withdrawal-and-payout-flow.md)、[012-commission-rule-application-and-outbox-pipeline.md](012-commission-rule-application-and-outbox-pipeline.md)

## 背景与问题

系统核心交易、分润与结算链路已全部落地，但面向租户财务对账与分销商自助对账时，存在三类缺口：
1. **单据关键业务时间缺失**：多张单据状态机具备明确的业务节点（如订单支付/发货/关闭、逆向申请/关闭、分润全额冲正、提现打款完成/终止、打款失败），但仅依赖 `created_at`/`updated_at`，无法支撑精确对账，也无法区分外部商城真实发生时间与回调入库时间。
2. **查询契约不统一且缺口明显**：各模块的时间与排序参数命名分歧（`createdFrom`/`createdTo` + `sortOrder` vs `from`/`to` 无排序），均未支持按 `timeField` 切换多时间维度；订单行（`ord_order_item`）与打款执行单（`stl_payout_order`）尚无独立分页查询接口。
3. **受控导出能力空白**：`TenantPermission` 已预置 `export:execute`，[SECURITY.md](../SECURITY.md) 已明确防公式注入、限流与审计基线，但各单据尚未落地导出接口与分销商端受限导出机制。

## 约束

- 当前处于未上线阶段，表结构变更直接合入 `V1__init_schema.sql` 并通过 `make generate-db-schema` 重生成 `docs/generated/db-schema.md`，保持门禁无漂移。
- 严格遵守模块边界（零跨模块直查表、零 `${...}` SQL 拼接）与 [SECURITY.md](../SECURITY.md) 第 5 节的查询/导出安全红线。
- 开放回调 `/api/open/v1/**` 扩展必须保持向后兼容，不得破坏既有未传时间字段的外部调用方。
- 批量导出严禁输出任何明文 PII，即使操作人持有 `pii:decrypt` 权限。

## 决策

### 1. 业务单据范围与通道边界

本次覆盖 **8 类核心业务单据/流水**（7 张主单/流水表 + 订单行子表），不包含运维回调日志（`int_callback_log`）、移线/调级日志与分销商主数据：

| 序号 | 业务单据 | 数据表 | 租户端（查询 + 导出） | 分销商端（查询 + 受限导出） |
| --- | --- | --- | --- | --- |
| 1 | 分销订单（主单） | `ord_distribution_order` | 是（`order:read` + `export:execute`） | 是（仅本人归因订单） |
| 2 | 分销订单行（SKU 拆行） | `ord_order_item`（联主单） | 是（新增独立分页查询 + 导出） | 是（新增独立分页查询 + 导出） |
| 3 | 逆向订单 | `ord_reverse_order` | 是（`order:read` + `export:execute`） | 否（仅在订单详情查看） |
| 4 | 正向分润明细 | `cms_commission_record` | 是（`commission:record:read` + `export:execute`） | 是（仅本人受益分润） |
| 5 | 分润冲正流水 | `cms_commission_reversal` | 是（`commission:record:read` + `export:execute`） | 是（仅本人受益冲正） |
| 6 | 资金流水账本 | `stl_ledger_entry` | 是（`settlement:read` + `export:execute`） | 是（仅本人账户流水） |
| 7 | 提现申请单 | `stl_withdrawal_request` | 是（`settlement:read` + `export:execute`） | 是（仅本人提现单） |
| 8 | 打款执行单 | `stl_payout_order` | 是（新增独立分页查询 + 导出，`settlement:read` + `export:execute`） | 否（财务内部执行记录） |

- **平台端（`/api/platform/**`）**：不开放跨租户业务单据导出。
- **租户端权限**：导出接口强制要求 **对应域读权限 AND `export:execute`** 双重校验。
- **分销商端准入**：仅状态为 `ACTIVE` 的分销商可执行查询与受限导出，且强制锁定 `distributor_id = 当前登录分销商`。

### 2. 单据业务时间字段补齐与开放回调口径

各表在既有 `created_at`/`updated_at` 基础上补齐如下业务时间字段（均为 `DATETIME(3)`），并按需补充租户维度复合索引以支撑按业务时间范围查询/导出：

| 数据表 | 既有业务时间 | 新增业务时间 | 写入时机与说明 |
| --- | --- | --- | --- |
| `ord_distribution_order` | `received_at`、`expected_settle_at`、`settled_at` | `paid_at`（NOT NULL）、`shipped_at`、`closed_at` | `paid_at`/`shipped_at`/`received_at`/`closed_at` 优先取开放回调可选入参，缺省回退服务端当前时间；`expected_settle_at` 基于最终落库的 `received_at + settlement_window_days` 计算 |
| `ord_reverse_order` | `refunded_at` | `applied_at`（NOT NULL）、`closed_at` | `applied_at`/`refunded_at`/`closed_at` 优先取开放回调可选入参，缺省回退服务端当前时间 |
| `cms_commission_record` | `settled_at` | `reversed_at` | 分润明细全额冲正（`FULLY_REVERSED`）时写入；**不跨模块冗余订单支付时间**，保持模块解耦 |
| `cms_commission_reversal` | —（`created_at` 即冲正时间） | 无 | Append-Only 流水 |
| `stl_ledger_entry` | —（`created_at` 即记账时间） | 无 | Append-Only 流水 |
| `stl_withdrawal_request` | `reviewed_at` | `paid_at`、`terminated_at` | 打款成功确认时同步回写 `paid_at`；`PAY_FAILED` 人工终止时写入 `terminated_at` |
| `stl_payout_order` | `next_query_at`、`paid_at` | `failed_at` | 打款确认失败（`PAY_FAILED`）时写入 `failed_at` |

- **开放回调时间格式**：`/api/open/v1/**` 新增的可选业务时间字段统一使用 ISO-8601 本地时间（`LocalDateTime`，如 `2026-12-28T12:00:00`），与系统既有时间契约保持一致。

### 3. 全仓统一的查询与排序契约

趁未上线阶段，将全部单据列表与导出接口的时间与排序参数全仓统一（不再保留分润接口旧的 `createdFrom`/`createdTo`/`sortOrder` 命名）：
- **时间筛选**：`timeField`（服务端枚举白名单，缺省 `createdAt`）+ `from` + `to`（左闭右开 `[from, to)`）。非法 `timeField` 或 `from >= to` 返回 `400`。
  - 分销订单 / 订单行：`createdAt`、`paidAt`、`shippedAt`、`receivedAt`、`expectedSettleAt`、`settledAt`、`closedAt`
  - 逆向订单：`createdAt`、`appliedAt`、`refundedAt`、`closedAt`
  - 正向分润明细：`createdAt`、`settledAt`、`reversedAt`
  - 提现申请单：`createdAt`、`reviewedAt`、`paidAt`、`terminatedAt`
  - 打款执行单：`createdAt`、`paidAt`、`failedAt`
  - 分润冲正流水 / 资金流水账本：`createdAt`
- **排序**：`sortBy`（服务端枚举白名单，缺省 `createdAt`）+ `sortDir`（`ASC` / `DESC`，缺省 `DESC`）；服务端追加 `id` 作为次级稳定排序键，避免分页与分批导出漂移。非法 `sortBy` 或 `sortDir` 返回 `400`。
- **分页与时间窗差异**：
  - 分页列表：`pageNo >= 1`、`1 <= pageSize <= 100`，`from`/`to` 可选。
  - 导出接口：**强制要求同时传入 `from` 与 `to`**，且时间跨度 **不超过 93 天**（超出返回 `400`）。
- **新增独立列表与导出路径**：
  - 租户端订单行：`GET /api/tenant/v1/orders/items`、`GET /api/tenant/v1/orders/items/export`（复用主单筛选条件 + 可选 `externalSkuId`/`externalCategoryId`，结果携带主单号、外部订单号、订单状态与主单关键时间）
  - 分销商端订单行：`GET /api/distributor/v1/orders/items`、`GET /api/distributor/v1/orders/items/export`
  - 租户端打款执行单：`GET /api/tenant/v1/settlement/payouts`、`GET /api/tenant/v1/settlement/payouts/export`（支持 `payoutNo`、`withdrawalId`、`payoutChannel`、`status`、`channelTradeNo` 及时间维度筛选）
  - 其余既有单据统一在各自列表路径后追加 `/export`（如 `/api/tenant/v1/orders/export`、`/api/tenant/v1/reverse-orders/export`、`/api/tenant/v1/commission/records/export`、`/api/tenant/v1/commission/reversals/export`、`/api/tenant/v1/settlement/ledger/export`、`/api/tenant/v1/settlement/withdrawals/export` 及分销商端对应 6 个导出路径）。

### 4. 同步流式 CSV 导出、限流与审计机制

1. **执行形态与超限预检**：
   - 采用**同步流式输出 UTF-8（带 BOM `0xEF 0xBB 0xBF`）CSV**，响应头 `Content-Type: text/csv; charset=UTF-8` 与 `Content-Disposition: attachment; filename="..."`。
   - 写出响应流之前，先执行同条件 `COUNT(*)` 预检：若超过单次行数上限，直接返回语义化 JSON 错误 **`422 Unprocessable Entity`**（提示缩小时间范围或增加筛选条件），杜绝“写到一半报错导致残缺文件”。
   - 校验通过后按批次（如每批 1,000 行）流式分页查询并逐行刷新到输出流，控制堆内存占用。
2. **双通道行数上限与限流**：
   - **租户后台**：单次上限 **`10,000` 行**；单租户操作员限流 **每 10 秒 1 次**（基于 Redis 计数/冷却键）。
   - **分销商端**：单次上限 **`2,000` 行**；单分销商限流 **每 60 秒 1 次**。
   - 触发限流统一返回 **`429 Too Many Requests`** + `Retry-After` 秒级响应头。
3. **CSV 格式化、脱敏与安全转义**：
   - **金额列**：换算为**元（保留 2 位小数，如 `123.45`）**，列头显式注明`（元）`（JSON API 仍严格保持整型分）。
   - **比例列**：换算为**百分比（保留 2 位小数，如 `12.50%`）**，列头显式注明`（%）`。
   - **时间列**：统一格式化为 `yyyy-MM-dd HH:mm:ss`（`Asia/Shanghai`），空值留空。
   - **PII 脱敏**：仅输出脱敏列（如 `payee_info_masked`），绝不导出任何解密明文。
   - **RFC-4180 & 公式注入防护**：所有以 `=`、`+`、`-`、`@`、`\t`、`\r` 开头的文本单元格自动加前置单引号 `'`（纯数字负数金额列不误判为公式，仅对文本字段或按明确类型规则处理）；包含逗号、双引号或换行的单元格用双引号包裹并将内部 `"` 转义为 `""`；纯数字长雪花 ID/单号保持原始值不做破坏性改写。
4. **导出审计日志**：
   - 采用**结构化 JSON 审计日志**（与 `pii:decrypt` 明文查看审计口径一致），记录 `traceId`、`tenantId`、`channel`（`TENANT`/`DISTRIBUTOR`）、`operatorId`、`documentType`、`filterSummary`（不含明文 PII）、`rowCount`、`durationMs`、`outcome`（`SUCCESS`/`REJECTED_LIMIT`/`RATE_LIMITED`/`ERROR`）。

## 备选方案

- **异步导出任务（任务表 + 文件存储 + 轮询下载）**：适合十万/百万级导出，但需引入 `cmn_export_task` 表、OSS/本地文件存储与过期清理，违背当前轻量单体原则；同步流式 + 10,000 行上限 + 93 天时间窗已覆盖日常财务与分销商对账需求，未来有超大数据量需求再平滑演进。
- **在 `cms_commission_record` 冗余 `order_paid_at`**：虽可按订单支付时间直接查分润，但会破坏订单与分润的事件/字段解耦边界；对账时以 `order_id` 关联订单与分润导出表即可满足。
- **导出仅保留订单主单或仅保留订单行**：仅主单无法按 SKU 核对明细，仅拆行则主单金额在 Excel 汇总会翻倍；因此成对提供主单导出与订单行导出，各自保持所见即所得。
- **新增 `cmn_export_audit_log` 落库表**：增加表结构与前端页面开发量；当前结构化 JSON 日志已能完整接入日志中心做审计检索。

## 影响

- **Schema 与生成物**：需更新 `dms-app/src/main/resources/db/migration/V1__init_schema.sql`（新增业务时间列与配套索引），同步更新演示种子 `demo_seed.sql` 与重生成 `docs/generated/db-schema.md`。
- **公共能力**：在 `dms-common` 抽取通用的受控导出工具（CSV RFC-4180 + 防公式注入写入器、时间窗校验、金额/比例格式化、限流与结构化审计组件），在 `ErrorCode` 补充导出超限等细分错误码（如 `42219 EXPORT_ROW_LIMIT_EXCEEDED`）。
- **业务模块**：
  - `dms-order` / `dms-integration`：扩展开放回调可选时间字段、持久化新时间列、补齐订单行列表/导出及主单/逆向单 `timeField`/`sortBy`/`sortDir` 与导出。
  - `dms-commission`：落库 `reversed_at`，统一查询参数命名并补齐正向分润与冲正流水双端导出。
  - `dms-settlement`：回写提现单 `paid_at`/`terminated_at` 与打款单 `failed_at`，新增打款执行单分页查询与导出，补齐流水/提现双端导出。
- **前端**：本次聚焦后端与数据库落地，前端页面（`frontend-admin` / `frontend-mobile`）后续按本契约统一对接。

## 验证方式

1. **Schema 门禁**：运行 `make generate-db-schema` 与 Schema 漂移校验测试通过。
2. **业务时间准确性**：单测与集成测试验证开放回调传/不传可选时间字段时落库行为、`expected_settle_at` 计算、分润全额冲正 `reversed_at`、提现打款成功 `paid_at` / 终止 `terminated_at` 与打款失败 `failed_at`。
3. **查询契约与安全**：验证全部 8 类单据的 `timeField`/`sortBy`/`sortDir` 白名单（非法值返回 `400`）、左闭右开 `[from, to)`、跨租户隔离与分销商仅见本人数据。
4. **导出安全与功能**：
   - 权限矩阵：租户缺 `export:execute` 或缺域读权限返回 `403`；分销商冻结/清退返回 `403`，访问租户导出或逆向/打款导出返回 `403`/`404`。
   - 保护机制：缺少 `from`/`to` 或跨度 > 93 天返回 `400`；超 `10,000`（租户）/ `2,000`（分销商）行返回 `422` 且不输出残缺 CSV；高频触发 `429` + `Retry-After`。
   - CSV 内容：校验 UTF-8 BOM、元/百分比格式、脱敏字段、RFC-4180 引号/换行转义、以 `=+-@\t\r` 开头文本前置 `'` 防公式注入，以及结构化审计日志输出。
5. **全量回归**：执行 `make verify-backend` 与 `make verify-integration` 全绿，并登记至 [QUALITY_SCORE.md](../QUALITY_SCORE.md)。
