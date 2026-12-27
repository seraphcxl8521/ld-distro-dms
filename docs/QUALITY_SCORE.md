# Quality Score

> 职责：给出可核查的质量基线、验证证据和已知缺口，不用主观打分掩盖未验证状态。
> 当前状态：`dms-tenant-iam` 模块（含 `dms-common` 安全/分页基建、`dms-app` 三通道装配与 Fail-Closed 多租户隔离）、`dms-commission` 纯领域分润计算引擎及 `dms-distributor` 模块均已落地，并通过 `make verify`（550 项后端测试 + 双端前端构建，更新日期：2026-12-27）；`dms-tenant-iam` 已通过 `make verify-integration`（5/5 真实 MySQL 8.0 + Redis 集成测试）与 `codex` 独立端到端 HTTP 验收（R1–R4 全绿）。其余业务域（订单、结算、集成）与生产备份恢复演练尚未执行，`dms-distributor` 的 `make verify-integration`（7 项 MySQL/Redis 集成测试）为 `Not measured`。

## 当前基线

| 维度 | 状态 | 当前证据 |
| --- | --- | --- |
| 产品验收 | Passing（IAM 模块）/ Baseline（其余业务域） | `dms-tenant-iam` 已通过平台端/租户端/安全红线真实 HTTP 端到端独立验收（R1–R4 共 78 项 HTTP 断言全过）；其余核心业务域仅完成规格批准（[core-business-flows.md](product-specs/core-business-flows.md)） |
| 自动化测试 | Passing（单元 + 领域引擎 + 安全回归）/ Not measured（distributor 集成） | 后端 JUnit 5：`dms-common` 38 项 + `dms-tenant-iam` 146 项 + `dms-distributor` 109 项 + `dms-commission` 98 项 + `dms-app` 159 项（含 `DistributorSecurityRegressionTest` 7 项、`IamSecurityRegressionTest` 6 组、架构守卫 4 项、Schema 门禁 10 项），合计 **550/550 通过**；`dms-tenant-iam` 的 `make verify-integration` 真实 MySQL 8.0 + Redis 7 共 **5/5 通过**（`IamMysqlRedisIntegrationTest` 2/2 + `MysqlRuntimeIntegrationTest` 3/3）；`DistributorMysqlRedisIntegrationTest`（7 项，`@Tag("integration")`）仅编译通过，`make verify-integration` 因本地无 `.env` 且未启动 MySQL/Redis 为 `Not measured` |
| 构建与静态检查 | Passing | `make verify-backend`（Maven 8 模块编译 + 550 项测试）与 `make verify-frontend`（`frontend-admin` vue-tsc + vite build；`frontend-mobile` type-check + H5 + mp-weixin build）全部通过 |
| 数据与 schema 一致性 | Passing（静态 + 真实 MySQL 8.0 实测） | Flyway `V1__init_schema.sql` 共 26 张表，`make generate-db-schema` 生成 `docs/generated/db-schema.md` 无漂移（`sha256=5851481467b5c4f2e2334dbb19ad7870cac12e7ef34376106a257645374a3340`）；真实 MySQL 8.0 实测 Flyway V1 建表、`stl_account` 负余额 `CHECK` 约束与 `demo_seed.sql`（`utf8mb4` 中文无乱码）二次幂等导入全部通过（该实测基于 25 表时的 V1） |
| 安全与隐私 | Passing（IAM 三通道 + PII 加密 + 审计实测） | 三通道 Sa-Token 隔离、Fail-Closed `TenantContext`、防伪造 `X-Tenant-Id`、租户 `SUSPENDED` 即时拦截（`40302`）、RBAC 枚举权限、AES-256-GCM PII 加密与盲索引、明文解密 `SECURITY_AUDIT` 日志零明文泄露、5 次失败锁定（`40102`）与禁用/改密即时踢下线均已通过自动化回归与真实 HTTP 端到端实测；`/api/open/**` HMAC 回调验签与受控 CSV 导出随后续模块落地验证（`Not measured`） |
| 可靠性与运维 | Baseline（本地仿真已通） | 本地 Colima + `docker-compose.demo.yml` + `make demo-up` 与 `/internal/health/*`、`/actuator/health` 探针已实测通过；生产部署配置与备份恢复演练为 `Not measured` |
| 体验与无障碍 | Baseline | 双端 Vue 3 基础布局/欢迎页骨架已可构建（`frontend-admin` Ant Design Vue；`frontend-mobile` uni-app + Wot Design Uni），真实浏览器无障碍验证为 `Not measured` |
| 文档完整性 | Passing | 术语表（含 IAM 平台超管/租户运营账号/权限点及分润术语）、架构、8 份 ADR（含 `008` IAM 认证授权与 Fail-Closed 租户上下文）、核心业务流程、安全与可靠性文档已全部对齐无冲突 |

## 验证记录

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
