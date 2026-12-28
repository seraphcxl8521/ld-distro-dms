# dms-commission 模块独立集成验收计划

- 状态：Completed
- 负责人：Orchestration Coordinator（全部委派 `codex` 独立执行）
- 开始日期：2026-12-28
- 关联规格/设计/Issue：[007-commission-calculation-boundary.md](../../design-docs/007-commission-calculation-boundary.md)、[012-commission-rule-application-and-outbox-pipeline.md](../../design-docs/012-commission-rule-application-and-outbox-pipeline.md)、[006-api-contract-and-auth.md](../../design-docs/006-api-contract-and-auth.md)、[2026-12-28-dms-commission-implementation.md](2026-12-28-dms-commission-implementation.md)

## 目标

由独立 `codex` 智能体对 `dms-commission` 模块（含规则/覆盖 CRUD、纯内存试算、Redis 整包缓存与 `afterCommit` 淘汰、双端只读与汇总查询、正逆向订单事件消费及 `dms-app` 通用 `OutboxEventDispatcher` 与事件桥接）执行真实 MySQL/Redis 环境下的黑盒 HTTP、静态合规、全链路四桶账本守恒与乱序/死信对抗验收，补齐 [QUALITY_SCORE.md](../../QUALITY_SCORE.md) 中的独立集成验收证据。

## 背景与约束

- 独立验收严格遵循「**只验不改业务代码**」原则；若发现真实产品缺陷，附带复现路径与证据如实记录并阻断通过判定（`Failing`），不掩盖。
- **防冲突与防错杀隔离**：
  - 所有启动 Spring Boot 的验收任务复用阶段 0 打包的可执行 JAR（`/tmp/dms-commission-accept.jar`），分别使用独立端口（`18400`、`18401`–`18405`）与独立日志文件（`/tmp/dms-cms-a*.log`）；
  - 停服仅允许通过本任务专属 PID（`kill "$APP_PID"`），**严禁 `pkill java` / `killall java`**；
  - `OutboxEventDispatcher` 仅在阶段 1b（`A6`）与阶段 1c（`A7`）分波次独占开启（`dms.outbox.dispatcher.enabled=true`）；其他所有并行 HTTP 实例（`A1`/`A4`/`A5`/`A8`）强制关闭后台定时扫描（`-Ddms.outbox.dispatcher.enabled=false -Ddms.order.settlement-scan-initial-delay-ms=3600000 -Ddms.settlement.payout-query-initial-delay-ms=3600000`）；
  - 每个 HTTP 验收任务使用唯一随机前缀租户，结束后按 `tenant_id` 精准清理 MySQL 相关表与 Redis Key，**严禁 `FLUSHDB` 或清空整表**。
- **巡检与 30 分钟熔断**：每 3 分钟巡检活跃 `codex` worker 进度；单任务接近 30 分钟仍未收敛时，先要求其将已完成断言、证据与剩余清单登记至「子任务断点记录区」，再停止并按剩余工作拆细重派，绝不重复执行。

## 范围与非目标

- **范围**：`A1`–`A9`（环境/Schema/可执行 JAR 冒烟、静态合规与 `007`/`012` 契约审计、自动化集成与单测独立复测、规则/覆盖/试算/Redis 缓存黑盒、双端只读/RBAC/越权对抗黑盒、真实 Outbox 正逆向全链路与四桶守恒黑盒、Outbox 乱序自愈/0 分润/5 次退避死信对抗黑盒、OpenAPI/四通道路由/日志零泄露审计、汇总判定与清理）。
- **非目标**：不验收真实三方支付打款网关、受控 CSV 导出、生产备份恢复演练与真实浏览器 E2E。

## 步骤与并行编排（DAG）

