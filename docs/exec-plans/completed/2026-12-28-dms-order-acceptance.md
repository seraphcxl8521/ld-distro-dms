# dms-order 模块独立集成验收计划

- 状态：Completed（D1–D4 已修复，Codex R1–R5 独立定向复测全绿，0 遗留缺陷）
- 负责人：Orchestration Coordinator（全部委派 `codex` 独立执行）
- 开始日期：2026-12-28
- 关联规格/设计/Issue：[010-order-lifecycle-snapshot-and-reverse-flow.md](../../design-docs/010-order-lifecycle-snapshot-and-reverse-flow.md)、[006-api-contract-and-auth.md](../../design-docs/006-api-contract-and-auth.md)、[007-commission-calculation-boundary.md](../../design-docs/007-commission-calculation-boundary.md)、[2026-12-28-dms-order-implementation.md](2026-12-28-dms-order-implementation.md)

## 目标

由独立 `codex` 智能体对 `dms-order` 模块（含 `dms-app` 的 `MyBatisOutboxEventPublisher`、只读 Controller 与 `OrderSettlementScheduler`）执行真实环境下的黑盒 HTTP、静态合规与核心边界/Outbox/ShedLock 集成验收，补齐 `QUALITY_SCORE.md` 中的独立 HTTP 黑盒验收空白。

## 背景与约束

- 独立验收遵循「只验不改业务代码」原则；如发现真实产品缺陷，如实记录并阻断通过判定，不掩盖。
- 并行 HTTP 黑盒验收（A4–A7）复用阶段 0 打包好的 `dms-app` JAR，分别使用独立端口（`18201`–`18204`）、独立随机前缀租户与 `-Ddms.order.settlement-scan-initial-delay-ms=3600000`，验收后各自按 `tenant_id` 清理数据，确保零冲突。
- 巡检与熔断：每 5 分钟巡检进度；任一子任务接近 30 分钟未完成时，先要求 `codex` 将已完成项与剩余项登记到下方「子任务断点记录区」，再停止并二次拆细重派。

## 范围与非目标

- **范围**：A1–A10（环境/Schema/打包、集成复测、静态合规审计、租户端正向/逆向/RBAC HTTP 黑盒、分销商端脱敏/冻结 HTTP 黑盒、跨租户/跨通道/停用安全红线、正逆向边界与尾差复验、Outbox 与 ShedLock 复验、汇总登记）。
- **非目标**：不验收尚未实现的 `dms-settlement` / `dms-integration`（`/api/open/**`）与真实浏览器 E2E。

## 步骤与并行编排（DAG）

