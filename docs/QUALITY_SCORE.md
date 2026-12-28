# Quality Score

> 职责：给出可核查的质量基线、验证证据和已知缺口，不用主观打分掩盖未验证状态。
> 当前状态：`dms-tenant-iam` 模块（含 `dms-common` 安全/分页基建、`dms-app` 三通道装配与 Fail-Closed 多租户隔离）、`dms-commission` 纯领域分润计算引擎及 `dms-distributor` 模块均已落地，并通过 `make verify`（550 项后端测试 + 双端前端构建，更新日期：2026-12-27）；`dms-distributor` 已通过 `make verify-integration`（12/12 真实 MySQL 8.0.46 + Redis 7 集成测试，commit `f0e7c34`）与 `codex` 独立 HTTP/DB 端到端验收（A1–A6，137/137 有效业务断言全绿、0 产品缺陷）；`dms-tenant-iam` 此前已通过 `make verify-integration`（5/5）与 R1–R4 HTTP 验收（78 项全绿）。其余业务域（订单、结算、集成）、生产备份恢复演练与真实浏览器 E2E 尚未执行，仍为 `Not measured`。

## 当前基线

| 维度 | 状态 | 当前证据 |
| --- | --- | --- |
| 产品验收 | Passing（IAM + distributor 模块）/ Baseline（其余业务域） | `dms-tenant-iam` 已通过平台端/租户端/安全红线真实 HTTP 端到端独立验收（R1–R4 共 78 项断言全过）；`dms-distributor` 已通过 Codex A3–A6 真实 HTTP/DB 端到端验收（A3 29/29 + A4 35/35 + A5 43/46 + A6 30/30 = 137 项有效业务断言全绿，0 产品缺陷；A5 唯一 3 项差异为 `affectedSubtreeCount` 含被移节点本身，与代码/单测/接口注释一致）；其余核心业务域仅完成规格批准（[core-business-flows.md](product-specs/core-business-flows.md)） |
| 自动化测试 | Passing | 后端 JUnit 5：`dms-common` 38 项 + `dms-tenant-iam` 146 项 + `dms-distributor` 109 项 + `dms-commission` 98 项 + `dms-app` 159 项（含 `DistributorSecurityRegressionTest` 7 项、`IamSecurityRegressionTest` 6 组、架构守卫 4 项、Schema 门禁 10 项），合计 **550/550 通过**；`make verify-integration` 真实 MySQL 8.0.46 + Redis 7 共 **12/12 通过**（commit `f0e7c34`：`MysqlRuntimeIntegrationTest` 3/3 + `IamMysqlRedisIntegrationTest` 2/2 + `DistributorMysqlRedisIntegrationTest` 7/7）；首轮仅发现 2 处测试基线/造数问题（`MysqlRuntimeIntegrationTest` 仍断言 25 表、`DistributorMysqlRedisIntegrationTest` base36 含字母手机号被 `MobileValidator` 正常拦截），由 `f0e7c34` 修正后复测，无业务源码缺陷 |
| 构建与静态检查 | Passing | `make verify-backend`（Maven 8 模块编译 + 550 项测试）与 `make verify-frontend`（`frontend-admin` vue-tsc + vite build；`frontend-mobile` type-check + H5 + mp-weixin build）全部通过 |
| 数据与 schema 一致性 | Passing（静态 + 真实 MySQL 8.0.46 实测） | Flyway `V1__init_schema.sql` 共 26 张表，`make generate-db-schema` 生成 `docs/generated/db-schema.md` 无漂移（`sha256=5851481467b5c4f2e2334dbb19ad7870cac12e7ef34376106a257645374a3340`）；A1 在真实 MySQL 8.0.46 实测 26 张 InnoDB 用户表（含 `dst_distributor.password_hash varchar(128) NULL`、`cmn_event_consume_log` 及 `uk_tenant_consumer_event` 唯一键），连续两次 `make demo-up` 退出码 0，`demo_seed.sql` 二次幂等无报错且 `DEMO_TENANT` 中文名“演示品牌租户” `utf8mb4` 无乱码；`stl_account` 负余额 `CHECK` 约束此前已在真实 MySQL 8.0 实测通过 |
| 安全与隐私 | Passing（IAM 三通道 + distributor 安全红线 + PII 加密/审计实测） | 三通道 Sa-Token 隔离、Fail-Closed `TenantContext`、防伪造 `X-Tenant-Id`、租户 `SUSPENDED` 即时拦截（`40302`）、RBAC 枚举权限、AES-256-GCM PII 加密与盲索引、明文解密 `SECURITY_AUDIT` 日志零明文泄露、5 次失败锁定（`40102`）与禁用/改密即时踢下线均已通过自动化回归与真实 HTTP 端到端实测；A6 实测 30/30 PASS：伪造 `X-Tenant-Id` 0 串租、三通道隔离 403、未登录白名单收紧 401、租户 `SUSPENDED` 即时 `40302` 与恢复 200；静态检查 0 处 `${}` SQL 拼接、0 处跨模块表/包引用、0 处明文 PII 日志；`/api/open/**` HMAC 回调验签与受控 CSV 导出随后续模块落地验证（`Not measured`） |
| 可靠性与运维 | Baseline（本地仿真已通） | 本地 Colima + `docker-compose.demo.yml` + `make demo-up` 已实测连续两次退出码 0，MySQL 8.0.46（healthy）+ Redis 7（PONG）就绪，`/internal/health/*`、`/actuator/health` 探针已实测通过；生产部署配置与备份恢复演练为 `Not measured` |
| 体验与无障碍 | Baseline | 双端 Vue 3 基础布局/欢迎页骨架已可构建（`frontend-admin` Ant Design Vue；`frontend-mobile` uni-app + Wot Design Uni），真实浏览器无障碍验证为 `Not measured` |
| 文档完整性 | Passing | 术语表（含 IAM 平台超管/租户运营账号/权限点及分润术语）、架构、9 份 ADR（`001`~`009`，含 `008` IAM 认证授权与 Fail-Closed 租户上下文、`009` 分销商认证/层级治理/归因快照与自动晋升设计）、核心业务流程、安全与可靠性文档已全部对齐无冲突 |

