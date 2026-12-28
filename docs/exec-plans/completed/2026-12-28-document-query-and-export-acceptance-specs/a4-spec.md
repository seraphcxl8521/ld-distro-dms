你是独立集成验收任务 A4（受控导出权限矩阵、隔离与限流黑盒验收）的执行智能体（`codex`）。

## 严格约束（必读）
- **只验不改**：严禁修改任何源码/配置/文档，严禁 `git commit`。
- **绝对不动环境**：严禁启停 Docker/Colima/MySQL/Redis/Java 进程，严禁 `kill`/`pkill`，严禁 `FLUSHDB` 或清空整表！
- **数据隔离与清理**：所有测试数据使用唯一随机前缀租户（如 `ACC_A4A_<random>`、`ACC_A4B_<random>`），结束后仅按本任务创建的 `tenant_id` 与对应 `dms:export:rl:*:<tenantId>:*` Redis key 精准清理。
- 覆盖核心安全与权限主路径，控制在 ~5 分钟内完成。

## 验收环境
- **绑定实例**：`http://127.0.0.1:18501`（默认上限 10,000 / 2,000，默认限流 租户 10s / 分销商 60s，关闭后台调度）。
- MySQL/Redis 连接信息位于 `/Volumes/Data_Mac/Workspace/orca/workspaces/ld-distro-dms-export/.env`（不要打印密钥）。

## 验收清单
1. **匿名与权限矩阵**：
   - 未登录调用租户导出与分销商导出返回 HTTP `401`；
   - 创建仅具 `OPERATOR` 角色（无 `export:execute`）的租户账号，调用 `/api/tenant/v1/orders/export`、`/api/tenant/v1/commission/records/export`、`/api/tenant/v1/settlement/payouts/export` 均返回 HTTP `403`；
   - 具备 `order:read` + `export:execute` 的租户账号正常导出返回 `200`。
2. **多租户隔离与分销商越权防护**：
   - 租户 A 与租户 B 各插入 1 条订单，租户 A 导出（并测试伪造请求头 `X-Tenant-Id: <tenantB>`）结果中只含租户 A 订单，绝不含租户 B；
   - 同租户分销商 A 与分销商 B 各插入 1 条订单，分销商 A 调用 `/api/distributor/v1/orders/export` 仅含本人订单；
   - 分销商 A 调用租户导出接口（如 `/api/tenant/v1/orders/export`）返回 HTTP `403`；
   - 分销商 A 调用不存在的逆向/打款导出路径（`/api/distributor/v1/reverse-orders/export`、`/api/distributor/v1/settlement/payouts/export`）返回 `404`（或 `403/405`，如实记录）；
   - 将分销商 B（已持有效 Token）在 DB 中置为 `FROZEN`（模拟风控瞬间），再调 `/api/distributor/v1/orders/export` 断言返回 HTTP `403`（`40305 DISTRIBUTOR_NOT_ACTIVE`）。
3. **强制时间窗 `400` 与真实 Redis 频次限流 `429 + Retry-After`**：
   - 缺 `from` 或缺 `to` 或跨度 > 93 天（如 94 天）调导出返回 HTTP `400`；
   - 同一租户管理员连续两次调 `/api/tenant/v1/orders/export`：第 1 次 HTTP `200`，第 2 次 HTTP `429` 且响应头含 `Retry-After`（数值 > 0）；
   - 同一分销商连续两次调 `/api/distributor/v1/orders/export`：第 1 次 HTTP `200`，第 2 次 HTTP `429` 且响应头含 `Retry-After`（数值 > 0）。
   - 验证完成后用 `DEL` 精准删除本任务创建的 Redis 限流键（勿 `FLUSHDB`），按 `tenant_id` 清理 MySQL 数据。

## 交付与汇报
完成后用中文汇报：逐项 PASS/FAIL 判定、精确断言计数、发现的缺陷/观察项及清理结果。
Placement: this machine (local), the user named it.