- [x] **A1**（阶段 0｜难度 2｜5m｜`codex`）：环境、Schema 零漂移与 `dms-app` JAR 打包（已完成，耗时 ~3.5m：MySQL 8.0.46 healthy / Redis 7.4.12 PONG / 26 表 0 漂移 / 62M 可执行 JAR `/actuator/health` UP）
- [x] **A2**（阶段 1a 并行｜依赖 A1｜难度 2｜4m｜`codex`）：`make verify-integration` 真实 MySQL/Redis 基线复测（已完成，17/17 PASS，real 13.67s）
- [x] **A3**（阶段 1a 并行｜依赖 A1｜难度 2｜5m｜`codex`）：源码静态合规与 `010` 契约逐条审计（已完成，6/7 PASS，捕获 2 处真实缺陷：D1 查询服务 `QueryWrapper.last("LIMIT ...")` 字符串拼接；D2 `ReverseOrderService.refundReverseOrder` 对已存在 `PROCESSING` 逆向单缺少跨订单 `orderId` 归属校验）
- [x] **A4**（阶段 1a 并行｜依赖 A1｜难度 2｜5m｜`codex`）：租户端正向订单 HTTP 黑盒（`:18201`）（已完成：29/32 PASS，全部读接口 29/29 全过；捕获缺陷 D3：`GlobalExceptionHandler` 未处理 `HttpRequestMethodNotSupportedException`，导致 `POST/PUT/DELETE` 写请求返回 HTTP 500 而非 405）
- [x] **A5**（阶段 1a 并行｜依赖 A1｜难度 2｜5m｜`codex`）：租户端逆向单与 RBAC `order:read` HTTP 黑盒（`:18202`）（已完成：25/25 PASS，0 缺陷，端口已停、数据已清）
- [x] **A6**（阶段 1b 并行｜依赖 A1｜难度 3｜5m｜`codex`）：分销商端直推订单与脱敏/冻结 HTTP 黑盒（`:18203`）（已完成：38/38 PASS，0 缺陷，端口已停、数据已清）
- [x] **A7**（阶段 1b 并行｜依赖 A1｜难度 3｜5m｜`codex`）：订单域安全红线与跨租户强隔离 HTTP 黑盒（`:18204`）（已完成：37/37 PASS，0 缺陷，日志 0 堆栈/敏感泄露，端口已停、双租户已清）
- [x] **A8**（阶段 1b 并行｜依赖 A1｜难度 3｜5m｜`codex`）：正逆向状态机与尾差分摊边界对抗复验（已完成：Check 3 107/107 PASS；Check 1 FAIL 捕获缺陷 D4：`ReverseRefundAllocator` 每行补 1 分与 `CommissionReversalCalculator` 的 `min(delta, space)` 尾差算法不一致；Check 2 FAIL 独立复现并印证缺陷 D2：`ReverseOrderService.refundReverseOrder` 对已有 `PROCESSING` 逆向单缺少跨订单 `orderId` 归属校验）
- [x] **A9**（阶段 1b 并行｜依赖 A1｜难度 3｜5m｜`codex`）：Outbox 落库（`TD-001`）与 ShedLock 跨租户结算复验（已完成：15/15 PASS，0 缺陷）
- [x] **A10**（阶段 2｜依赖 A2–A9｜难度 1｜4m｜`codex`）：验收汇总判定与 `QUALITY_SCORE.md` 登记（已完成：汇总 A1–A9 实测结果，整体判定 Failing，D1–D4 已登记到 `docs/QUALITY_SCORE.md`）
- [x] **R1**（阶段 3｜依赖 D1–D4 修复基线｜`codex`）：重新打包可执行 JAR 并复跑 `make verify-integration`（已完成：62M 可执行 JAR `/tmp/dms-app-retest.jar` JarLauncher verified；`make verify-integration` 17/17 PASS：Order 5/5、Distributor 7/7、Iam 2/2、MysqlRuntime 3/3）
- [x] **R2**（阶段 3｜复测 A3 的 D1 & D2｜`codex`）：源码静态合规与分页/归属守卫复验（已完成，7/7 PASS：`dms-order` 内 `.last(` 命中 0 处；`Page<T>` 参数化分页且 `PaginationInnerInterceptor` 注册在 `TenantLineInnerInterceptor` 之后；`ReverseOrderService` 全部 3 个方法强制跨订单 `orderId` 归属校验并抛出 `42207`；`SourceArchitectureGuardTest` + `MyBatisPlusConfigTest` 13/13 PASS）
- [x] **R3**（阶段 3｜复测 A4 的 D1 & D3｜`codex`）：租户端正向订单真实 MySQL HTTP 黑盒（`:18211`）（已完成，32/32 PASS：`Page<T>` 分页 `pageNo=1&pageSize=1` 与 `pageNo=2&pageSize=1` 返回不同订单；全部 29 项读/筛选/详情/404 断言 PASS；3 个写端点 `POST/PUT/DELETE /api/tenant/v1/orders` 返回 HTTP 405（`code=40500`）且 `traceId` 非空，`/tmp/dms-r3.log` 中 0 ERROR/堆栈；端口已停止、测试租户已清理）
- [x] **R4**（阶段 3｜复测 A8 的 D2 & D4｜`codex`）：尾差分摊对齐与跨订单归属守卫复验（已完成，PASS：`ReverseRefundAllocator` 与 `dms-commission` `CommissionReversalCalculator` 100% 一致，`(100,100,100)/T=2 -> {item1:2}` + 后续 98 分 item 明细退款对齐，`(5000,3000,2000)/T=3333 -> (1668,999,666)` 对齐；D2 跨订单 `PROCESSING` 守卫零 DB 写入并抛 `42207`；`mvn -pl dms-order test` 110/110 PASS）
- [x] **R5**（阶段 3｜文档收口与归档｜`codex`）：汇总 R1–R4 全绿结果、`QUALITY_SCORE.md` 升级 Passing、验收计划归档到 `docs/exec-plans/completed/`、清理 `/tmp/dms-app-retest.jar`（已完成，未修改源码/测试/DDL）