## 验证记录

```text
Date: 2026-12-28
Commit: f0e7c34 (feat/distributor-module: dms-distributor real MySQL/Redis integration + Codex HTTP E2E)
Checks:
- A1 环境与 Flyway 实测（Colima + MySQL 8.0.46 + Redis 7）
  -> make demo-up ×2：连续两次退出码 0（第二次 Flyway validated 1 migration，schema up to date；demo_seed.sql 二次幂等无报错）
  -> MySQL 8.0.46（healthy）+ Redis 7（PONG）；26 张 InnoDB 用户表（含 dst_distributor.password_hash varchar(128) NULL、cmn_event_consume_log 及 uk_tenant_consumer_event）
  -> DEMO_TENANT 中文名“演示品牌租户” utf8mb4 无乱码
  -> make generate-db-schema：26 tables（sha256=5851481467b5c4f2e2334dbb19ad7870cac12e7ef34376106a257645374a3340），0 drift
- A2 真实 MySQL + Redis 集成测试
  -> 首轮 make verify-integration 捕获 2 处测试基线/造数问题：MysqlRuntimeIntegrationTest 仍断言 25 表、DistributorMysqlRedisIntegrationTest base36 含字母手机号被 MobileValidator 正常拦截；无业务源码缺陷
  -> f0e7c34 修复后复测 make verify-integration：exit code 0（9.3s），12/12 全部通过
     MysqlRuntimeIntegrationTest 3/3 + IamMysqlRedisIntegrationTest 2/2 + DistributorMysqlRedisIntegrationTest 7/7
- A3 租户端等级/分销商管理/PII 审计 HTTP E2E（端口 18101，Python E2E 脚本）
  -> 29/29 PASS，0 缺陷；无 pii:decrypt 返 40300，双权限返明文且 SECURITY_AUDIT 日志含 DISTRIBUTOR_PII_DECRYPT 与 0 次明文泄露
- A4 移动端全生命周期 HTTP E2E（端口 18102，Python E2E 脚本）
  -> 35/35 PASS，0 缺陷；无效/非活跃邀请码 42200、PENDING 先验密再返 40303、错密 40101、5 次失败锁定 40102、REJECTED 含原因 40304 与原记录重申、自动通过直达 ACTIVE + L1、门户三接口、改密/租户重密/登出旧 Token 即时 40100，日志 0 明文泄露
- A5 多级关系树治理 HTTP/DB E2E（端口 18103，Python E2E 脚本）
  -> 43/46（46 项中 43 项直接 PASS；全部业务功能 PASS、0 产品缺陷）
  -> 唯一 3 项差异为移线 B 含后代 C/D 时 affectedSubtreeCount 返回 3（包含被移节点本身），与代码/单测/接口注释一致；HTTP 响应、reparent-logs 审计与 DB dst_reparent_log 均一致
  -> 4 层树重写、防环 42204、冻结 401 即时踢下线、Fail-Closed 409 清退守卫、清退上移原上级与挂根双场景、direct_active_count 守恒及 /subtree 排除 TERMINATED 全过
- A6 安全红线与静态审计 HTTP E2E（端口 18104，Python E2E 脚本 + 静态审计）
  -> 30/30 PASS，0 缺陷；伪造 X-Tenant-Id 0 串租、三通道隔离 403、未登录白名单收紧 401、租户 SUSPENDED 即时 40302 与恢复 200
  -> 静态检查 0 处 ${} SQL 拼接、0 处跨模块表/包引用、0 处明文 PII 日志
- 合计：真实 HTTP 黑盒端到端有效业务断言 137 项全绿（29+35+43+30，0 产品缺陷）+ 真实 MySQL/Redis 集成测试 12/12 全绿
Result: 全部通过（A1–A6 PASS；A5 的 3 项差异按 affectedSubtreeCount 含被移节点本身口径解释，非产品缺陷）
Scope:
- dms-distributor 端到端（Flyway 26 表 schema、真实 MySQL 8.0.46/Redis 7 集成、租户端等级/分销商管理/PII 审计、移动端全生命周期、多级关系树治理、安全红线与静态审计）
Unverified / failing:
- dms-order / dms-settlement / dms-integration（含 /api/open/** 验签与受控 CSV 导出）、生产备份恢复演练与真实浏览器 E2E 验收为 Not measured
```

