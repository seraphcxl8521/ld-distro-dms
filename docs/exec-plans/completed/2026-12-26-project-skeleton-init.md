# 项目工程骨架初始化（后端 8 模块、Flyway V1、自动化门禁与双端 Vue 3）

- 状态：Completed
- 负责人：Builder
- 开始日期：2026-12-26
- 关联规格/设计：
  - [ARCHITECTURE.md](../../../ARCHITECTURE.md)
  - [004-tech-stack-and-infrastructure.md](../../design-docs/004-tech-stack-and-infrastructure.md)
  - [005-database-schema-design.md](../../design-docs/005-database-schema-design.md)
  - [docs/FRONTEND.md](../../FRONTEND.md)
  - [docs/SECURITY.md](../../SECURITY.md)
  - [docs/RELIABILITY.md](../../RELIABILITY.md)

## 目标

1. 初始化 Maven 8 模块后端骨架（Java 21 + Spring Boot 3.4 + MyBatis-Plus 3.5 + Flyway + Sa-Token + Redis/Redisson + ShedLock + SpringDoc OpenAPI 3），保证模块单向依赖、无循环依赖。
2. 按 `005-database-schema-design.md` 落地单一 `V1__init_schema.sql`（25 张核心表）及物理隔离的 `db/demo/demo_seed.sql`。
3. 提供确定性的 Schema 快照生成脚本与自动化门禁（Schema 门禁测试、源码静态架构守卫测试）。
4. 提供根目录 `Makefile`、`.env.example`、`.gitignore` 补齐，并实际运行 `make generate-db-schema` 生成首次快照。
5. 初始化 `frontend-admin` 与 `frontend-mobile` 双端 Vue 3 工程，支持依赖安装与构建。
6. 将实测验证命令与结果登记到 `docs/QUALITY_SCORE.md` 与本计划。

## 背景与约束

- 项目当前处于未上线阶段，V1 可压平为单一迁移脚本；一旦发布生产禁止修改已发布迁移。
- 数据库硬约束：MySQL 8.0 InnoDB、`utf8mb4` / `utf8mb4_0900_ai_ci`，0 物理外键、0 自增主键，全表（除 `shedlock`）非空 `created_at`/`updated_at`，全表/列中文注释，软删表统一 `deleted_at` + `delete_token` 且业务唯一索引含 `delete_token`。
- 严禁硬编码真实密钥，生产配置 Fail-Fast；`prod` Profile 严禁加载 `db/demo/`。
- 100% 参数化查询，禁止 `${...}` 非参数化插值，禁止跨模块直查他模块表/Mapper。
- 不修改 `docs/design-docs/001~005`、`core-business-flows.md`、`GLOSSARY.md`。

## 范围与非目标

- 范围：工程骨架、编译占位、Facade 接口、V1 迁移、演示种子、Schema 生成脚本、门禁测试、双端前端骨架、统一 Makefile、质量记录。
- 非目标：完整业务功能实现、真实支付渠道对接、生产部署脚本、前端业务页面细节。

## 步骤

- [x] 创建执行计划与仓库基础配置（`pom.xml`、`.env.example`、`.gitignore`、`Makefile`）
- [x] 编写 Flyway `V1__init_schema.sql`（25 表）与 `db/demo/demo_seed.sql`
- [x] 实现 `scripts/generate-db-schema.mjs` 并生成 `docs/generated/db-schema.md`
- [x] 搭建 8 个 Maven 模块骨架与 `dms-common` / `dms-app` 基础能力
- [x] 编写 Schema 门禁与静态架构守卫 JUnit 测试，并运行后端验证
- [x] 搭建 `frontend-admin`（按负责人指令采用 Ant Design Vue）与 `frontend-mobile` 并通过类型检查/构建
- [x] 更新 `docs/QUALITY_SCORE.md` 等权威文档并归档本计划

## 验证

- 命令或检查：
  - `make generate-db-schema`
  - `JAVA_HOME=/opt/homebrew/opt/openjdk@21 make verify-backend`
  - `make verify-frontend`
  - `git diff --check`
- 预期结果：
  - Schema 快照由脚本生成并与 V1 无漂移；
  - 后端 `mvn test` 全绿（含 Schema 门禁与架构守卫）；
  - 双端前端安装与构建通过；
  - 文档记录真实命令输出，未测项标 `Not measured`。

## 风险与回退

- 若 JDK 21 或网络不可用导致部分验证无法执行，则如实标记 `Not measured`，保留计划在 `active/`，不伪造通过。
- 数据库无法真实启动（本机 Docker daemon 不可用）时，Schema 门禁通过确定性 SQL 解析验证结构与快照一致性，真实 MySQL 迁移执行标记为未测。
- 所有新增文件均在初始化范围内，可通过 Git 还原。

## 结果（完成时填写）