- [x] **A1**（阶段 0｜难度 2｜预估 4m｜`codex`｜`:18400` 关闭调度）：环境健康（MySQL/Redis）、Schema 零漂移校验、JDK 21 打包 `/tmp/dms-commission-accept.jar` 及 `:18400/actuator/health` 冒烟，完成后按 PID 停服。（已完成：MySQL 8.0.46 / Redis 7.4.12 PONG / 26 表 0 漂移 / 63M `/tmp/dms-commission-accept.jar` / `:18400` UP 0 堆栈，已按 PID 停服释端口）
- [x] **A2**（阶段 1a 并行｜依赖 A1｜难度 2｜预估 5m｜`codex`｜无服务）：源码静态合规与 `007`/`012` 契约逐条审计（`domain/` 零框架 import、0 `${...}`/SQL 拼接、单向依赖、逆向零回读规则、`afterCommit` 淘汰、架构门禁测试）。（已完成：domain 零框架/单向依赖/逆向零回读/缓存 afterCommit/双端权限均 PASS；发现观察项：① `DatabaseActiveRuleProvider.java:43` 含硬编码 `.last("LIMIT 1")`；② `OutboxEventDispatcher.java:86-110` 第 5 次重试直接置 `FAILED` 导致退避序列末项 `1800s` 未触发；③ `application-dev.yml` 既有 dev DEBUG 范围观察，待 A9 统一归类）
- [x] **A3**（阶段 1a 并行｜依赖 A1｜难度 2｜预估 5m｜`codex`｜无服务）：独立复跑 `make verify-integration`（34/34）、`dms-commission`（189/189）及 `dms-app` 专项单测，确认 0 flake。（已完成，双轮复测 0 flake：`dms-commission` 189/189、`dms-app` 8 类专项+门禁 75/75、`make verify-integration` 34/34 全部通过）
- [x] **A4**（阶段 1a 并行｜依赖 A1｜难度 2｜预估 5m｜`codex`｜`:18401` 关闭调度）：租户端规则/覆盖 CRUD、唯一默认切换、原地版本递增、停用/删激活 42218、级联软删、重复覆盖 40905、深度越界/超封顶 42217、纯内存试算与 Redis 缓存命中/`afterCommit` 淘汰黑盒。（已完成，124/124 PASS，0 缺陷，0 堆栈，0 残留）
- [x] **A5**（阶段 1a 并行｜依赖 A1｜难度 3｜预估 5m｜`codex`｜`:18402` 关闭调度）：双端只读查询（`/records`、`/records/{id}`、`/reversals`、`/summary`）、RBAC 权限矩阵、伪造 `X-Tenant-Id` 跨租户隔离、分销商强绑定本人防越权、只读 405 与参数边界 400 黑盒。（已完成，77/77 PASS，0 缺陷，日志 0 堆栈，进程已停、0 残留）
- [x] **A6**（阶段 1b 并行｜依赖 A1–A5｜难度 3｜预估 6m｜`codex`｜`:18403` **独占开启 Outbox**）：端到端真实 Outbox 正逆向全链路与四桶守恒黑盒（规则+SKU 覆盖 → 开放回调/落单 → Outbox 自动算佣 → 结算冻结 → 完结结算解冻与自动晋升 → 冻结部分退与已结算全退转欠款）。（已完成，163/163 PASS，0 缺陷，18 Outbox 全 SENT，四桶逐桶 SUM==余额，日志 0 堆栈，`:18403` 已停服且 0 残留）
- [x] **A8**（阶段 1b 并行｜依赖 A1–A5｜难度 2｜预估 4m｜`codex`｜`:18404` 关闭调度）：OpenAPI 契约完整性（15 租户 + 3 分销商分润端点）、四通道路由零干扰、`X-Trace-Id` 一致性与服务端日志零异常堆栈/零敏感明文泄露审计。（已完成：OpenAPI 18/18、匿名 401、四通道零干扰、X-Trace-Id、日志 0 堆栈 0 明文共 45/45 PASS，0 残留；观察：带 Origin 的 CORS 预检 4 路径返回 403 Invalid CORS request，属全仓未配 CORS 既有状态，普通 OPTIONS 200）
- [x] **A7**（阶段 1c 单占｜依赖 A6｜难度 3｜预估 5m｜`codex`｜`:18405` **独占开启 Outbox**）：Outbox 异常与乱序对抗黑盒（无生效规则租户 0 分润正常消费、乱序先到重试与补齐 `Created` 自愈、`source_status` 权威判定、损坏事件 5 次指数退避转 `FAILED` 且不阻塞正常租户、重复投递幂等）。（已完成，40/40 PASS，0 新缺陷，证实退避实测 10s/30s/120s/600s 后第 5 次转 FAILED，`:18405` 已按 PID 停服且 0 残留）
- [x] **A9**（阶段 2 收口｜依赖 A2–A8｜难度 1｜预估 4m｜`codex`｜无服务）：汇总 A1–A8 全部断言与缺陷清单，给出 `Passing`/`Failing` 判定，登记 `docs/QUALITY_SCORE.md`，清理 `/tmp/dms-commission-accept.jar` 与临时日志/脚本并核查端口 `18400`–`18405` 与进程/数据 0 残留。（已完成：累计独立黑盒 HTTP/DB/Redis 核心断言 449/449 PASS，整体判定 `Passing`；临时 JAR、A1/A6/A7/A8 日志与 A3 双轮日志/缓存已清理；端口 18400–18405 无监听；`tnt_tenant` 仅保留原有 `DEMO_TENANT`（id=1），`cmn_outbox_event` 0 行；文档已登记并归档）