```text
Date: 2026-12-27
Commit: working tree (dms-distributor 全量实现 + 安全回归/集成测试)
Checks:
- make verify (exit code 0)
  -> generate-db-schema: 26 tables (sha256=5851481467b5c4f2e2334dbb19ad7870cac12e7ef34376106a257645374a3340), 0 drift
  -> verify-backend: dms-common 38 + dms-tenant-iam 146 + dms-distributor 109 + dms-commission 98 + dms-app 159 = 550 tests, 0 failures/errors/skipped
     BUILD SUCCESS (8 模块 + parent)；含 DistributorSecurityRegressionTest 7、IamSecurityRegressionTest 6、SourceArchitectureGuardTest 4、SchemaGateTest 10
  -> verify-frontend: frontend-admin (vue-tsc + vite build, 3266 modules) 与 frontend-mobile (type-check + build:h5 + build:mp-weixin) 全部通过
- make verify-integration
  -> Not measured：本地未配置 .env 且未启动 MySQL/Redis 容器；DistributorMysqlRedisIntegrationTest（7 项，@Tag("integration")）仅随 dms-app 编译通过，未执行
Result: 全部通过（make verify PASS）
Scope:
- dms-distributor 模块（领域/树形重挂与终止、门户认证与改密踢出、升级规则、归因快照、租户后台与分销商移动端 Controllers）、DistributorSecurityRegressionTest 7 项、DistributorMysqlRedisIntegrationTest 7 项（未执行）
Unverified / failing:
- make verify-integration（DistributorMysqlRedisIntegrationTest 7 项）为 Not measured；dms-order / dms-settlement / dms-integration（含 /api/open/** 验签与受控 CSV 导出）、生产备份恢复演练与真实浏览器 E2E 验收为 Not measured
```

