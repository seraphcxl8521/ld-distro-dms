你是阶段 3 拆细子任务 T7b 的执行智能体（编写并运行真实 MySQL + Redis 端到端集成测试）。

## 前置已就绪（无需重复检查）
- T7a（commit `67d4485`）已完成：
  - `IamChannelInterceptor` 已支持分销商通道 `ACTIVE` 状态准入校验（非 `ACTIVE` 返回 `403 DISTRIBUTOR_NOT_ACTIVE`）。
  - 本机 Colima + `ld-distro-dms-mysql` + `ld-distro-dms-redis` 容器已启动且 Healthy，`.env` 中 `ld_distro_dms_export` 库已执行最新 `V1__init_schema.sql` 迁移。
- **严禁花时间反复调研无关文件**，直接参考 `dms-app/src/test/java/com/ld/dms/app/integration/OrderMysqlRedisIntegrationTest.java` 编写 `DocumentQueryExportMysqlRedisIntegrationTest.java` 并运行。

## 允许修改的文件范围
- `dms-app/src/test/java/com/ld/dms/app/integration/DocumentQueryExportMysqlRedisIntegrationTest.java`（新建）
- 若真实 MySQL/Redis 联调暴露阶段 1/2 的实际 SQL/映射/导出 Bug，允许做最小化精准修复并在汇报中明确列出。

## 核心测试场景（使用 `@Tag("integration")` + `@SpringBootTest(webEnvironment = RANDOM_PORT)` + `TestRestTemplate` / 真实 HTTP 调用）
1. **业务时间端到端落库与查询**：
   - 通过 `OrderCommandFacade`（或开放回调）传入自定义 `paidAt`/`shippedAt`/`receivedAt`/`appliedAt`/`refundedAt`/`closedAt`，断言 DB 列值准确且 `expected_settle_at = received_at + settlement_window_days`；
   - 断言分润全额冲正写入 `cms_commission_record.reversed_at`；
   - 断言提现打款成功回写 `stl_withdrawal_request.paid_at`、人工终止写入 `terminated_at`、打款失败写入 `stl_payout_order.failed_at`。
2. **统一查询与排序白名单（HTTP）**：
   - 覆盖 8 类单据按不同 `timeField`（至少抽测订单 `paidAt`/`settledAt`、逆向 `appliedAt`、分润 `reversedAt`、提现 `paidAt`、打款 `failedAt`）左闭右开 `[from, to)` 与 `sortBy`/`sortDir` 查询准确；
   - 非法 `timeField`/`sortBy`/`sortDir` 或 `from >= to` 返回 HTTP `400`。
3. **双通道受控 CSV 导出与安全机制（HTTP）**：
   - **权限与隔离**：租户缺 `export:execute` 返回 `403`；租户 A 无法导出租户 B 数据；分销商导出仅含本人数据；冻结分销商访问分销商导出接口返回 `403`；分销商访问租户导出接口返回 `403`。
   - **时间窗与超限预检**：缺 `from`/`to` 或跨度 > 93 天返回 `400`；超出上限（如测试用较小 `dms.export.max-rows.tenant=2` 或独立配置测试，或在 `CsvExportExecutor` 测试属性覆盖下）返回 HTTP `422` + 错误码 `42219` 且响应体为 JSON（绝非残缺 CSV）。
   - **真实 Redis 限流**：同一操作员连续两次调用导出接口，第二次返回 HTTP `429` 且携带 `Retry-After` 响应头。
   - **CSV 内容与防注入**：断言 UTF-8 BOM（`0xEF 0xBB 0xBF`）、中文表头、金额转元（2 位小数，负数不被加单引号）、比例转百分比（2 位小数）、收款信息脱敏无明文 PII、含 `,`/`"`/换行字段按 RFC-4180 转义、以 `=`/`+`/`@` 等开头的文本（如 SKU 名称或驳回原因）前置单引号 `'` 防公式注入。
   - 注：每轮测试前清理对应测试租户的 Redis 导出限流键（`dms:export:rl:*`），避免用例间互相限流干扰。

## 验证执行
1. 运行新增集成测试：
   ```bash
   set -a && . ./.env && set +a && JAVA_HOME=/opt/homebrew/opt/openjdk@21 PATH="/opt/homebrew/opt/openjdk@21/bin:$PATH" mvn -pl dms-app test -Dtest=DocumentQueryExportMysqlRedisIntegrationTest -Dgroups=integration -Ddms.test.excludedGroups=none
   ```
2. 运行通过后使用中文 commit message 提交全部改动（不 push）。

## 交付与汇报
完成后汇报：新增/修改文件清单、是否修复联调 Bug、集成测试通过数与输出摘要、commit hash。
Placement: this machine (local), the user named it.
