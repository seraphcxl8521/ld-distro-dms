你是阶段 3 子任务 T7 的执行智能体（全链路真实 MySQL + Redis 集成测试）。

## 任务目标
按照 `docs/design-docs/013-document-query-time-fields-and-controlled-export.md` 第 5 节与 Issue #9，在 `dms-app` 新增端到端真实 MySQL + Redis 集成测试（如 `DocumentQueryExportMysqlRedisIntegrationTest`），完整验证 8 类核心业务单据的时间落库链路、全仓统一查询/排序契约与双通道受控流式 CSV 导出安全机制。

## 允许修改的文件范围
- `dms-app/src/test/java/com/ld/dms/app/integration/**`
- 若在真实 MySQL/Redis 联调中发现阶段 1/2 的实际缺陷（如 SQL 语法、MyBatis XML 映射、Sa-Token 权限或 Redis 限流 Bug），允许做最小化精准修复并在汇报中明确列出。

## 具体测试覆盖要求
参考既有 `*MysqlRedisIntegrationTest.java`（如 `OrderMysqlRedisIntegrationTest`、`CommissionOutboxMysqlRedisIntegrationTest`、`SettlementMysqlRedisIntegrationTest`）的测试基类与命名规范（确保能被 `make verify-integration` 自动扫描执行）：
1. **业务时间端到端落库与查询**：
   - 通过开放回调（或服务层+HTTP）传入自定义 `paidAt`/`shippedAt`/`receivedAt`/`appliedAt`/`refundedAt`/`closedAt`，验证 `ord_distribution_order` 与 `ord_reverse_order` 落库准确且 `expected_settle_at = received_at + settlement_window_days`；
   - 验证分润全额冲正落库 `cms_commission_record.reversed_at`；
   - 验证提现打款成功回写 `stl_withdrawal_request.paid_at`、人工终止写入 `terminated_at`、打款失败写入 `stl_payout_order.failed_at`。
2. **统一查询与排序白名单**：
   - 验证订单、订单行、逆向单、正向分润、冲正流水、资金流水、提现单、打款执行单按不同 `timeField`（如 `paidAt`/`settledAt`/`reversedAt`/`reviewedAt`/`failedAt`）左闭右开 `[from, to)` 筛选与 `sortBy`/`sortDir` 排序准确；
   - 验证非法 `timeField`/`sortBy`/`sortDir` 或 `from >= to` 返回 HTTP `400`。
3. **双通道受控 CSV 导出与安全红线**：
   - **权限与隔离**：租户缺 `export:execute` 或缺域读权限返回 `403`；租户 A 无法导出租户 B 数据；分销商仅能导出本人数据，冻结/清退分销商拒绝导出（`403`）；分销商访问租户导出返回 `403`。
   - **时间窗与超限预检**：缺 `from`/`to` 或跨度 > 93 天返回 `400`；超出最大行数（可通过测试配置覆写小上限如 `maxRows=2` 验证真实超限路径）返回 HTTP `422` + 错误码 `42219`，且响应体为标准 JSON（绝不输出残缺 CSV）。
   - **真实 Redis 频次限流**：连续两次导出触发 HTTP `429 Too Many Requests` 且携带 `Retry-After` 响应头。
   - **CSV 内容与防注入**：校验 UTF-8 BOM、表头中文、金额转元（2 位小数，含负数不被破坏）、分润比例转百分比（2 位小数）、脱敏收款信息无明文 PII、含 `,`/`"`/换行的 RFC-4180 转义以及 `=CMD()`/`+1+1`/`@SUM` 等文本前置单引号 `'` 防 Excel 公式注入。
4. **验证执行**：
   - 若本机 MySQL/Redis 未启动，先检查 `Makefile`（如 `make demo-up` 或 docker compose）确认启动方式；运行新增集成测试及 `make verify-integration`（或指定集成测试命令）全部通过。
   - 确认 `SourceArchitectureGuardTest`、`SchemaGateTest` 通过。
5. 使用中文 commit message 在当前主分支提交全部改动（不 push）。

## 交付与汇报
完成后汇报：新增/修改文件清单、真实 MySQL+Redis 集成测试运行命令与通过数、是否顺带修复了联调缺陷、commit hash。
Placement: this machine (local), the user named it.
