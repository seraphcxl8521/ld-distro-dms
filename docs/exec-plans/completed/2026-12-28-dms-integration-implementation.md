# dms-integration 外部集成防腐层实现与 Orca 编排计划

- 状态：Completed
- 负责人：Orca Coordinator (`antigravity`) + 委派子智能体 (`claude` / `pi`)
- 开始日期：2026-12-28
- 关联规格/设计/Issue：[011-integration-acl-callback-and-payout-spi.md](../../design-docs/011-integration-acl-callback-and-payout-spi.md)、[006-api-contract-and-auth.md](../../design-docs/006-api-contract-and-auth.md)、[core-business-flows.md](../../product-specs/core-business-flows.md)

## 目标

按 `011` 设计决策完成 `dms-integration` 模块与 `dms-app` 开放回调/租户渠道治理装配，打通外部商城正逆向订单回调至 `dms-order` 的安全验签、防重放与幂等链路，落地租户渠道密钥治理与只读回调日志查询，并固化出站打款三态 SPI 及非生产模拟适配器。

## 背景与约束

- 模块单向依赖：`dms-integration` 仅依赖 `dms-common`、`dms-tenant-iam`、`dms-order`。
- 安全红线：渠道密钥 AES-256-GCM 加密存储、开放回调先验签后写 Redis Nonce（Fail-Closed）、请求体上限 1 MB、出站打款严禁包裹 `@Transactional`、`SimulatedPayoutChannelAdapter` 强制 `@Profile("!prod")`。
- 编排与巡检约束：按难度委派（3 分 → `claude`，1–2 分 → `pi`），每 5 分钟巡检进度；单任务运行接近 30 分钟触发熔断，先要求记录已完成工作至 `docs/exec-plans/active/handoff-<task-id>.md` 再停止拆细。

## 范围与非目标

- **范围**：Stage 0（Schema 唯一约束、依赖、实体/Mapper）→ Stage 1（验签脱敏、Body 缓存/Nonce、渠道管理、回调独立事务状态机、7 命令路由、打款 SPI）→ Stage 2（`OpenCallbackAuthFilter`、7 开放端点、租户管理控制器）→ Stage 3（MySQL+Redis 端到端集成测试与全量验证归档）。
- **非目标**：本次不接入真实第三方微信/支付宝/银行卡打款 HTTP 网关，不提供租户后台回调一键重放功能。

## 步骤

### Stage 0：公共地基
- [x] **T0.1**（`pi`，1 分，4m）：`V1__init_schema.sql` 增补 `uk_channel_app_key(channel_type, app_key, delete_token)` + `make generate-db-schema` + `dms-integration/pom.xml` 依赖调整 + `SchemaGateTest`
- [x] **T0.2**（`pi`，2 分，5m）：`dms-integration` 领域枚举、Entity、Mapper、`OpenCallbackContext` 与架构守卫检查

### Stage 1：核心领域与应用服务（并行）
- [x] **T1.1**（`claude`，3 分，5m）：`OpenSignatureVerifier` + `CallbackPayloadSanitizer` + 单测
- [x] **T1.2**（`claude`，3 分，5m）：`CachedBodyHttpServletRequest`（1 MB）+ `OpenNonceReplayGuard`（600s Fail-Closed）+ 单测
- [x] **T1.3**（`claude`，3 分，6m）：`ChannelConfigService`（`MALL_WEBHOOK` 生成/一次性回显/立即轮换 + `PAYOUT_*` 密文管理 + 审计）+ 单测
- [x] **T1.4**（`claude`，3 分，6m）：`CallbackLogTransactionService`（`REQUIRES_NEW` 占位/409/FAILED 重跑/摘要回放/只读分页）+ 单测
- [x] **T1.5**（`claude`，3 分，6m）：`OpenOrderCallbackService`（7 命令路由 + `channelCode` 强制绑定 + 异常透传）+ 单测（依赖 T1.1, T1.4）
- [x] **T1.6**（`pi`，2 分，5m）：`PayoutGatewayFacade` / `PayoutChannelAdapter` / `PayoutGatewayService` / `@Profile("!prod") SimulatedPayoutChannelAdapter` + 单测

