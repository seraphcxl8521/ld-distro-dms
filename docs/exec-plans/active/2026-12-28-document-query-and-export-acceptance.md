# 业务单据时间字段补齐、统一查询与双通道受控导出独立集成验收计划

- 状态：Active
- 负责人：协调智能体（主智能体独占管理测试环境，全部验收任务委派 `codex` 独立执行）
- 开始日期：2026-12-28
- 关联 Issue：[GitHub Issue #9](https://github.com/seraphcxl8521/ld-distro-dms/issues/9)
- 关联 PR：[Draft PR #10](https://github.com/seraphcxl8521/ld-distro-dms/pull/10)
- 关联设计文档：[013-document-query-time-fields-and-controlled-export.md](../../design-docs/013-document-query-time-fields-and-controlled-export.md)
- 验收工作树：`/Volumes/Data_Mac/Workspace/orca/workspaces/ld-distro-dms-export`
- 验收分支：`feat/document-query-csv-export`（基线 `aaec828`）
- 子任务规格目录：`docs/exec-plans/active/2026-12-28-document-query-and-export-acceptance-specs/`

## 目标

由独立 `codex` 智能体在真实 MySQL 8.0 + Redis 7 环境下，对 Issue #9 交付的 8 类核心业务单据时间字段补齐、开放回调可选时间扩展、全仓统一查询/排序白名单、订单行与打款执行单独立分页、双通道同步流式 CSV 受控导出、准入与安全机制执行黑盒 HTTP/DB/Redis 与静态合规验收。

## 环境隔离与安全约束（主智能体管环境，子智能体不动环境）

- **主智能体独占管理测试环境**：
  - 拉起 Colima + `ld-distro-dms-mysql`（`127.0.0.1:3306`）+ `ld-distro-dms-redis`（`127.0.0.1:6379`）；
  - 打包可执行 JAR `/tmp/dms-export-accept.jar`；
  - 启动 3 个完全隔离的 Spring Boot 实例并记录专属 PID（停服严禁 `pkill`/`killall`）：
    - `:18501`（主实例，日志 `/tmp/dms-exp-18501.log`）：默认行数上限（10,000 / 2,000），关闭 Outbox 与后台扫描，供 `A3`、`A4` 使用；
    - `:18502`（小上限实例，日志 `/tmp/dms-exp-18502.log`）：`dms.export.max-rows.tenant=2` / `distributor=2`，关闭 Outbox 与后台扫描，供 `A5` 使用；
    - `:18503`（独占 Outbox 实例，日志 `/tmp/dms-exp-18503.log`）：仅此实例开启 `dms.outbox.dispatcher.enabled=true`，供 `A2` 使用。
- **子智能体（`codex`）铁律**：
  - 只验不改业务代码、不提交 Git commit、不修改任何项目文件；
  - **绝对不动环境**：严禁启停 Docker/Colima/MySQL/Redis/Java 进程，严禁 `kill`/`pkill`，严禁 `FLUSHDB`/清空整表；
  - 每个任务使用带唯一随机后缀的独立租户编码，结束前仅按自己创建的 `tenant_id` 与 Redis key 精准清理。
- **监控与 30 分钟熔断**：每 5 分钟巡检活跃 `codex` 进度；若单任务运行接近 30 分钟仍未收敛，先要求其将已完成断言/证据与剩余项写入「子任务断点记录区」，再停止拆细重派，绝不重复执行。

## 验收任务与并行编排

- [ ] **E0**（阶段 0｜**主智能体**｜~3m）：启动 MySQL/Redis、核验 `V1__init_schema.sql` 迁移、打包 `/tmp/dms-export-accept.jar`、启动 `:18501` / `:18502` / `:18503` 并验证 `/actuator/health` 全 `UP`
- [ ] **A1**（阶段 1 并行｜`codex`｜难度 2｜~4m｜spec: `a1-spec.md`）：静态合规、Schema 门禁 SHA-256 零漂移与 OpenAPI 契约审计（无服务改动，只读源码 + `:18501/v3/api-docs`）
- [ ] **A2**（阶段 1 并行｜`codex`｜难度 3｜~6m｜spec: `a2-spec.md`）：业务时间落库链路黑盒验收（`:18503` 独占 Outbox + MySQL：订单/逆向回调时间、缺省回退、`expected_settle_at`、分润 `reversed_at`、提现 `paid_at`/`terminated_at`、打款 `failed_at`）
- [ ] **A3**（阶段 1 并行｜`codex`｜难度 2｜~5m｜spec: `a3-spec.md`）：全仓统一查询与排序白名单黑盒验收（`:18501` + MySQL：8 类单据代表性 `timeField` `[from, to)`、`sortBy`/`sortDir`、`id` 稳定排序、订单行 & 打款单独立分页、非法参数 `400`）
- [ ] **A4**（阶段 1 并行｜`codex`｜难度 3｜~5m｜spec: `a4-spec.md`）：受控导出权限矩阵、隔离与限流黑盒验收（`:18501` + MySQL/Redis：缺 `export:execute` `403`、跨租户隔离、分销商仅本人、冻结 `40305`、越权通道 `403/404`、缺时间窗/超 93 天 `400`、真实 Redis 限流 `429 + Retry-After`）
- [ ] **A5**（阶段 1 并行｜`codex`｜难度 2｜~5m｜spec: `a5-spec.md`）：超限预检与 CSV 格式/防注入黑盒验收（`:18502` 小上限 `max-rows=2` + MySQL/Redis：超限 `422(42219)` JSON 无残缺 CSV、UTF-8 BOM、中文表头、金额元含负数、百分比、脱敏无明文 PII、RFC-4180、公式注入前置 `'` 与结构化审计日志）
- [ ] **A6**（阶段 2 收口｜**主智能体**｜~3m）：汇总 A1–A5 断言与缺陷（`Passing`/`Failing`），按专属 PID 停服 3 实例、删临时 JAR/日志、核查端口与数据 0 残留，登记 `docs/QUALITY_SCORE.md`，归档计划并评论 Draft PR #10

## 子任务断点记录区（如遇 30 分钟超时熔断时登记）

> 暂无超时中断记录。

## 验证与判定标准

- **Passing**：0 阻断/高危/中危缺陷，核心黑盒与静态断言全部通过，临时环境与数据 0 残留。
- **Failing**：发现真实产品缺陷时，保留复现请求/响应/DB/日志证据，整体判定 `Failing`，待修复后定向复测（R1）。

## 结果（完成时填写）

- 实际结果：待补充
- 验证证据：待补充
- 缺陷与观察项：待补充
