你是独立集成验收任务 A5（超限预检与 CSV 格式/防注入/审计黑盒验收）的执行智能体（`codex`）。

## 严格约束（必读）
- **只验不改**：严禁修改任何源码/配置/文档，严禁 `git commit`。
- **绝对不动环境**：严禁启停 Docker/Colima/MySQL/Redis/Java 进程，严禁 `kill`/`pkill`，严禁 `FLUSHDB` 或清空整表！
- **数据隔离与清理**：所有测试数据使用唯一随机前缀租户（如 `ACC_A5_<random>`），结束后仅按本任务创建的 `tenant_id` 与对应 `dms:export:rl:*:<tenantId>:*` Redis key 精准清理。
- 覆盖代表性 CSV 与安全边界，控制在 ~5 分钟内完成。

## 验收环境
- **绑定实例**：`http://127.0.0.1:18502`（小上限专测实例：`dms.export.max-rows.tenant=2`、`dms.export.max-rows.distributor=2`，关闭后台调度；日志文件 `/tmp/dms-exp-18502.log`）。
- MySQL/Redis 连接信息位于 `/Volumes/Data_Mac/Workspace/orca/workspaces/ld-distro-dms-export/.env`（不要打印密钥）。

## 验收清单
1. **超限预检 `422(42219)` 无残缺 CSV**：
   - 租户插入 3 条订单（超过 `max-rows.tenant=2`）调 `/api/tenant/v1/orders/export`：断言 HTTP `422`、`Content-Type` 为 `application/json`、响应体 JSON `code == 42219`，**绝无 UTF-8 BOM 或 CSV 数据流出**；
   - 分销商插入 3 条本人订单调 `/api/distributor/v1/orders/export`（或使用不同操作员避开限流键）：同样断言 HTTP `422`、`code == 42219`。
2. **代表性 CSV 格式、脱敏、RFC-4180 转义与防公式注入**（各插 1–2 行，避免触超限；用不同测试用户或 `DEL` 自己用户的单条限流键避开 10s 冷却）：
   - **订单行导出**（SKU 名称含逗号 `,`、双引号 `"`、换行 `\n` 与公式前缀 `=CMD()`）：断言响应前 3 字节为 UTF-8 BOM（`EF BB BF`）、`Content-Type: text/csv`、`Content-Disposition: attachment`、中文表头完整、金额列为元（2 位小数）、特殊字符正确 RFC-4180 双引号包裹且 `"` 转义为 `""`、`=CMD()` 被前置单引号 `'`；
   - **提现申请单导出**（驳回原因含 `+1+1`、`payee_info_masked` 为脱敏值、`payee_info_encrypted` 模拟密文）：断言导出结果含脱敏值、**绝不含明文敏感值或密文**，`+1+1` 被前置单引号 `'`；
   - **资金流水导出**（含负数 `delta_amount = -500`）：断言负数金额输出为 `-5.00`（**未被误加单引号**）；
   - **分润明细导出**（`rate_bps = 1250`）：断言比例列输出为 `12.50%`，金额为元（2 位小数）。
3. **结构化导出审计日志核验**：
   - 只读检索 `/tmp/dms-exp-18502.log` 中包含本任务 `tenantId` 的 `SECURITY_AUDIT` 日志，确认记录了 `SUCCESS` 与 `REJECTED_LIMIT` 事件及 `documentType`/`rowCount`/`durationMs`/`traceId`，且不含明文 PII。
4. **清理**：按本任务 `tenant_id` 精准清理 MySQL 与 Redis 限流键。

## 交付与汇报
完成后用中文汇报：逐项 PASS/FAIL 判定、精确断言计数、样本 CSV 脱敏摘要、审计日志核验结果、发现的缺陷/观察项及清理结果。
Placement: this machine (local), the user named it.
