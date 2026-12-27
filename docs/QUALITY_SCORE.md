# Quality Score

> 职责：给出可核查的质量基线、验证证据和已知缺口，不用主观打分掩盖未验证状态。
> 当前状态：工程骨架、Flyway V1、自动化门禁、双端前端骨架及本地 Colima/MySQL 8.0/Redis 7 真实运行期集成验证已全部落地并通过 `make demo-up`、`make verify-integration` 与 `make verify` 实测（更新日期：2026-12-27）。业务功能与生产备份恢复演练尚未执行。

## 当前基线

| 维度 | 状态 | 当前证据 |
| --- | --- | --- |
| 产品验收 | Baseline（仅规格） | 核心业务流程规格已批准（[core-business-flows.md](product-specs/core-business-flows.md)），尚未实现与验收 |
| 自动化测试 | Passing（静态/单元 + 领域引擎 + 运行期集成） | 后端 JUnit 5：`dms-common` 2 项 + `dms-commission` 98 项纯领域引擎单测（`RateBps 21`、`Validator 26`、`Calculator 23`、`Reversal 28`）+ `dms-app` 20 项默认门禁，合计 120/120 通过；`make verify-integration` 3 项真实 MySQL 8.0 + Redis 7 + Spring Boot 集成测试全部通过 |
| 构建与静态检查 | Passing | `make verify-backend`（Maven 8 模块编译 + 测试）与 `make verify-frontend`（`frontend-admin` vue-tsc + vite build；`frontend-mobile` type-check + H5 + mp-weixin build）全部通过 |
| 数据与 schema 一致性 | Passing（静态 + 真实 MySQL 8.0 实测） | Flyway `V1__init_schema.sql` 共 25 张表，`make generate-db-schema` 生成 `docs/generated/db-schema.md` 无漂移；真实 MySQL 8.0 实测 Flyway V1 建表、`InnoDB`/`utf8mb4_0900_ai_ci`、0 外键、`stl_account` 负余额 `CHECK` 约束与 `demo_seed.sql` 幂等导入全部通过 |
| 安全与隐私 | Passing（基础守卫） | `ProductionSecurityValidatorTest` 验证 prod 缺失/默认密钥 Fail-Fast；`DemoSeedGuard` 拦截 `db/demo`；`SourceArchitectureGuardTest` 拦截跨模块 infrastructure/Mapper、`${...}` 插值与原生 SQL 拼接；四通道鉴权与 PII 加密契约已定稿（`006`），实现尚未落地（`Not measured`） |
| 可靠性与运维 | Baseline（本地仿真已通） | 本地 Colima + `docker-compose.demo.yml` + `make demo-up` 与 `/internal/health/*`、`/actuator/health` 探针已实测通过；生产部署配置与备份恢复演练为 `Not measured` |
| 体验与无障碍 | Baseline | 双端 Vue 3 基础布局/欢迎页骨架已可构建（`frontend-admin` Ant Design Vue；`frontend-mobile` uni-app + Wot Design Uni），真实浏览器无障碍验证为 `Not measured` |
| 文档完整性 | Baseline | 术语表（含极差/自购/SKU 覆盖）、架构、7 份 ADR（含 `006` API 契约与 `007` 分润计算边界）、核心业务流程、安全与可靠性文档已全部对齐无冲突 |

## 验证记录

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
