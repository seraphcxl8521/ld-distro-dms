# 业务单据时间字段补齐、统一查询与双通道受控导出独立集成验收计划

- 状态：Completed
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

- [x] **E0**（阶段 0｜**主智能体**｜~3m）：启动 MySQL/Redis、核验 `V1__init_schema.sql` 迁移、打包 `/tmp/dms-export-accept.jar`（63M）、启动 `:18501`（PID `64685`）/ `:18502`（PID `64686`）/ `:18503`（PID `64687`）并验证 `/actuator/health` 全 `UP`
- [x] **A1**（阶段 1 并行｜`codex`｜难度 2｜~4m｜spec: `a1-spec.md`）：静态合规、Schema 门禁 SHA-256 零漂移与 OpenAPI 契约审计（**PASS**：9 个 `DATETIME(3)` 列齐、0 `${...}`、0 `.last(`、0 跨模块直查、租户 8/8 双权限 AND、14/14 无 PII、OpenAPI 116 路径 / 28/28 参数统一；附 2 项历史范围外观察项）
- [x] **A2**（阶段 1 并行｜`codex`｜难度 3｜~6m｜spec: `a2-spec.md`）：业务时间落库链路黑盒验收（**PASS 45/45**：开放回调显式时间与缺省回退、`expected_settle_at` 偏移 7 天、2 条分润 `FULLY_REVERSED` 且 `reversed_at` 精准落库、提现 `terminated_at` 与打款 `failed_at` 落库；观察项：`:18503` 未启用 mock payout 按 Fail-Closed 拒绝，`paid_at` 成功路径未在此实例黑盒触发）
- [x] **A3**（阶段 1 并行｜`codex`｜难度 2｜~5m｜spec: `a3-spec.md`）：全仓统一查询与排序白名单黑盒验收（**PASS 58/58**：8 类单据代表性 `timeField` `[from, to)`、`sortBy`/`sortDir`、订单行与打款单独立分页、分销商订单行隔离与非法参数 `400`，0 缺陷、0 堆栈、0 残留）
- [x] **A4**（阶段 1 并行｜`codex`｜难度 3｜~5m｜spec: `a4-spec.md`）：受控导出权限矩阵、隔离与限流黑盒验收（**PASS 52/52**：匿名 `401`、`OPERATOR` `403(40300)`、伪造 `X-Tenant-Id` 隔离、分销商仅本人/越权 `403`/冻结 `40305`、不存在路径 `404`、缺时间窗/超 93 天 `400`、真实 Redis 限流 `429(42900)+Retry-After(9/59)`，0 缺陷、0 残留）
- [x] **A5**（阶段 1 并行｜`codex`｜难度 2｜~5m｜spec: `a5-spec.md`）：超限预检与 CSV 格式/防注入黑盒验收（**PASS 42/42**：租户/分销商超限均 `422(42219)` JSON 无 BOM/CSV 流出；订单行/提现/流水/分润/订单导出通过 BOM、中文表头、RFC-4180、公式注入防护、脱敏、负数金额与百分比；8 条 `SECURITY_AUDIT` 日志完整无 PII，0 缺陷、0 残留）
- [x] **A6**（阶段 2 收口｜**主智能体**｜~3m）：汇总 A1–A5 断言与缺陷（判定 **Passing**），按专属 PID 停服 3 实例、删临时 JAR/日志/凭据文件、清理临时平台账号与 2 条 A3 残余 Outbox 事件，核查端口与数据 0 残留，登记 `docs/QUALITY_SCORE.md` / `AGENTS.md`，归档计划并评论 Draft PR #10

## 子任务断点记录区（如遇 30 分钟超时熔断时登记）

> 暂无超时中断记录。

## 验证与判定标准

- **Passing**：0 阻断/高危/中危缺陷，核心黑盒与静态断言全部通过，临时环境与数据 0 残留。
- **Failing**：发现真实产品缺陷时，保留复现请求/响应/DB/日志证据，整体判定 `Failing`，待修复后定向复测（R1）。

