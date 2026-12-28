# dms-settlement 模块独立集成验收计划

- 状态：Completed（D1 已修复，Codex R1 定向复测全绿，0 遗留缺陷，整体判定 Passing）
- 负责人：Orchestration Coordinator（全部委派 `codex` 独立执行）
- 开始日期：2026-12-28
- 关联规格/设计/Issue：[011-settlement-ledger-withdrawal-and-payout-flow.md](../../design-docs/011-settlement-ledger-withdrawal-and-payout-flow.md)、[006-api-contract-and-auth.md](../../design-docs/006-api-contract-and-auth.md)、[SECURITY.md](../../SECURITY.md)、[2026-12-28-dms-settlement-implementation.md](2026-12-28-dms-settlement-implementation.md)

## 目标

由独立 `codex` 智能体对 `dms-settlement` 模块（含 `dms-app` 的双端 Settlement Controller、默认打款通道配置、`DistributorWiringConfig` 清退守卫与 `PayoutQueryScheduler`）执行真实 MySQL/Redis 环境下的黑盒 HTTP、静态合规与并发/调度对抗验收，补齐 `QUALITY_SCORE.md` 中的独立 HTTP 黑盒验收证据。

## 背景与约束

- 独立验收严格遵循「**只验不改业务代码**」原则；若发现真实产品缺陷，附带复现证据如实记录并阻断通过判定，不掩盖。
- 并行 HTTP 黑盒验收（`A4`–`A8`）复用阶段 0 打包的可执行 JAR（`/tmp/dms-settlement-acceptance.jar`），分别使用独立端口（`18301`–`18305`）、独立随机前缀租户与关闭高频后台定时扫描（`-Ddms.order.settlement-scan-initial-delay-ms=3600000 -Ddms.settlement.payout-query-initial-delay-ms=3600000`），验收结束后各自停进程并按 `tenant_id` 清理测试数据。
- 巡检与熔断纪律：每 3 分钟巡检活跃子任务进度；若任一子任务接近 30 分钟仍未收敛，先要求 `codex` 将已完成项、已通过断言与剩余项记录到下方「子任务断点记录区」，再停止并二次拆细重派。

## 范围与非目标

- **范围**：`A1`–`A10`（环境/Schema/可执行 JAR 打包与冒烟、`make verify-integration` 复测、源码静态合规与 `011` 契约审计、双端 HTTP + DB 黑盒、PII 加密/脱敏/明文审计、安全红线与 RBAC 矩阵、资金边界/并发锁/ShedLock 查单对抗复验、汇总判定与 `QUALITY_SCORE.md` 登记）。
- **非目标**：不验收尚未实现的 `dms-integration`（`/api/open/**` 回调与真实三方渠道 SDK）、CSV 导出与真实浏览器 E2E。

## 步骤与并行编排（DAG）