## 子任务断点记录区（如遇超时熔断时由子任务或协调者登记）

> 暂无超时中断记录。

## 验证

- 命令或检查：A1–A9 各自实测命令、HTTP 断言计数与 DB 校验结果。
- 预期结果：0 产品缺陷，全部实测断言 100% 通过。

## 风险与回退

- 若并行 HTTP 验收发现真实产品缺陷，记录详细复现路径与日志证据，不强行标记通过。

## 结果（完成时填写）

- 实际结果：**全部通过（PASS，0 遗留缺陷）**。A1–A10 独立验收捕获 D1–D4 -> Claude 修复并补充回归测试 -> Codex R1–R5 独立定向复测全绿，`dms-order` 判定 **Passing**。
  - Claude 修复基线：`make verify`（JDK 21）exit 0，**680/680** 后端测试（`dms-common` 38 + `dms-tenant-iam` 146 + `dms-distributor` 109 + `dms-order` 110 + `dms-commission` 98 + `dms-app` 179），双端前端构建通过，26 表 0 drift；`make verify-integration`（JDK 21）exit 0，**17/17** 集成测试。
  - R1（PASS）：重新打包 62M 可执行 JAR（`/tmp/dms-app-retest.jar`，JarLauncher verified）+ `make verify-integration` 17/17 PASS。
  - R2（PASS，7/7）：`.last(` 0 处命中、`Page<T>` 参数化分页 + 拦截器顺序正确、`ReverseOrderService` 3 个方法跨订单 `orderId` 归属守卫抛 `42207`、`SourceArchitectureGuardTest` + `MyBatisPlusConfigTest` 13/13 PASS。
  - R3（PASS，32/32，`:18211`）：真实 MySQL `Page<T>` 分页（两页返回不同订单）+ 29 项读/筛选/详情/404 断言 PASS + 3 个写端点返回 HTTP 405（`code=40500`）且 `traceId` 非空、日志 0 ERROR/堆栈；端口与测试租户已清理。
  - R4（PASS）：`ReverseRefundAllocator` 尾差分摊与 `CommissionReversalCalculator` 100% 一致；D2 跨订单 `PROCESSING` 守卫零 DB 写入并抛 `42207`；`mvn -pl dms-order test` 110/110 PASS。
  - R5（PASS）：文档升级与归档完成，未修改源码/测试/DDL，`/tmp/dms-app-retest.jar` 已清理。
  - 独立 HTTP 黑盒累计：**132/132 PASS**（R3 32/32 + A5 25/25 + A6 38/38 + A7 37/37），**0 遗留缺陷**。
  - A1–A10 初始独立验收（缺陷发现阶段）汇总：
  - A1 PASS：MySQL 8.0.46 healthy、Redis 7.4.12 PONG、26 张 InnoDB 表、`make generate-db-schema` 0 drift（`sha256=5851481467b5c4f2e2334dbb19ad7870cac12e7ef34376106a257645374a3340`）、62M 可执行 JAR 构建并 smoke 测试 UP（注：`dms-app/pom.xml` 缺少 `spring-boot:repackage` execution binding）。
  - A2 PASS：`make verify-integration` 17/17 PASS（13.67s，0 failures/errors/flakes：Order 5/5 + Distributor 7/7 + Iam 2/2 + MysqlRuntime 3/3）。
  - A3 FAIL（6/7）：发现 D1、D2。
  - A4 FAIL（29/32，`:18201`）：29 项读/列表/筛选/分页/详情/404 断言全 PASS；3 项写端点断言 FAIL -> D3。
  - A5 PASS（25/25，`:18202`）：逆向单列表/筛选/分页与低权限 RBAC（`order:read` -> 40300）25/25 PASS，0 缺陷。
  - A6 PASS（38/38，`:18203`）：分销商端列表/详情、`buyerExternalId`/`attributionSnapshot` 零泄露、归属隔离 40400、冻结即时踢出 40100，38/38 PASS，0 缺陷。
  - A7 PASS（37/37，`:18204`）：伪造 `X-Tenant-Id` 0 串租、跨通道 403、未登录 401、租户 `SUSPENDED` 即时 40302 与恢复 200、日志 0 堆栈/敏感泄露，37/37 PASS，0 缺陷。
  - A8 FAIL（Check 3 107/107 PASS，Check 1/2 FAIL）：发现 D4，并独立复现 D2。
  - A9 PASS（15/15）：`MyBatisOutboxEventPublisher`（`TD-001`）、自包含 Order Outbox payload、`OrderSettlementScheduler` 的 ShedLock / `REQUIRES_NEW` / `TenantContext` 审计 15/15 PASS，0 缺陷。
  - HTTP 黑盒合计：129/132 PASS（A4 29/32 + A5 25/25 + A6 38/38 + A7 37/37），0 读/RBAC/脱敏/安全缺陷，3 项失败全部来自 D3。
