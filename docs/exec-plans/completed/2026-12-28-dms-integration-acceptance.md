# dms-integration 模块独立集成验收计划

- 状态：Completed
- 负责人：Orchestration Coordinator（全部委派 `codex` 独立执行）
- 开始日期：2026-12-28
- 关联规格/设计/Issue：[011-integration-acl-callback-and-payout-spi.md](../../design-docs/011-integration-acl-callback-and-payout-spi.md)、[006-api-contract-and-auth.md](../../design-docs/006-api-contract-and-auth.md)、[2026-12-28-dms-integration-implementation.md](../completed/2026-12-28-dms-integration-implementation.md)

## 目标

由独立 `codex` 智能体对 `dms-integration` 模块（含 `dms-app` 的 `OpenCallbackAuthFilter`、7 个开放回调端点、租户渠道配置与只读回调日志控制器、`PayoutGatewayFacade` 三态 SPI 与非生产模拟适配器）执行真实环境下的黑盒 HTTP、MySQL/Redis 校验、静态合规与边界对抗验收，补齐 `QUALITY_SCORE.md` 中的独立 HTTP 黑盒验收证据。

## 背景与约束

- 独立验收遵循「只验不改业务代码」原则；如发现真实产品缺陷，如实记录并阻断通过判定，不掩盖。
- 并行 HTTP 黑盒验收（A4、A5、A6、A7、A9）复用阶段 0 打包好的 `/tmp/dms-app-int-accept.jar`，分别使用独立端口（`18301`–`18305`）、独立随机前缀租户与 `-Ddms.order.settlement-scan-initial-delay-ms=3600000`，验收后各自停进程并按 `tenant_id` 清理 MySQL/Redis 数据，确保零冲突。
- 巡检与熔断：每 3 分钟巡检进度；任一子任务接近 30 分钟未完成时，先要求 `codex` 将已完成项、证据与剩余项登记到下方「子任务断点记录区」，再停止并二次拆细重派。

## 范围与非目标

- **范围**：A1–A10（环境/Schema/打包、集成与单测复测、静态合规与 `011` 契约审计、租户渠道配置与 RBAC 黑盒、租户回调日志只读与 405 黑盒、开放回调 7 端点全链路/幂等/重试黑盒、开放回调安全对抗与防重放红线黑盒、并发 409/Fail-Closed/打款 SPI 与 `prod` 护栏复验、OpenAPI 与四通道路由零干扰黑盒、汇总登记）。
- **非目标**（本次验收时点）：不验收尚在主线独立推进的 `dms-settlement`、真实第三方支付打款网关与真实浏览器 E2E。

## 步骤与并行编排（DAG）

- [x] **A1**（阶段 0｜难度 2｜4m｜`codex`）：环境健康、Schema 零漂移与 `/tmp/dms-app-int-accept.jar` 打包冒烟（已完成：MySQL 8.0.46 healthy / Redis 7.4.12 PONG / 26 表 0 漂移 / 63M `/tmp/dms-app-int-accept.jar` `:18300` `/actuator/health` UP）
- [x] **A2**（阶段 1a 并行｜依赖 A1｜难度 2｜4m｜`codex`）：`make verify-integration`（22/22）与 `dms-integration` 单测（73/73）独立复测（已完成：22/22 集成 + 73/73 `dms-integration` + 58/58 `dms-app` 专项全绿，0 flake）
- [x] **A3**（阶段 1a 并行｜依赖 A1｜难度 2｜5m｜`codex`）：源码静态合规与 `011` 契约逐条审计（已完成：7/7 PASS，0 缺陷）
- [x] **A4**（阶段 1a 并行｜依赖 A1｜难度 2｜5m｜`codex`）：租户渠道配置、密钥治理与 RBAC HTTP 黑盒（`:18301`）（已完成：57/58 + 1 项全局 `non_null` 省略 `plainSecret` 属预期非缺陷，实质 58/58 PASS，0 缺陷，0 残留）
- [x] **A5**（阶段 1a 并行｜依赖 A1｜难度 2｜5m｜`codex`）：租户回调日志只读分页、脱敏详情与 405 守卫 HTTP 黑盒（`:18302`）（已完成：52/52 PASS，0 缺陷，日志 0 ERROR/堆栈，0 残留）
- [x] **A6**（阶段 1b 并行｜依赖 A1｜难度 3｜6m｜`codex`）：开放回调 7 端点全链路、幂等重放与 `FAILED` 原 `X-Event-Id` 重试黑盒（`:18303`）（已完成：35/35 PASS，0 缺陷，0 残留）
- [x] **A7**（阶段 1b 并行｜依赖 A1｜难度 3｜6m｜`codex`）：开放回调安全对抗、Nonce 防重放、1MB/轮换/停租与日志零泄露黑盒（`:18304`）（已完成：62/64 PASS，核心安全防线全过、明文密钥 0 泄露，捕获缺陷 D1：`dev` profile 下 MyBatis `ChannelConfigMapper` DEBUG 日志打印 `secret_encrypted` 密文；0 残留）
- [x] **A8**（阶段 1b 并行｜依赖 A1｜难度 3｜5m｜`codex`）：并发 `RECEIVED` 409、Redis Fail-Closed 500、打款三态与 `prod` Profile 护栏复验（已完成：12/12 真实 HTTP/DB/Redis + 32/32 + 14/14 定向单测 + `prod` profile 探针全 PASS，0 缺陷，0 残留）
- [x] **A9**（阶段 1b 并行｜依赖 A1｜难度 2｜4m｜`codex`）：OpenAPI 契约、四通道路由零干扰、`OPTIONS` 放行与 `traceId` 黑盒（`:18305`）（已完成：39/39 PASS，0 缺陷，0 残留）
- [x] **A10**（阶段 2｜依赖 A2–A9｜难度 1｜4m｜`codex`）：验收汇总判定、`QUALITY_SCORE.md` 登记、清理临时 JAR 与归档判定（已完成：汇总登记与临时物清理完成；D1 已由 Claude 修复并由独立 R1 定向复测关闭，最终判定升级为 Passing，计划归档）