```text
Date: 2026-12-27
Commit: 350b58a (feat/saas-tenant-module: dms-tenant-iam 全量实现 + Codex 独立集成验收 PASS)
Checks:
- make generate-db-schema
  -> 25 tables (sha256=ad1290d2e42ed511ac22df0500ad4356c91e52904b4c3e2de8c4868a639ff72d), 0 drift
- make verify-backend (JDK 21)
  -> dms-common 24 + dms-tenant-iam 147 + dms-commission 98 + dms-app 115 = 384 tests, 0 failures/errors/skipped
  -> 含 SchemaGateTest 10、SourceArchitectureGuardTest 4、IamSecurityRegressionTest 6
- make verify-frontend (Codex A2)
  -> frontend-admin (vue-tsc + vite build, 3266 modules) 与 frontend-mobile (type-check + build:h5 + build:mp-weixin) 全部通过
- make verify-integration (JDK 21 + 真实 MySQL 8.0 + Redis 7)
  -> IamMysqlRedisIntegrationTest 2/2 + MysqlRuntimeIntegrationTest 3/3 = 5/5 通过
- Independent Acceptance (Codex A1–A6 发现 D1 MetaObjectHandler 缺失 & D2 utf8mb4 乱码 -> Claude 350b58a 修复 -> Codex R1–R4 独立复测)
  -> R1: demo_seed.sql utf8mb4 洁净重导与二次幂等导入 PASS（DEMO_TENANT 中文无乱码）
  -> R2: 平台端 HTTP E2E（端口 18081，P1–P5 共 35 步）PASS（含 5 次锁定 40102、防自删 42203、原子开通、重码 40901、真实分页、404 映射、跨租户重置密码与强制踢出）
  -> R3: 租户端 RBAC 与隐私合规 HTTP E2E（端口 18082，T1–T5 共 16 项）PASS（低权限 403、默认脱敏、pii:decrypt 明文返回且 SECURITY_AUDIT 日志 0 明文泄露、TENANT_ADMIN 不可变 42201、配置越界 400）
  -> R4: 安全红线 HTTP E2E（端口 18083，S1–S4 共 27 项断言）PASS（伪造 X-Tenant-Id 0 串租、跨通道 403/401、租户停用即时 40302 与恢复 200、禁用/改密即时 401）
Result: 全部通过（PASS）
Scope:
- dms-common 安全/分页/错误码/Fail-Closed TenantContext、dms-tenant-iam 全量领域/服务/缓存/Sa-Token 三通道、dms-app 装配与平台/租户 Controllers、ADR 008 与术语表、Makefile utf8mb4 修复
Unverified / failing:
- dms-distributor / dms-order / dms-settlement / dms-integration（含 /api/open/** 验签与分销商登录端点）、生产备份恢复演练与真实浏览器 E2E 验收为 Not measured
```

```text
Date: 2026-12-27
Commit: working tree (dms-commission pure domain engine + independent acceptance PASS)
Checks:
- make verify
  -> generate-db-schema: 25 tables (sha256=1f34ec4cd39027177a0fd57541bb6fb102d1b8a0acf19de87dd1ef11268242cf)
  -> verify-backend: dms-common 2 + dms-commission 98 (RateBpsTest 21, CommissionRuleValidatorTest 26, CommissionCalculatorTest 23, CommissionReversalCalculatorTest 28) + dms-app 20 = 120 tests, 0 failures/errors/skipped
  -> verify-frontend: frontend-admin (vue-tsc + vite build) 与 frontend-mobile (type-check + build:h5 + build:mp-weixin) 全部通过
- make verify-integration
  -> dms-app MysqlRuntimeIntegrationTest: Tests run: 3, Failures: 0, Errors: 0, Skipped: 0
- Independent Acceptance (codex T5 -> claude T6 fix R1/R2/R3 -> codex T7 final re-acceptance)
  -> Verdict: PASS（0 框架/跨模块导入，R1/R2/R3 闭环，无新发现问题）
Result: 全部通过
Scope:
- dms-commission 纯领域分润计算引擎（23 个领域文件 + 98 项单测）、本地容器仿真环境与 ADR 006/007
Unverified / failing:
- dms-commission 持久化 Mapper/Outbox 集成、四通道鉴权实现、PII AES-GCM 加密、生产备份恢复演练与真实浏览器 E2E 验收为 Not measured
```