## 结果（完成时填写）

- 实际结果：**最终判定 Passing（0 阻断/高危/中危缺陷；3 项低危/环境观察项）。** 累计独立黑盒 HTTP/DB/Redis 断言 **197/197 PASS**（A2 45 + A3 58 + A4 52 + A5 42），A1 静态合规/Schema 零漂移/OpenAPI 契约审计全项 PASS。
- 验证证据：
  - **A1 PASS**：Schema SHA-256 与快照一致（`c196515b...`，9 个新增业务时间列均为 `DATETIME(3)`）；6 个模块 `src/main` 中 `${...}` 为 0、`.last(` 为 0、无跨模块直查；租户 8/8 导出均具域读权限 `AND export:execute`，提现仅输出 `payeeInfoMasked`，14/14 `filterSummary` 无 PII；OpenAPI 116 路径，3 个新增列表、租户 8 导出、分销商 6 导出齐全，无分销商逆向/打款导出，28/28 端点参数统一且旧参数 0 处。
  - **A2 PASS（45/45，`:18503` 独占 Outbox）**：订单 `paid_at`/`shipped_at`/`received_at`/`expected_settle_at`（+7 天）、逆向 `applied_at`/`refunded_at`/`closed_at`、缺省回调回退非空、2 条分润 `FULLY_REVERSED` 且 `reversed_at` 准确落库、提现 `terminated_at` 与打款 `failed_at` 落库；日志尾部无未捕获异常。
  - **A3 PASS（58/58，`:18501`）**：8 类单据代表性 `timeField` `[from, to)` 左闭右开、`sortBy`/`sortDir`、订单行与打款单独立分页、分销商订单行本人隔离及非法参数 `400` 全部通过；0 缺陷、0 异常堆栈。
  - **A4 PASS（52/52，`:18501`）**：匿名 `401`、`OPERATOR` 无 `export:execute` 三路径 `403(40300)`、租户管理员导出 `200`、伪造 `X-Tenant-Id` 跨租户隔离、分销商仅本人/越权 `403`/冻结 `40305`、不存在路径 `404`、缺时间窗/超 93 天 `400`、真实 Redis 限流 `429(42900)+Retry-After(9/59)` 全部通过。
  - **A5 PASS（42/42，`:18502` 小上限 `max-rows=2`）**：租户与分销商超限均返回 `422(42219)` JSON 且无 BOM/CSV 流出；订单行/提现/流水/分润/订单导出均通过 UTF-8 BOM、中文表头、RFC-4180 转义、防公式注入、脱敏无明文 PII、负数金额 `-5.00` 与百分比格式校验；8 条 `SECURITY_AUDIT` 日志完整无 PII。
  - **A6 清理核查**：3 个隔离实例（PID `64685`/`64686`/`64687`）已按 PID 停服且端口 `18501`–`18503` 无监听；`/tmp/dms-export-accept.jar`、日志、PID、临时凭据与验收脚本已删除；MySQL `tnt_tenant` 0 行、`cmn_outbox_event` 0 行（清理 2 条 A3 残余 `SENT` 事件）、临时平台管理员 `acc_platform_admin` 已删除；Redis `dms:export:rl:*` 0 个。
- 缺陷与观察项（0 阻断缺陷）：
  1. （A1 历史观察）`dms-app/OrderSettlementScheduler.java:4` 历史提交 `5db3e17` 存在对 `DistributionOrderMapper.SettlementCandidate` 的纯类型引用（无 Mapper 调用），以及范围外 `dms-tenant-iam`/`dms-distributor` 存在 9 处历史 `.last(`；
  2. （A2 环境观察）`:18503` 未启用 mock payout，真实调用外部打款通道按 Fail-Closed 返回 `CHANNEL_NOT_CONFIGURED`，故提现 `paid_at` 成功路径未在该实例黑盒触发（已由 `DocumentTimeQueryMysqlRedisIntegrationTest` 与 `PayoutExecutionServiceTest` 覆盖验证）。
