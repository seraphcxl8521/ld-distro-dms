# dms-order 模块实现与集成验收执行计划

- 状态：Completed
- 负责人：Orchestration Coordinator（委派 `pi` / `claude` / `codex` 并行执行）
- 开始日期：2026-12-28
- 关联规格/设计/Issue：[core-business-flows.md](../../product-specs/core-business-flows.md)、[003-order-item-commission-and-negative-balance-reversal.md](../../design-docs/003-order-item-commission-and-negative-balance-reversal.md)、[007-commission-calculation-boundary.md](../../design-docs/007-commission-calculation-boundary.md)、[009-distributor-hierarchy-auth-and-upgrade.md](../../design-docs/009-distributor-hierarchy-auth-and-upgrade.md)、[010-order-lifecycle-snapshot-and-reverse-flow.md](../../design-docs/010-order-lifecycle-snapshot-and-reverse-flow.md)、[tech-debt-tracker.md](../tech-debt-tracker.md)（`TD-001`）

## 目标

按照设计文档 `010` 完成 `dms-order` 正逆向分销订单核心域模块、双端只读查询 API、ShedLock 定时结算任务以及 `OutboxEventPublisher` 持久化实现（清偿 `TD-001`），并通过真实 MySQL/Redis 集成测试与全量 `make verify` 门禁验收。

## 背景与约束

- 现有 4 张 `ord_*` 表零 DDL 变更；严禁修改 `V1__init_schema.sql`。
- `dms-order` 仅单向依赖 `dms-common`、`dms-tenant-iam`（`TenantQueryFacade`）与 `dms-distributor`（`AttributionSnapshotFacade`），严禁依赖 `dms-commission` / `dms-settlement` / `dms-integration`。
- `@Scheduled` 定时任务必须集中声明在 `dms-app`（满足 `SourceArchitectureGuardTest`）。
- 金额统一使用 `BIGINT`（分）与 `Money` 值对象，严禁浮点运算；SQL 100% 参数化，严禁 `${...}`。
- 编排与熔断策略：每 5 分钟巡检一次活跃子任务；若任一子任务运行时长接近 30 分钟，先指令该智能体记录已完成的工作与剩余项，再停止并二次拆细重派，避免重复执行。

## 范围与非目标

- **范围**：
  - `dms-common`：`ErrorCode` 新增订单域 5 个细分错误码（`40904`、`42206`–`42209`）。
  - `dms-order`：领域枚举/实体/Mapper、纯领域分摊与金额校验、正向落单与快照、履约状态机与单笔结算、逆向三态编排与挂起解除、`OrderCommandFacadeImpl`、双端只读查询服务与单元测试。
  - `dms-app`：`MyBatisOutboxEventPublisher`（清偿 `TD-001`）、租户/分销商只读 Controller、`OrderSettlementScheduler`（ShedLock）、`OrderMysqlRedisIntegrationTest`。
- **非目标**：
  - 不实现 `/api/open/v1/**` 外部回调验签控制器（归属 `dms-integration`）。
  - 不实现 `dms-commission` / `dms-settlement` 的 Outbox 消费者。

## 步骤与并行编排（DAG）

