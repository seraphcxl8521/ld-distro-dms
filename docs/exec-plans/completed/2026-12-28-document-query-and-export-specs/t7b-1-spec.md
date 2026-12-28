你是阶段 3 拆细子任务 T7b-1 的执行智能体（真实业务时间落库与统一查询集成测试）。

## 任务目标（聚焦单一职责，控制在 5 分钟内完成）
仅新建 **1 个集成测试类**：`dms-app/src/test/java/com/ld/dms/app/integration/DocumentTimeQueryMysqlRedisIntegrationTest.java`。
**不要测试 CSV 导出安全、限流或公式注入**（那些由 T7b-2 负责）。
本机 Colima + `ld-distro-dms-mysql` + `ld-distro-dms-redis` 已启动且 Healthy，最新 `V1__init_schema.sql` 已迁移至 `ld_distro_dms_export` 库；环境变量位于主工作树 `/Volumes/Data_Mac/Workspace/orca/workspaces/ld-distro-dms-export/.env`（不要把 `.env` 提交进 Git）。

## 允许修改的文件范围
- `dms-app/src/test/java/com/ld/dms/app/integration/DocumentTimeQueryMysqlRedisIntegrationTest.java`（新建）
- 若真实 MySQL 联调暴露阶段 1/2 的实际 SQL/映射 Bug，允许做最小化精准修复并在汇报中明确列出。

## 测试场景（`@Tag("integration")` + `@SpringBootTest(webEnvironment = RANDOM_PORT)`）
- 参考同目录下 `OrderMysqlRedisIntegrationTest` / `SettlementPayoutMysqlRedisIntegrationTest` 即可，使用唯一租户编码（如带 `System.nanoTime()` 后缀）避免与其他测试冲突。
1. **订单/逆向单业务时间落库**：
   - 通过 `OrderCommandFacade` 传入自定义 `paidAt`/`shippedAt`/`receivedAt`/`appliedAt`/`refundedAt`/`closedAt`，直接查 DB 验证列值准确且 `expected_settle_at = received_at + settlement_window_days`；
   - 缺省不传时间时自动回退为非空当前时间。
2. **分润全额冲正 `reversed_at` 与结算提现/打款时间落库**：
   - 验证 `cms_commission_record.reversed_at`（可通过触发 `ReverseOrderCommissionHandler` 或全额冲正流程校验 DB 列值，若造全链路耗时可直接验证 Mapper/Handler 真实 MySQL 读写）；
   - 验证提现打款成功回写 `stl_withdrawal_request.paid_at`、人工终止写入 `terminated_at`、打款失败写入 `stl_payout_order.failed_at`。
3. **统一查询与排序白名单（HTTP）**：
   - 用 `TestRestTemplate` 调租户端列表接口验证按业务时间字段左闭右开 `[from, to)` 筛选与 `sortBy`/`sortDir` 排序准确（覆盖订单 `paidAt`/`settledAt`、订单行 `paidAt`、逆向 `appliedAt`、分润 `reversedAt`、提现 `paidAt`、打款 `failedAt`）；
   - 验证非法 `timeField`/`sortBy`/`sortDir` 或 `from >= to` 返回 HTTP `400`。

## 验证执行
```bash
set -a && . /Volumes/Data_Mac/Workspace/orca/workspaces/ld-distro-dms-export/.env && set +a && JAVA_HOME=/opt/homebrew/opt/openjdk@21 PATH="/opt/homebrew/opt/openjdk@21/bin:$PATH" mvn -pl dms-app test -Dtest=DocumentTimeQueryMysqlRedisIntegrationTest -Dgroups=integration -Ddms.test.excludedGroups=none
```
通过后使用中文 commit message 在当前子分支提交（不 push）。

## 交付与汇报
完成后汇报：新增/修改文件清单、是否修复联调 Bug、测试通过数、commit hash。
Placement: this machine (local), the user named it.