- 实际结果：
  - 根目录 `pom.xml` 管理 8 个子模块（`dms-common`、`dms-tenant-iam`、`dms-distributor`、`dms-order`、`dms-commission`、`dms-settlement`、`dms-integration`、`dms-app`），采用 Spring Boot 3.4.13、MyBatis-Plus 3.5.14、Flyway 10.20.1、Sa-Token 1.44.0、Redisson 3.45.0、ShedLock 6.11.0、SpringDoc 2.8.17，单向依赖无循环。
  - `dms-common` 已落地 `Money`、`TenantContext`、`BaseEntity`、`ApiResponse`/`ErrorCode`、Outbox 事件基础结构与 `X-Trace-Id` 常量；`dms-app` 已落地启动类、三份配置、`TraceIdFilter`、健康探针、OpenAPI 配置、多租户拦截器与 ShedLock 配置。
  - 6 个业务模块落地 `api`/`domain`/`application`/`infrastructure` 包结构与 Facade 接口/枚举/占位；`dms-tenant-iam` 包名使用 `com.ld.dms.tenant`（目录名含连字符不能作 Java 包名）。
  - `dms-app/src/main/resources/db/migration/V1__init_schema.sql` 包含 25 张核心表（7 模块前缀 + `shedlock`），0 物理外键、0 自增主键、全表中文注释、非 `shedlock` 表均含非空 `created_at`/`updated_at` 与 `extra_json`，软删表唯一索引含 `delete_token`，PII/密钥列使用 `encrypted`/`masked`/`hash` 后缀；`db/demo/demo_seed.sql` 与 `db/migration/` 物理隔离。
  - `scripts/generate-db-schema.mjs` 确定性解析 V1 SQL 生成 `docs/generated/db-schema.md`（25 张表，sha256=`1f34ec4cd39027177a0fd57541bb6fb102d1b8a0acf19de87dd1ef11268242cf`）。
  - 自动化门禁：`SchemaGateTest`（10 项）与 `SourceArchitectureGuardTest`（4 项），以及 `MoneyTest`（2 项）、`TraceIdFilterTest`（2 项）、`ProductionSecurityValidatorTest`（4 项）。
  - 双端前端：`frontend-admin`（Vue 3 + Vite 7 + TS 5.9 + Pinia + Vue Router + Ant Design Vue + Axios）与 `frontend-mobile`（uni-app Vue 3 CLI + Vite 5 + Wot Design Uni + Pinia，含 H5/微信小程序 manifest 配置）。
  - 根目录 `Makefile` 提供 `generate-db-schema`、`verify-backend`、`verify-frontend`、`verify`、`demo-up`。
- 验证证据：
  - `make generate-db-schema`：`Generated docs/generated/db-schema.md with 25 tables (sha256=1f34ec4cd39027177a0fd57541bb6fb102d1b8a0acf19de87dd1ef11268242cf)`。
  - `JAVA_HOME=/opt/homebrew/opt/openjdk@21 make verify-backend`：`dms-common` Tests run 2 / 0 failures；`dms-app` Tests run 20 / 0 failures；8 模块 Reactor `BUILD SUCCESS`。
  - `make verify-frontend`：`frontend-admin` `vue-tsc --noEmit && vite build` 成功；`frontend-mobile` `uni build` H5 成功（仅 wot-design-uni Sass 弃用警告）。
  - 额外验证：`frontend-mobile` `pnpm type-check` 通过、`pnpm build:mp-weixin` 成功。
  - 本机环境：JDK 21.0.13.1（`/opt/homebrew/opt/openjdk@21`）、Maven 3.10.3、Node 24.16.0、pnpm 11.22.0。
- 与计划的偏差：
  - 负责人指令 `frontend-admin` 采用 `Ant Design Vue`（替代 `004` 原定的 `Element Plus`）；已同步 `ARCHITECTURE.md`、`docs/FRONTEND.md`、`docs/QUALITY_SCORE.md`，未修改 `docs/design-docs/004-tech-stack-and-infrastructure.md`，需后续单独同步该 ADR。
  - `V1__init_schema.sql` 除设计文档列出的字段外，为满足唯一键与索引补充了 `ord_distribution_order.order_no`、`ord_distribution_order.uk_tenant_order_no`、`ord_reverse_order.reverse_no`、`ord_reverse_order.uk_tenant_reverse_no`、`dst_distributor.distributor_no`、`dst_distributor.uk_tenant_distributor_no` 及 `stl_account` 四余额非负 `CHECK` 约束。
  - 因 pnpm 11 默认拦截依赖构建脚本，在两个前端工程新增 `pnpm-workspace.yaml`（`allowBuilds`）显式声明 `esbuild/core-js/vue-demi` 等；`@parcel/watcher` 设为 `false`。
- 遗留技术债：
  - 本机 Docker daemon（context `colima`）不可用，真实 MySQL 8.0 Flyway 迁移、Testcontainers 集成测试与 `make demo-up` 未实测（`Not measured`）。
  - 未实现四通道鉴权、PII AES-GCM 加解密、Outbox 投递调度与真实业务接口；`frontend-admin` 业务页面、`frontend-mobile` 小程序真机验证未测。
  - `docs/design-docs/004-tech-stack-and-infrastructure.md` 仍写 `Element Plus`，与负责人最新指令存在文档冲突，需负责人确认后修订（未擅自修改已确认 ADR）。