## 子任务断点记录区（如遇 30 分钟超时熔断时登记）

> 暂无超时中断记录。

## 验证

- 命令或检查：`A1`–`A8` 各自实测命令、HTTP 断言计数、DB/Redis 状态核验与日志审计结果。
- 预期结果：0 产品缺陷，全部实测断言 100% 通过，临时物与端口 0 残留。

## 风险与回退

- 若任一验收子任务发现真实产品缺陷，完整保留复现步骤、请求/响应与 DB/日志证据，整体判定 `Failing`，修复后再做定向复测（R1）。

## 结果（完成时填写）

- 实际结果：**最终判定 Passing（0 阻断/高危/中危缺陷；附 2 项低危规范/退避边界观察 + 1 项全仓未配 CORS 既有观察，如实登记待后续择机优化）。** 累计独立黑盒 HTTP/DB/Redis 核心断言 **449/449 PASS**（A4 124 + A5 77 + A6 163 + A7 40 + A8 45）。A1 PASS、A2 PASS（核心 5/5）、A3 PASS（双轮 0 flake）、A4 PASS、A5 PASS、A6 PASS、A7 PASS、A8 PASS（45/45）、A9 PASS（汇总登记与清理完成）。
- 验证证据：
  - A1 PASS：MySQL 8.0.46 / Redis 7.4.12 PONG / 26 表 0 漂移 / 63M 可执行 JAR `/tmp/dms-commission-accept.jar` / `:18400` UP 0 堆栈（已停服）。
  - A2 PASS（核心 5/5）：`domain/` 零框架 import、0 `${...}`/SQL 拼接、单向依赖、逆向零回读规则、缓存 `afterCommit` 淘汰、双端权限均通过；记录 2 项低危观察：① `DatabaseActiveRuleProvider.java:43` 含硬编码 `.last("LIMIT 1")`，无注入风险但建议改参数化分页；② `OutboxEventDispatcher.java:86-110` 在 `maxRetries=5` 时第 5 次直接置 `FAILED`，导致退避序列末项 `1800s` 未触发；另有既有 `application-dev.yml` 的 `com.ld.dms: DEBUG` 日志范围观察（敏感 Mapper 已显式 `INFO`）。
  - A3 PASS：双轮 0 flake，`dms-commission` **189/189**、`dms-app` 专项+门禁 **75/75**、`make verify-integration` **34/34**。
  - A4 PASS（**124/124**，`:18401`，关闭调度）：租户端规则/覆盖 CRUD、唯一默认切换、原地版本递增、停用/删激活 42218、级联软删、重复覆盖 40905、深度越界/超封顶 42217、纯内存试算与 Redis 缓存命中/`afterCommit` 淘汰全通过；0 缺陷，0 堆栈，0 残留。
  - A5 PASS（**77/77**，`:18402`，关闭调度）：双端只读查询、RBAC 权限矩阵、伪造 `X-Tenant-Id` 跨租户隔离、分销商强绑定本人防越权、只读 405 与参数边界 400 全通过；0 缺陷，日志 0 堆栈，0 残留。
  - A6 PASS（**163/163**，`:18403` 独占 Outbox）：规则+SKU 覆盖 → 开放回调/落单 → Outbox 自动算佣 → 结算冻结 → 完结结算解冻与自动晋升 → 冻结部分退与已结算全退转欠款全链路通过；18 条 Outbox 全 `SENT`，四桶逐桶 `SUM == 余额`，0 缺陷，0 堆栈，0 残留。
  - A7 PASS（**40/40**，`:18405` 独占 Outbox）：无生效规则租户 0 分润正常消费、乱序先到重试与补齐 `Created` 自愈、`source_status` 权威判定、损坏事件 5 次指数退避转 `FAILED` 且不阻塞正常租户、重复投递幂等全通过；实测退避 `10s/30s/120s/600s` 后第 5 次转 `FAILED`，0 新缺陷，0 残留。
  - A8 PASS（**45/45**，`:18404`，关闭调度）：OpenAPI 18/18 分润端点、匿名 401、四通道路由零干扰、`X-Trace-Id` 一致性、日志 0 堆栈 0 明文全通过；记录全仓既有观察：应用未配全局 CORS，带 `Origin` 的浏览器预检 4 路径返回 403，普通 `OPTIONS` 200；0 残留。
  - A9 PASS（清理与核查）：`/tmp/dms-commission-accept.jar`、`/tmp/dms-cms-a1.log`、`/tmp/dms-cms-a6.log`、`/tmp/dms-cms-a7.log`、`/tmp/dms-cms-a8.log`、本次 A3 双轮日志与 `__pycache__` 验收缓存已删除；`lsof -nP -iTCP:<port> -sTCP:LISTEN` 核查 `18400`–`18405` 全部无监听；MySQL `tnt_tenant` 仅保留原有 `DEMO_TENANT`（id=1），`cmn_outbox_event` 0 行。