- 真实缺陷清单（D1–D4）：
  - D1：`dms-order/src/main/java/com/ld/dms/order/application/query/TenantOrderQueryService.java:72,132` 与 `DistributorOrderQueryService.java:61` 共 3 处 `QueryWrapper.last("LIMIT " + offset + ", " + pageSize)` 字符串拼接（违反“严禁拼接 SQL”红线）。
  - D2：`dms-order/src/main/java/com/ld/dms/order/application/command/ReverseOrderService.java:150-161` 的 `refundReverseOrder` 在已有逆向单为 `PROCESSING` 时缺少跨订单 `existing.orderId` 归属校验。
  - D3：`dms-app/src/main/java/com/ld/dms/app/web/GlobalExceptionHandler.java` 未处理 `HttpRequestMethodNotSupportedException`，导致只读订单端点 `POST/PUT/DELETE` 返回 HTTP 500（`code=50000`）而非 405。
  - D4：`dms-order/src/main/java/com/ld/dms/order/domain/ReverseRefundAllocator.java:82-89` 每行补 1 分，与 `dms-commission/src/main/java/com/ld/dms/commission/domain/CommissionReversalCalculator.java:141-145` 的 `min(delta, space)` 尾差算法不一致，整单转明细混合退款在 `delta >= 2` 时出现 1 分漂移。
- 验证证据：A1–A9 各自实测命令、HTTP 断言计数、DB 校验与日志审计结果；汇总登记见 `docs/QUALITY_SCORE.md` 顶部 2026-12-28 `dms-order Codex A1–A10 独立集成验收` 记录。
- 与计划的偏差：初始独立验收发现 4 处真实缺陷（D1–D4），整体判定 Failing；经 Claude 修复并补充回归测试、Codex R1–R5 独立定向复测全绿后，最终判定 Passing，计划归档到 `docs/exec-plans/completed/`。
- 遗留技术债 / 后续动作：
  - D1（参数化分页 + 拦截器顺序）、D2（`PROCESSING` 分支补 `orderId` 归属校验）、D3（`GlobalExceptionHandler` 处理 `HttpRequestMethodNotSupportedException` 返回 405）、D4（统一 `ReverseRefundAllocator` 与 `CommissionReversalCalculator` 尾差分配算法）均已在修复后经 R1–R4 复测关闭。
  - `dms-app/pom.xml` 缺少 `spring-boot:repackage` execution binding 需补绑定，确保可执行 JAR 可复现。