- [x] **T1**（阶段 0｜难度 2｜8m｜`pi`）：基础契约、错误码、依赖与持久层骨架（已完成，耗时 ~4m，`test-compile` + `SourceArchitectureGuardTest` 4/4 通过）
- [x] **T2**（阶段 1 并行｜依赖 T1｜难度 3｜7m｜`claude`）：纯领域无行明细退款分摊器（`ReverseRefundAllocator`）与金额校验（`OrderAmountValidator`）及参数化单测（已完成，40/40 单测通过）
- [x] **T3**（阶段 1 并行｜依赖 T1｜难度 3｜9m｜`claude`）：正向落单与归因快照固化服务（`OrderCreationService`、`OrderOutboxSupport`）及单测（已完成，14/14 单测通过）
- [x] **T4**（阶段 1 并行｜依赖 T1｜难度 3｜8m｜`claude`）：履约状态机与单笔结算服务（`OrderFulfillmentService`）及单测（已完成，15/15 单测通过）
- [x] **T5**（阶段 1 并行｜依赖 T1｜难度 2｜6m｜`pi`）：`OutboxEventPublisher` 持久化实现（`dms-app`，清偿 `TD-001`）及单测（已完成，4/4 单测通过）
- [x] **T6**（阶段 2 并行｜依赖 T2,T3,T4｜难度 3｜9m｜`claude`）：逆向三态编排（`ReverseOrderService`）与 `OrderCommandFacadeImpl` 及单测（已完成，24/24 单测通过，`dms-order` 全量 107/107 通过）
- [x] **T7**（阶段 2 并行｜依赖 T1｜难度 2｜8m｜`pi`）：双端只读查询服务（`TenantOrderQueryService`、`DistributorOrderQueryService`、`OrderQueryFacadeImpl`）及单测（已完成，14/14 单测通过）
- [x] **T9**（阶段 2 并行｜依赖 T4｜难度 2｜6m｜`pi`）：ShedLock 定时结算任务入口（`dms-app` `OrderSettlementScheduler`）及单测（已完成，7/7 单测 + `SourceArchitectureGuardTest` 4/4 通过）
- [x] **T8**（阶段 2b｜依赖 T7｜难度 2｜8m｜`pi`）：租户/分销商只读 Controller（`TenantOrderController`、`DistributorOrderController`）及 WebMvc 单测（已完成，8/8 单测通过）
- [x] **T10a**（阶段 3｜依赖 T5,T6,T8,T9｜`codex`）：编写 `OrderMysqlRedisIntegrationTest` 5 大场景 + 修复 `OrderSettlementScheduler` 返回 `Integer`（30m 熔断留痕：场景 1/2/3/5 与 4 前半已通过）
- [x] **T10b**（阶段 3 拆细｜依赖 T10a｜难度 2｜4m｜`codex`）：修复 `OrderSettlementScheduler` 启动抢锁竞态并复跑 `OrderMysqlRedisIntegrationTest`（5/5）与 `OrderSettlementSchedulerTest`（7/7）（已完成，全部通过）
- [x] **T11**（阶段 3｜依赖 T10｜难度 1｜5m｜`pi`）：全量 `make verify` 门禁验收、`QUALITY_SCORE.md` 与 `TD-001` 更新及计划归档（已完成：`make verify` 676/676 + `make verify-integration` 17/17 均通过，文档已同步并归档）

## 子任务断点记录区（如遇超时熔断时由子任务或协调者登记）

### T10 断点（2026-12-28 11:57，达到 30 分钟运行上限）

1. **已创建/修改文件**：
   - 新增 `dms-app/src/test/java/com/ld/dms/app/integration/OrderMysqlRedisIntegrationTest.java`（覆盖设计文档 010 验收场景 1–5，`@Tag("integration")` + `@SpringBootTest(RANDOM_PORT)`，测试属性将 `dms.order.settlement-scan-delay-ms` 设为 `3600000`）。
   - 修改 `dms-app/src/main/java/com/ld/dms/app/scheduler/OrderSettlementScheduler.java`：`scanAndSettleDueOrders()` 返回类型由 `int` 改为 `Integer`，避免 ShedLock `MethodProxyScheduledLockAdvisor` 对原始类型返回值抛出 `LockingNotSupportedException`。
2. **已通过场景**（`JAVA_HOME=/opt/homebrew/opt/openjdk@21`，本地 MySQL 8.0 + Redis 容器已启动，Flyway V1 已执行）：
   - Scenario 1（正向落单、归因快照含 FROZEN 祖先 B 与 `rule_version=NULL`、`cmn_outbox_event` 存在 `DistributionOrderCreated`、0 元拒单 `42206`、非 ACTIVE 拒单 `40305`、幂等重放不重复写 Outbox、指纹冲突 `40904`）：通过。
   - Scenario 2（`PAID->RECEIVED` 跳级、`expected_settle_at` 固化、修改租户 `settlementWindowDays` 不回溯、迟到 `SHIPPED` 幂等忽略、无逆向单 `markCompleted` 立即结算并写 `DistributionOrderSettled`、有 `PROCESSING` 逆向单挂起）：通过。
   - Scenario 3（无行明细 `T=3333` 尾差按 `rem_i` 降序 + `order_item_id` 升序分摊到 `(1667,1000,666)`、带行明细后续部分退、超退 `42208`/超数量 `42209`、未结算全退 `CLOSED` 且无结算事件、已结算全退保持 `SETTLED` 且 `orderWasSettled=true`）：通过。
   - Scenario 5（租户端列表/详情/逆向列表跨租户隔离、分销商端仅返回本人归因订单且不暴露 `buyerExternalId`/`attributionSnapshot`）：通过。