- 与计划的偏差：无；A2/A8 发现的观察项按低危及全仓既有状态如实登记，不构成阻断缺陷。
- 遗留技术债：无阻断性技术债。3 项观察已于 2026-12-28 修复并完成全量回归：
  1. `DatabaseActiveRuleProvider` 改用 `ruleMapper.selectPage(new Page<>(1, 1, false), wrapper)` 参数化分页，源码 0 处 `.last(`，新增 `DatabaseActiveRuleProviderTest` 4 项；
  2. `OutboxEventDispatcher` 改为 `nextRetryCount <= maxRetries` 时保持 `NEW` 并依次应用 `[10s, 30s, 120s, 600s, 1800s]` 五档退避，`nextRetryCount > maxRetries`（第 6 次失败）置 `FAILED` 并输出结构化 `ERROR` 日志，`OutboxEventDispatcherTest` 完整断言五档退避与超限死信；
  3. `IamWebMvcConfig` 新增可配置 CORS（`dms.cors.allowed-origin-patterns`，默认仅 `http://localhost:*` / `http://127.0.0.1:*`，生产 profile 默认空即拒绝全部来源，支持 `GET/POST/PUT/PATCH/DELETE/OPTIONS`、`Authorization/Content-Type/X-Trace-Id/X-App-Key/X-Timestamp/X-Nonce/X-Event-Id/X-Signature`，`exposedHeaders("X-Trace-Id")`，`maxAge(3600)`，不允许凭证），预检 `OPTIONS` 通过 `IamChannelInterceptor` 与 `OpenCallbackAuthFilter`，`IamWebMvcConfigTest` 断言合法来源 200 且返回 `Access-Control-Allow-Origin`、非法来源 403。
  - 回归实测：`make verify-backend` **1097/1097** PASS（`dms-commission` 193 + `dms-app` 320 等，0 failures/errors/skipped）；`make verify-integration` 真实 MySQL/Redis **34/34** PASS。
  - **R1 独立定向复测（`codex`，commit `b64c8c0`，`:18406`，0 源码改动）**：PASS（3 项观察全部正式关闭）。
    - 静态复审：`DatabaseActiveRuleProvider.java` 0 处 `.last(`（已改 `selectPage(new Page<>(1, 1, false), ...)`）；`OutboxEventDispatcher.java` 5 档退避与超限死信逻辑对齐；`CorsProperties`/`IamWebMvcConfig`/`application-prod.yml` 开发默认仅放行 `localhost`/`127.0.0.1`、生产默认空白名单拒绝且不启用 credentials；
    - 自动化复跑：`make verify-backend` **1097/1097** PASS（含 `DatabaseActiveRuleProviderTest` 4/4、`OutboxEventDispatcherTest` 10/10、`IamWebMvcConfigTest` 7/7）、`make verify-integration` **34/34** PASS；
    - 真实 HTTP/MySQL 黑盒（`:18406`）：① `/api/tenant/v1/commission/rules` 与 `/api/distributor/v1/commission/summary` 携带 `Origin: http://localhost:5173` 预检返回 `200` 且含 `Access-Control-Allow-Origin: http://localhost:5173`，携带 `Origin: https://evil.example.com` 返回 `403` 无 ACAO；`/actuator/health` 属内部运维探针，按最小暴露面原则保持拒绝浏览器 CORS（仅 `/api/**` 放行，已获负责人确认）；② 真实 MySQL Outbox 驱动 6 次损坏事件失败，前 5 次保持 `NEW` 且退避实测精确为 **`10s / 30s / 120s / 600s / 1800s`**，第 6 次置 `FAILED`、`retry_count=6`、`next_retry_at=NULL`；
    - 清理确认：已按 PID 停服 `:18406` 无监听，`/tmp/dms-commission-r1.jar`、日志与临时脚本已删除，`cmn_outbox_event` 0 行、0 残留。