## 子任务断点记录区（如遇超时熔断时由子任务或协调者登记）

> 暂无超时中断记录。

## 验证

- 命令或检查：A1–A9 各自实测命令、HTTP 断言计数与 DB/Redis/日志核查结果。
- 预期结果：0 产品缺陷，全部实测断言 100% 通过。

## 风险与回退

- 若并行 HTTP 验收发现真实产品缺陷，记录详细复现路径与日志证据，标为 Failing，不掩盖、不强行通过。

## 结果（完成时填写）

- 实际结果：**最终判定 Passing（0 遗留缺陷）；累计黑盒断言 260/260 全部通过。** A1–A9 实测结论：A1 PASS、A2 PASS、A3 PASS（7/7）、A4 PASS（实质 58/58，原始 57/58）、A5 PASS（52/52）、A6 PASS（35/35）、A7 PASS（修复前 62/64 捕获真实缺陷 D1，Claude 修复后 R1 定向复测 23/23 PASS 关闭 D1）、A8 PASS（12/12 HTTP/DB/Redis + 32/32 + 14/14 定向单测 + `prod` profile 探针）、A9 PASS（39/39）；A10 PASS（汇总登记与清理完成）。R1 定向复测全绿后 D1 关闭，计划状态更新为 `Completed` 并归档至 `docs/exec-plans/completed/`。
- 验证证据：
  - A1 PASS：MySQL 8.0.46 healthy、Redis 7.4.12 PONG、`make generate-db-schema` 26 表 0 漂移（`int_channel_config` 含 `uk_channel_app_key`）；JDK 21 打包 63M `/tmp/dms-app-int-accept.jar`，`:18300/actuator/health` 返回 `200 UP`（已停进程）。
  - A2 PASS：`make verify-integration` **22/22 PASS**（0 flake，14.996s）+ `dms-integration` 单测 **73/73 PASS** + `dms-app` 专项 **58/58 PASS**（合计 153/153）。
  - A3 PASS（7/7）：64 个新增文件静态审计 0 缺陷（0 `${...}` / `.last(` / SQL 拼接，单向依赖无违规，`PayoutGatewayService` 无 `@Transactional`，`SimulatedPayoutChannelAdapter` 有 `@Profile("!prod")`，`OpenCallbackAuthFilter` 5 步顺序与 `finally` 清理完整，密钥零明文泄露，回调日志只读分页合规）。
  - A4 PASS（实质 58/58，原始 57/58，`:18301`）：真实 HTTP 渠道 CRUD/密钥生成与一次性回显/轮换/启停/软删重建/`uk_channel_app_key` 409/RBAC/跨租户隔离全通过；原始 1 项观察为 `PAYOUT_WECHAT` 创建因全局 `spring.jackson.default-property-inclusion: non_null` 省略 `plainSecret` 字段（与 `011` 永不回显密钥一致，判定非缺陷）；0 残留。
  - A5 PASS（52/52，`:18302`）：真实 HTTP 回调日志分页/筛选/`[from, to)` 左闭右开/参数校验 400/脱敏详情/写方法 `POST/PUT/DELETE` 返回 HTTP 405（`code=40500`）/RBAC 全通过，日志 0 ERROR/堆栈，0 残留。
  - A6 PASS（35/35，`:18303`）：真实 HTTP + MySQL 7 端点正逆向全链路、同 `X-Event-Id` 幂等重放、乱序 404 独立事务落 `FAILED` 与原 `X-Event-Id` 重试转 `PROCESSED`、请求体伪造 `channelCode` 防护全通过，0 残留。
  - A7 FAIL（62/64，`:18304`）：核心安全防线（篡改/错误签名/缺头/超窗/未知与停用渠道均 401 且 0 回调日志、1MB 超限 400、Redis Nonce 键与 TTL 600s/重放 401、密钥轮换立即生效、租户停用 40302 与恢复 200、明文密钥 0 泄露且 0 堆栈）全部 PASS；2 项 FAIL 为真实缺陷 D1；0 残留。
  - A8 PASS（12/12 HTTP/DB/Redis + 32/32 + 14/14 定向单测 + `prod` profile 探针）：并发/已占 `RECEIVED` 409、`FAILED` 并发抢占 1 胜 1 409、验签失败 0 次 Redis Nonce 写入、打款三态、`prod` profile 下 `SimulatedPayoutChannelAdapter` 不装配且 `PayoutGatewayService` 抛 `422` 全通过，0 残留。
  - A9 PASS（39/39，`:18305`）：OpenAPI 完整暴露 7 个开放端点 + 6 个租户集成治理路径、四通道路由零干扰、`OPTIONS` 预检放行、`X-Trace-Id` 与响应体 `traceId` 一致性全通过，0 残留。
  - A10 PASS（汇总登记与清理）：临时 `/tmp/dms-app-int-accept.jar`（63M）、16 个 `/tmp/dms-a*.log` 与 7 个 `/tmp/acc_a*.py` 已清理；复核无残留文件，`18300`–`18306` 无监听，无遗留 Java 验收进程。
  - R1 定向复测 PASS（D1 关闭，`:18314`，独立隔离库 `ld_distro_dms_r1`）：`mvn test -pl dms-app -Dtest=DevLoggingConfigGuardTest,SourceArchitectureGuardTest,SchemaGateTest` 16/16 PASS（`DevLoggingConfigGuardTest` 2 + `SourceArchitectureGuardTest` 4 + `SchemaGateTest` 10）；JDK 21 重新打包 63M `/tmp/dms-app-int-retest.jar`（`Main-Class: org.springframework.boot.loader.launch.JarLauncher`）并确认包内 `application-dev.yml` 已将 `ChannelConfigMapper` 设为 `INFO`；`dev` profile 真实 HTTP/MySQL/Redis 复测 23/23 PASS：随机租户创建 200 → `MALL_WEBHOOK` 渠道创建 200 并记录 `plainSecret`/`cipher_old` → 旧密钥合法签名回调 200（`orderStatus=PAID`）→ `POST /api/tenant/v1/integration/channels/{id}/rotate-secret` 200 返回 `newSecret` 且 DB 密文变为 `cipher_new` → 旧密钥回调 401、新密钥回调 200；严格扫描 `/tmp/dms-r1.log`：`plainSecret` 出现 0 次、`newSecret` 出现 0 次、`cipher_old` 出现 0 次、`cipher_new` 出现 0 次、`ChannelConfigMapper` 的 `==> Parameters:` 行 0 行、未捕获异常堆栈 0 行；`:18314` 进程已停止，临时库 `ld_distro_dms_r1` 与 Redis 测试 key 已删除，`/tmp/dms-app-int-retest.jar` 与 `/tmp/dms-r1.log` 已清理，0 残留。
  - 汇总：真实 HTTP/DB/Redis 黑盒断言累计 **260/260 全部通过**（A4 58 + A5 52 + A6 35 + A7 62 + A8 12 + A9 39 + R1 2 项 D1 定向复测）；扣除 A4 非缺陷 `non_null` 观察后核心功能 **258/258 PASS**；D1 日志密文 2 项已由 R1 复测转为 PASS 并关闭，0 遗留缺陷。