3. **失败场景与根因**：
   - Scenario 4 前半（两笔 `PROCESSING` 逆向单：关闭第一笔保持 `settlement_hold=1`，退款第二笔解除挂起并立即 `SETTLED`，`netSettledAmount=8000`）已执行通过。
   - Scenario 4 后半在 `OrderMysqlRedisIntegrationTest:554` 失败：`scanAndSettleDueOrders()` 返回 `null`（`Expecting actual not to be null`），且 surefire 日志中测试调用时没有出现 `selectDueForSettlement` SQL，说明该调用被 ShedLock 跳过（未拿到锁），而启动时 `scheduling-1` 线程已以同一锁名 `dms:order:settle-scan` 执行过一次初始扫描并持有 `lockAtLeastFor=PT5S`。测试已尝试在调用前执行 `DELETE FROM shedlock WHERE name = 'dms:order:settle-scan'`，但仍被跳过。
   - **下一步需排查/修复**：确认 ShedLock 实际插入的 `shedlock.name` 是否与删除条件一致（可先 `SELECT name, lock_until, locked_at FROM shedlock` 或检查 `jdbcTemplate.update` 返回值），并在集成测试中确保调度器以可获取锁的方式执行（例如覆盖 `LockProvider` 为测试实现、等待启动锁过期后重试，或直接通过 `AopTestUtils.getTargetObject` 调用并单独验证 `@SchedulerLock` 元数据），随后重跑 `OrderMysqlRedisIntegrationTest` 与 `OrderSettlementSchedulerTest`。

## 验证

- 命令或检查：
  - 各子任务定向 `mvn -pl <module> -Dtest=<Tests> test`
  - 集成测试：`mvn -pl dms-app -Dtest=OrderMysqlRedisIntegrationTest test` / `make verify-integration`
  - 全量门禁：`make verify`
- 预期结果：全部单测、架构守卫（`SourceArchitectureGuardTest`）、Schema 门禁（`SchemaGateTest`）与 MySQL/Redis 集成测试 100% 通过。

## 风险与回退

- 同阶段并行任务按文件所有权严格隔离，若出现编译签名偏差由协调者直接指派对应 worker 修复。
- 任一子任务超过 ~30 分钟未完成时，先记录已完成成果再停止并二次拆细，不回滚已完成并通过单测的代码。

## 结果（完成时填写）

- 实际结果：已完成 `dms-order` 正逆向订单核心域、双端只读查询 API、ShedLock 定时结算任务与 `dms-app` 的 `MyBatisOutboxEventPublisher`（清偿 `TD-001`）；零 DDL 变更，未修改 `V1__init_schema.sql`，未引入越界模块依赖。
- 验证证据（2026-12-28，JDK 21，本地真实 MySQL 8.0.46 + Redis 7）：
  - `JAVA_HOME=/opt/homebrew/opt/openjdk@21 PATH="/opt/homebrew/opt/openjdk@21/bin:$PATH" make verify` -> exit code 0；`generate-db-schema` 26 tables（sha256=`5851481467b5c4f2e2334dbb19ad7870cac12e7ef34376106a257645374a3340`），0 drift；后端共 **676/676** 通过（`dms-common` 38 + `dms-tenant-iam` 146 + `dms-distributor` 109 + `dms-order` 107 + `dms-commission` 98 + `dms-app` 178，0 failures/errors/skipped，含 `OrderSettlementSchedulerTest` 7、`TenantOrderControllerTest` 5、`DistributorOrderControllerTest` 3、`MyBatisOutboxEventPublisherTest` 4、`SourceArchitectureGuardTest` 4、`SchemaGateTest` 10）；`verify-frontend` 双端（`frontend-admin` vue-tsc + vite build；`frontend-mobile` type-check + build:h5 + build:mp-weixin）全部通过。
  - `set -a && . ./.env && set +a && JAVA_HOME=/opt/homebrew/opt/openjdk@21 PATH="/opt/homebrew/opt/openjdk@21/bin:$PATH" make verify-integration` -> exit code 0；**17/17** 通过（`OrderMysqlRedisIntegrationTest` 5/5 + `DistributorMysqlRedisIntegrationTest` 7/7 + `IamMysqlRedisIntegrationTest` 2/2 + `MysqlRuntimeIntegrationTest` 3/3）。
- 与计划的偏差：无范围性偏差；T10 已按断点记录修复 ShedLock 启动抢锁竞态并复跑通过；T11 全量门禁一次通过，无需代码/DDL 修复。
- 遗留技术债：`TD-001` 已标记 `Resolved`（证据：`MyBatisOutboxEventPublisher` 实现于 `dms-app`，单测 `MyBatisOutboxEventPublisherTest` + 真实 MySQL `cmn_outbox_event` 写入由 `OrderMysqlRedisIntegrationTest` 验证）；`dms-order` 独立 HTTP 黑盒端到端验收、`dms-settlement` / `dms-integration`（含 `/api/open/**` 验签与受控 CSV 导出）尚未实现，相关验收为 `Not measured`。
