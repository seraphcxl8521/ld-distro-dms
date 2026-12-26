# Quality Score

> 职责：给出可核查的质量基线、验证证据和已知缺口，不用主观打分掩盖未验证状态。
> 当前状态：工程骨架、Flyway V1、自动化门禁与双端前端骨架已落地并通过 `make verify` 实测（更新日期：2026-12-26）。业务功能与真实 MySQL/Redis 运行期验证尚未执行。

## 当前基线

| 维度 | 状态 | 当前证据 |
| --- | --- | --- |
| 产品验收 | Baseline（仅规格） | 核心业务流程规格已批准（[core-business-flows.md](product-specs/core-business-flows.md)），尚未实现与验收 |
| 自动化测试 | Passing（静态/单元门禁） | 后端 JUnit 5：`dms-common` 2 项 + `dms-app` 20 项全部通过，含 Schema 门禁、源码静态架构守卫、TraceIdFilter、ProductionSecurityValidator；真实 MySQL/Testcontainers 集成测试为 `Not measured` |
| 构建与静态检查 | Passing | `make verify-backend`（Maven 8 模块编译 + 测试）与 `make verify-frontend`（`frontend-admin` vue-tsc + vite build；`frontend-mobile` uni build H5）全部通过 |
| 数据与 schema 一致性 | Passing（静态解析） | Flyway `V1__init_schema.sql` 共 25 张表，`make generate-db-schema` 自动生成 `docs/generated/db-schema.md`，SchemaGateTest 校验 0 外键/0 自增/时间戳/注释/软删唯一键与快照无漂移；真实 MySQL 8.0 迁移执行为 `Not measured` |
| 安全与隐私 | Passing（基础守卫） | `ProductionSecurityValidatorTest` 验证 prod 缺失/默认密钥 Fail-Fast；`DemoSeedGuard` 拦截 `db/demo`；`SourceArchitectureGuardTest` 拦截跨模块 infrastructure/Mapper、`${...}` 插值与原生 SQL 拼接；四通道鉴权与 PII 加密实现尚未落地（`Not measured`） |
| 可靠性与运维 | Not measured | 已确认部署与备份恢复基线（[RELIABILITY.md](RELIABILITY.md)），尚无部署配置与恢复演练 |
| 体验与无障碍 | Baseline | 双端 Vue 3 基础布局/欢迎页骨架已可构建（`frontend-admin` Ant Design Vue；`frontend-mobile` uni-app + Wot Design Uni），真实浏览器无障碍验证为 `Not measured` |
| 文档完整性 | Baseline | 术语表、架构、5 份 ADR（含 `004` 同步 Ant Design Vue）、核心业务流程、安全与可靠性文档已全部对齐无冲突 |

## 验证记录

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
