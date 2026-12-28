你是独立集成验收任务 A3（全仓统一查询与排序白名单黑盒验收）的执行智能体（`codex`）。

## 严格约束（必读）
- **只验不改**：严禁修改任何源码/配置/文档，严禁 `git commit`。
- **绝对不动环境**：严禁启停 Docker/Colima/MySQL/Redis/Java 进程，严禁 `kill`/`pkill`，严禁 `FLUSHDB` 或清空整表！
- **数据隔离与清理**：所有测试数据必须使用唯一随机前缀租户（如 `ACC_A3_<random>`），结束后仅按本任务创建的 `tenant_id` 精准删除 MySQL 记录。
- 覆盖 8 类单据代表性主路径，不堆砌全排列，控制在 ~5 分钟内完成。

## 验收环境
- **绑定实例**：`http://127.0.0.1:18501`（主测试实例，关闭后台调度）。
- MySQL/Redis 连接信息位于 `/Volumes/Data_Mac/Workspace/orca/workspaces/ld-distro-dms-export/.env`（不要打印密钥）。

## 验收清单
使用平台/租户 API 创建唯一测试租户并登录，用 `mysql` CLI 直接插入各单据最小样本行（时间拉开梯度，确保左闭右开 `[from, to)` 边界可区分）：
1. **8 类单据代表性 `timeField` 左闭右开 `[from, to)` 与 `sortBy`/`sortDir` 核验**：
   - 分销订单 `/api/tenant/v1/orders`：验证 `timeField=paidAt` 与 `settledAt`、`[from, to)` 含 `from` 不含 `to`、`sortBy=totalPaidAmount&sortDir=ASC`；
   - 分销订单行 `/api/tenant/v1/orders/items`：验证按 `timeField=paidAt` + `externalSkuId` 筛选，返回携带主单号/订单状态/主单时间；
   - 逆向订单 `/api/tenant/v1/reverse-orders`：验证 `timeField=appliedAt`；
   - 正向分润 `/api/tenant/v1/commission/records`：验证 `timeField=reversedAt` 与 `sortBy=commissionAmount`；
   - 分润冲正 `/api/tenant/v1/commission/reversals`：验证 `timeField=createdAt` 与 `sortDir=ASC`；
   - 资金流水 `/api/tenant/v1/settlement/ledger`：验证 `timeField=createdAt` 与 `sortBy=deltaAmount`；
   - 提现申请 `/api/tenant/v1/settlement/withdrawals`：验证 `timeField=paidAt` 与 `terminatedAt`；
   - 打款执行单 `/api/tenant/v1/settlement/payouts`：验证独立分页列表按 `timeField=failedAt` 与 `status` 筛选；
   - 抽测分销商端 `GET /api/distributor/v1/orders/items` 确认仅返回本人订单行。
2. **非法参数与边界 `400`**：
   - 抽测非法 `timeField`（如 `foo` 或 `created_at`）、非法 `sortBy`（如 `id; DROP TABLE`）、非法 `sortDir=up`、`from == to`、`from > to`、`pageSize=101`，全部断言 HTTP `400`。
3. **清理**：按本任务 `tenant_id` 精准清理测试数据；确认 `/tmp/dms-exp-18501.log` 无本任务异常堆栈。

## 交付与汇报
完成后用中文汇报：逐项 PASS/FAIL 判定、精确断言计数、发现的缺陷/观察项及清理结果。
Placement: this machine (local), the user named it.