- [x] **A1**（阶段 0｜难度 2｜5m｜`codex`）：环境、Schema 零漂移与 `/tmp/dms-settlement-acceptance.jar` 打包及 `/actuator/health` 冒烟（已完成：MySQL 8.0.46 / Redis 7.4.12 PONG / 26 表 0 漂移 / 65.6M 可执行 JAR；修复本地库 V1 checksum=175290441 后 `:18300` `/actuator/health` 返回 `UP` 并已释端口）
- [x] **A2**（阶段 1a 并行｜依赖 A1｜难度 2｜4m｜`codex`）：`make verify-integration`（25/25）与 `dms-settlement` 单测（105/105）基线复测（已完成，耗时 ~2m：`make verify-integration` 25/25 PASS，`dms-settlement` 105/105 PASS，0 flakes；D1 修复后最终 107/107，见 R1）
- [x] **A3**（阶段 1a 并行｜依赖 A1｜难度 2｜5m｜`codex`）：源码静态合规与 `011` 契约逐条审计（已完成，7/8 PASS，4 门禁测试 25/25 PASS；**捕获缺陷 D1**：`PayoutExecutionService.java:192-193,272,307` 直接透传三方异常 `ex.getMessage()` 到 WARN 日志与 `failMessage`，存在 PII 泄露风险）
- [x] **A4**（阶段 1a 并行｜依赖 A1｜难度 2｜5m｜`codex`）：租户端账户/流水/止付/人工核销/清退守卫 HTTP + DB 黑盒（`:18311`）（已完成，66/66 PASS，0 缺陷，进程已停、MySQL/Redis 零残留）
- [x] **A5**（阶段 1a 并行｜依赖 A1｜难度 3｜5m｜`codex`）：提现审批/打款三态重试（`attempt_no=2`）/驳回/终止状态机 HTTP + DB 黑盒（`:18312`）（已完成，79/79 PASS，0 缺陷，进程已停、MySQL/Redis 零残留）
- [x] **A6**（阶段 1b 并行｜依赖 A1｜难度 2｜5m｜`codex`）：分销商端自助/自动免审/单笔在途限制/默认 Fail-Closed HTTP + DB 黑盒（`:18313`）（已完成，67/67 PASS，0 缺陷，进程已停、MySQL/Redis 零残留）
- [x] **A7**（阶段 1b 并行｜依赖 A1｜难度 3｜5m｜`codex`）：收款 PII 加密落库/脱敏零泄露/`PII_DECRYPT` 权限与日志零明文审计（`:18314`）（已完成，104/104 PASS，0 缺陷，日志 5 条 `AUDIT payee_plaintext_viewed` 且 0 明文/Token 泄露，进程已停、零残留）
- [x] **A8**（阶段 1b 并行｜依赖 A1｜难度 3｜5m｜`codex`）：安全红线（伪造 `X-Tenant-Id`、跨通道越权、RBAC 权限矩阵、非法参数 400/404）（`:18315`）（已完成，60/60 PASS，0 缺陷，进程已停、MySQL/Redis 零残留）
- [x] **A9**（阶段 1b 并行｜依赖 A1｜难度 3｜5m｜`codex`）：资金边界对抗复验（已结算冲正严禁跨桶扣冻结、四桶守恒、Redisson 并发锁 409、ShedLock 查单与 24h 退避）（已完成，4/4 维度 PASS：26 单测 + 5 调度单测 + 8 集成测试全绿，0 阻断缺陷）
- [x] **A10**（阶段 2｜依赖 A2–A9｜难度 1｜4m｜`codex`）：汇总判定（`Passing`/`Failing`）、清理 `/tmp/dms-settlement-acceptance.jar` 并登记 `QUALITY_SCORE.md`（已完成：临时 JAR 已删除，端口 `18300`/`18311`–`18315` 均无监听；独立 HTTP 黑盒累计 376/376 PASS，0 假通过；因 A3 捕获真实 PII 安全缺陷 D1，整体判定 **Failing**，待修复 D1 并定向复测后升级 Passing）
- [x] **R1**（阶段 3｜依赖 D1 修复基线｜`codex`）：D1 源码与 PII 防泄露回归测试复审 + 独立复跑 `dms-settlement` 单测（107/107）、`dms-app` 4 门禁测试（25/25）、`make verify-integration`（25/25）与全量后端 `mvn test`（824/824）（已完成：D1 全文 0 处 `ex.getMessage()` 透传，三条异常路径回归测试覆盖，全部实测 100% PASS，0 遗留缺陷，整体升级 **Passing**）

## 子任务断点记录区（如遇超时熔断时由子任务或协调者登记）

（暂无）

## 验证

- 命令或检查：`A1`–`A9` 各自实测命令、HTTP 断言数、DB 核验与日志审计结果。
- 预期结果：0 产品缺陷，全部实测断言 100% 通过。

## 风险与回退

- 如独立验收捕获真实产品缺陷，保留复现路径与证据，判定 `Failing` 并登记，待修复后做定向复测。

## 结果（完成时填写）