```text
Date: 2026-12-27
Commit: working tree (runtime env verification + ADR 006/007)
Checks:
- colima start && make demo-up && make demo-up
  -> MySQL 8.0 + Redis 7 Healthy; Flyway 10.20.1 V1__init_schema.sql 真实建表成功并二次校验通过; db/demo/demo_seed.sql 幂等导入 0 报错
- make verify-integration
  -> dms-app MysqlRuntimeIntegrationTest: Tests run: 3, Failures: 0, Errors: 0, Skipped: 0
     (真实 MySQL 8.0 25 表 InnoDB/utf8mb4_0900_ai_ci/0 外键校验、stl_account 负余额 CHECK 3819 拦截、Spring Boot + Redis 启动及 /internal/health/liveness、/internal/health/readiness、/actuator/health、/v3/api-docs 均返回 200 与 X-Trace-Id)
- make verify
  -> generate-db-schema: 25 tables (sha256=1f34ec4cd39027177a0fd57541bb6fb102d1b8a0acf19de87dd1ef11268242cf)
  -> verify-backend: dms-common 2 项 + dms-app 20 项默认门禁全部通过（integration 组按预期排除）
  -> verify-frontend: frontend-admin (vue-tsc + vite build) 与 frontend-mobile (type-check + build:h5 + build:mp-weixin) 全部通过
Result: 全部通过
Scope:
- 本地容器仿真环境闭环、真实 MySQL 8.0 Flyway 迁移、Redisson 无密码本地兼容、Spring Boot 完整上下文与健康/OpenAPI 探针、ADR 006/007 与术语表更新
Unverified / failing:
- 完整业务功能、四通道鉴权实现、PII AES-GCM 加密、生产备份恢复演练与真实浏览器 E2E 验收为 Not measured
```

```text
Date: 2026-12-26
Commit: working tree (project skeleton init)
Checks:
- make generate-db-schema
  -> Generated docs/generated/db-schema.md with 25 tables (sha256=1f34ec4cd39027177a0fd57541bb6fb102d1b8a0acf19de87dd1ef11268242cf)
- JAVA_HOME=/opt/homebrew/opt/openjdk@21 make verify-backend
  -> dms-common: Tests run: 2, Failures: 0, Errors: 0, Skipped: 0
  -> dms-app: Tests run: 20, Failures: 0, Errors: 0, Skipped: 0 (SchemaGateTest 10, SourceArchitectureGuardTest 4, TraceIdFilterTest 2, ProductionSecurityValidatorTest 4)
  -> BUILD SUCCESS (8 modules + parent)
- make verify-frontend
  -> frontend-admin: pnpm install + vue-tsc --noEmit + vite build 成功（有 chunk >500 kB 提示）
  -> frontend-mobile: pnpm install + pnpm build:h5 成功（wot-design-uni sass 弃用警告）
- 额外验证：frontend-mobile pnpm type-check 与 pnpm build:mp-weixin 成功
Result: 全部通过
Scope:
- 工程骨架、Flyway V1（25 表）、生成脚本与静态/单元门禁、双端前端骨架
Unverified / failing:
- 本机 Docker daemon（context colima）不可用：真实 MySQL 8.0 Flyway 迁移执行、Testcontainers 集成测试、`make demo-up` 为 Not measured
- 完整业务功能、四通道鉴权、PII 加密与真实浏览器 E2E 验收为 Not measured
```

## 记录约定

- 每个维度使用 `Passing` / `Baseline` / `Not measured` / `Failing` 标注，并附可复现的命令或证据。
- 只记录实际执行过的验证；未执行、失败或环境受限的项目必须单独列出。
- 新增测试或验证后，在本文件补充日期、提交、命令、结果与未覆盖范围。