### Stage 2：Web 接入层装配（并行）
- [x] **T2.1**（`claude`，3 分，6m）：`OpenCallbackAuthFilter` + `OpenWebFilterConfig` + 单元测试
- [x] **T2.2**（`pi`，2 分，5m）：`OpenOrderCallbackController`（7 端点强类型 DTO）+ MockMvc 切片测试
- [x] **T2.3**（`pi`，2 分，6m）：`TenantIntegrationChannelController` + `TenantIntegrationCallbackController` + MockMvc 切片测试

### Stage 3：真实环境集成测试与收口验证
- [x] **T3.1**（`claude`，3 分，6m）：`IntegrationMysqlRedisIntegrationTest` 端到端集成测试
- [x] **T3.2**（`pi`，1 分，5m）：全量 `make verify` + `make verify-integration` 验证与文档同步归档

## 验证

- 命令或检查：`make generate-db-schema`、`make verify`、`make verify-integration`
- 预期结果：全部后端单测、集成测试、双端前端构建、Schema 门禁与架构守卫测试 100% 通过。

## 风险与回退

- 并行阶段使用独立子 worktree（`--worktree new-child`）隔离 Maven `target/` 与文件改动，阶段末统一合并并编译验证；若出现冲突由协调器回退子分支重做。

## 结果（完成时填写）

- 实际结果：已完成 `dms-integration` 外部集成防腐层（开放回调验签防重放与幂等管道、渠道配置与密钥生命周期治理、回调日志只读查询、出站打款三态 SPI 及非生产 `SimulatedPayoutChannelAdapter`）与 `dms-app` 开放回调/租户渠道治理装配，并通过全量自动化门禁与真实 MySQL/Redis 集成测试。
- 验证证据（2026-12-28 原集成分支时点，rebase 前；JDK 21，本地真实 MySQL 8.0.46 + Redis 7）：
  - `make generate-db-schema` -> 26 tables（sha256=`89829a3fed1ae4a3d677f7f5a59e000a09d895831f352afae0249f79d947bf01`），`docs/generated/db-schema.md` 无漂移。
  - `JAVA_HOME=/opt/homebrew/opt/openjdk@21 PATH="/opt/homebrew/opt/openjdk@21/bin:$PATH" make verify` -> exit code 0；后端共 **797/797** 通过（`dms-common` 38 + `dms-tenant-iam` 146 + `dms-distributor` 109 + `dms-order` 110 + `dms-commission` 98 + `dms-integration` 73 + `dms-app` 223，0 failures/errors/skipped；`dms-settlement` 尚无测试）；`verify-frontend` 双端（`frontend-admin` vue-tsc + vite build；`frontend-mobile` type-check + build:h5 + build:mp-weixin）全部通过。
  - `set -a && . ./.env && set +a && JAVA_HOME=/opt/homebrew/opt/openjdk@21 PATH="/opt/homebrew/opt/openjdk@21/bin:$PATH" make verify-integration` -> exit code 0；**22/22** 通过（`OrderMysqlRedisIntegrationTest` 5/5 + `IamMysqlRedisIntegrationTest` 2/2 + `DistributorMysqlRedisIntegrationTest` 7/7 + `MysqlRuntimeIntegrationTest` 3/3 + `IntegrationMysqlRedisIntegrationTest` 5/5）。
  - 合并后基线（2026-12-28 rebase 到 `eb3542d` 后复核）：`make generate-db-schema` -> 26 tables（sha256=`2fd2c852098c3d3095d32a18e6e992bb2b8c1138d12e0bd9ea6391803221d404`），无漂移；`mvn test` -> **943/943** PASS（`dms-common` 38 + `dms-tenant-iam` 146 + `dms-distributor` 109 + `dms-order` 110 + `dms-commission` 98 + `dms-settlement` 107 + `dms-integration` 73 + `dms-app` 262）；`make verify-frontend` 通过；`make verify-integration` 合并后未在本轮复跑。
- 与计划的偏差：无范围性偏差；T3.2 首次执行 `make verify-integration` 时本地 Colima 未运行导致数据库连接被拒，启动 Colima 与 MySQL/Redis 容器后重跑一次通过；工作区临时复制主仓 `.env` 以满足 Makefile 检查，未修改任何源码或 DDL。
- 遗留技术债：无遗留模块缺口（`dms-settlement` 已在主线独立实现并通过验收，`dms-integration` 独立 HTTP 黑盒验收 260/260 PASS 见 acceptance 计划）；真实第三方微信/支付宝/银行卡打款网关尚未接入（当前仅非生产模拟适配器）；受控 CSV 导出与真实浏览器 E2E 仍为 `Not measured`。