- 实际结果：**Passing**（初始验收 A1–A10 捕获 D1，修复后 Codex R1 定向复测全绿：D1 源码与三条异常路径回归测试复审通过，107/107 单测、25/25 门禁测试、25/25 真实 MySQL/Redis 集成测试、824/824 后端全量测试 100% PASS；独立 HTTP 黑盒 376/376 PASS，0 遗留缺陷）
- 验证证据：
  - A1（PASS）：MySQL 8.0.46 / Redis 7.4.12 PONG / 26 张表 0 漂移 / 65.6M 可执行 JAR；本地测试库修复 V1 checksum=`175290441` 后 `:18300` `/actuator/health` 返回 `UP` 并释端口。
  - A2（PASS）：`make verify-integration` 25/25 PASS（0 flakes），`dms-settlement` 单测基线 105/105 PASS（D1 修复后最终 107/107，见 R1）。
  - A3（初始 FAIL，7/8 PASS，4 门禁测试 25/25 PASS）：捕获 1 处真实安全缺陷 **D1**（已由 R1 复测关闭，见下）。
  - A4（PASS，`:18311`）：租户端账户/流水/止付/人工核销/清退守卫 HTTP + DB 黑盒 66/66 PASS，0 缺陷，进程已停、零残留。
  - A5（PASS，`:18312`）：提现审批/打款三态重试（`attempt_no=2`）/驳回/终止状态机 HTTP + DB 黑盒 79/79 PASS，0 缺陷，进程已停、零残留。
  - A6（PASS，`:18313`）：分销商端/自动免审/单笔在途/默认 Fail-Closed HTTP + DB 黑盒 67/67 PASS，0 缺陷，进程已停、零残留。
  - A7（PASS，`:18314`）：三渠道 PII 加密/脱敏/`PII_DECRYPT` 权限与日志审计 HTTP + DB 黑盒 104/104 PASS，0 缺陷（日志 5 条 `AUDIT payee_plaintext_viewed`，0 明文/Token 泄露），进程已停、零残留。
  - A8（PASS，`:18315`）：跨租户隔离/伪造 `X-Tenant-Id`/跨通道/RBAC 矩阵/停用冻结/参数边界 HTTP 黑盒 60/60 PASS，0 缺陷，进程已停、零残留。
  - A9（PASS）：4/4 资金边界与并发/调度对抗维度全部 PASS（26 单测 + 5 调度单测 + 8 集成测试全绿，0 阻断缺陷）。
  - 独立 HTTP 黑盒累计：**376/376 PASS（0 FAIL）**（A4 66 + A5 79 + A6 67 + A7 104 + A8 60）。
  - A10（PASS）：`/tmp/dms-settlement-acceptance.jar` 已删除；端口 `18300`、`18311`、`18312`、`18313`、`18314`、`18315` `lsof -nP -iTCP:<port> -sTCP:LISTEN` 均无监听；未改动任何业务源码、测试或 DDL。
  - R1（PASS）：D1 源码复审 0 处 `ex.getMessage()`/`getLocalizedMessage()` 写入日志、入库 `failMessage` 或返回响应；`PayoutExecutionServiceTest` 13 项（含新增 PII 防泄露回归测试 2 项）覆盖 `submitPayout`、`queryPayout`、`reconcileSingleCandidate` 三条异常路径；`mvn -pl dms-settlement test` 107/107 PASS；`mvn -pl dms-app -Dtest=SourceArchitectureGuardTest,SchemaGateTest,PayoutChannelConfigTest,PayoutQuerySchedulerTest test` 25/25 PASS（`PayoutChannelConfigTest` 6 + `PayoutQuerySchedulerTest` 5 + `SourceArchitectureGuardTest` 4 + `SchemaGateTest` 10）；加载主仓库 `.env` 后 `make verify-integration` 25/25 PASS（`Order` 5 + `Distributor` 7 + `Iam` 2 + `MysqlRuntime` 3 + `SettlementLedger` 4 + `SettlementPayout` 4）；全量 `mvn test` 824/824 PASS（`dms-common` 38 + `dms-tenant-iam` 146 + `dms-distributor` 109 + `dms-order` 110 + `dms-commission` 98 + `dms-settlement` 107 + `dms-app` 216）；未修改任何业务源码、测试或 DDL，未在工作区残留 `.env`。
- 已关闭缺陷详情：
  - **D1（高危，PII 泄露｜已关闭）**：`dms-settlement/src/main/java/com/ld/dms/settlement/application/payout/PayoutExecutionService.java` 原 192–193、272、307 行将三方通道异常原始 `ex.getMessage()` 直接写入 WARN 日志与 `failMessage`。修复后原 192–193 行仅记录 `errorType=ex.getClass().getSimpleName()`，原 272、307 行改为固定安全文案 `"打款通道调用异常"` / `"打款查单调用异常"` 与 `CHANNEL_EXCEPTION`；全文 0 处 `ex.getMessage()`/`getLocalizedMessage()` 进入日志、落库字段或响应体，R1 复测通过。
- 与计划的偏差：无（初始验收 A1–A10 捕获 D1 判定 Failing；D1 修复后经 R1 定向复测全绿，整体升级 Passing 并归档到 `docs/exec-plans/completed/`）
- 遗留技术债：无 dms-settlement 遗留缺陷；`dms-integration`（`/api/open/**` 回调验签与真实三方渠道 SDK）、CSV 导出与真实浏览器 E2E 不在本次范围，仍为 `Not measured`