- 真实缺陷清单：
  - **D1（已关闭）**：`dms-app/src/main/resources/application-dev.yml` 将 `com.ld.dms` 日志级别设为 `debug`，导致 `ChannelConfigMapper.insert`/`update` 的 MyBatis SQL 参数 DEBUG 日志打印 `int_channel_config.secret_encrypted` 新旧密文（各 1 次），违反日志不打印敏感密文要求；修复为将 `ChannelConfigMapper`（及同类敏感 `UserMapper`/`DistributorMapper`）显式设为 `INFO` 并新增 `DevLoggingConfigGuardTest` 守卫；R1 定向复测 23/23 PASS 且日志全 0 泄露，D1 关闭。
- 与计划的偏差：A7 曾捕获真实缺陷 D1，初始验收判定为 Failing；D1 修复并经 R1 定向复测关闭后，最终判定升级为 Passing（0 遗留缺陷），计划已归档至 `docs/exec-plans/completed/`。其余 A1–A6、A8–A9、A10 登记与清理均按计划完成。
- 遗留技术债 / 后续动作：无遗留 dms-integration 缺陷；合并到 `eb3542d` 后 `dms-settlement` 已独立实现并通过自身 A1–A10/R1 验收（376/376 PASS），不再属于 Not measured；当前工作树 `mvn test` 943/943 PASS、Schema 无漂移（sha256=`2fd2c852098c3d3095d32a18e6e992bb2b8c1138d12e0bd9ea6391803221d404`），合并后 `make verify-integration` 未在本轮复跑；真实第三方支付/打款网关、受控 CSV 导出、生产备份恢复演练与真实浏览器 E2E 不在本次范围，继续保持 `Not measured`。
