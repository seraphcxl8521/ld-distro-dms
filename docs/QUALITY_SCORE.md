# Quality Score

> 职责：给出可核查的质量基线、验证证据和已知缺口，不用主观打分掩盖未验证状态。
> 当前状态：Issue #24（Draft PR #25，尚未合入 `main`）已全量接入 `cxl-ai-copilot-kit` 并完成验收与计划归档（最新门禁与实测证据见下方 Issue #24 验证记录；2026-12-30 独立集成验收 A0–A10 判定 **Failing**（220 PASS / 22 FAIL，High×2 + Medium×1 真实产品缺陷；记录保留于 `docs/exec-plans/completed/2026-12-30-cxl-ai-copilot-kit-acceptance.md`）；缺陷修复 B1–B7 完成（D1 异常映射、D-A7-02/D-A9-01 19 位 grant id、D2/D-A8-01 平台 audience 隔离及 Low-1/Low-2/Low-4），`make verify` 退出码 0（后端 **1426/1426**、`frontend-admin` Vitest **109/109**）；定向复测 R0–R9 判定 **Passing**（424 断言 420 PASS / 4 FAIL 为 R5 Low 口径观察，0 Blocker/High/Medium；D1、D-A7-02/D-A9-01、D2/D-A8-01 与 Low-1/Low-2/Low-4 在真实 MySQL/Redis/无痕 Chromium 隔离环境验证闭环，详见 `docs/exec-plans/completed/2026-12-30-cxl-ai-copilot-kit-retest-acceptance.md`）；F1 修复关闭 R5 Low 口径观察：租户 `SUSPENDED` 时 `/api/assistant/**`、`/mcp`、`/api/agent/tools/**` 统一返回 `403/40302` 非空 JSON，无效/过期/撤销/停用账号保持 `401`，`make verify` 退出码 0（后端 **1431/1431**、`frontend-admin` Vitest **109/109**；提交 `26c923a`，详见 `docs/exec-plans/completed/2026-12-30-cxl-ai-copilot-kit-suspended-tenant-403-fix.md`）；F1 修复独立集成验收 F1-A 判定 **Passing**（93 项 92 PASS / 1 FAIL 为 RB12 低危口径观察 O-F1A-01，0 Blocker/High/Medium；5 个 AI 入口停用租户 `403/40302` 实测闭环、无效/撤销/停用账号仍 `401`、RBAC 仍 `403`、独立库 `mvn -pl dms-app -am test -Dgroups=integration` **43/43**，隔离环境销毁 0 残留，详见 `docs/exec-plans/completed/2026-12-30-cxl-ai-copilot-kit-suspended-tenant-403-acceptance.md`）；历史基线：`main` 基线（`58395cd`）已合入 8 模块后端与双端 Vue 3 前端；Issue #9 受控 CSV 导出（`013`）、Issue #11 `frontend-admin` 全量对接与二次独立复测（129 PASS / 0 FAIL）、Issue #13 Element Plus 全量迁移与闭环复测（75/75 PASS）及 Issue #15 单机运维基线（ADR `014`：`192.168.0.200:10020` 单机 Docker Compose + frp/阿里云 ECS `:10020`、单槽 30 秒发布与自动回滚、备份/PITR 与告警脚本、favicon 404 治理、`TD-002` 已关闭）均已完成并归档至 `docs/exec-plans/completed/`。历史门禁（Issue #24 接入前）：`make verify` 退出码 0（Schema 26 表无漂移；后端 **1226/1226**：`dms-common` 62 + `dms-tenant-iam` 147 + `dms-distributor` 110 + `dms-order` 128 + `dms-commission` 197 + `dms-settlement` 119 + `dms-integration` 74 + `dms-app` 389；`frontend-admin` Vitest 9 文件 55/55 + 双端构建与 favicon 产物通过）；`make verify-integration` 真实 MySQL + Redis **42/42**（2026-12-30 演示种子扩容后实测，scratch 库 `ld_distro_dms_seed`）。本地容器演练（T3.2b，`PLATFORM=linux/arm64`）：`/`、`/favicon.ico`、`/favicon.svg` 均 200，`/actuator/**`、`/internal/**`、`/swagger-ui/**` 经 Nginx 404，`/actuator/health/readiness` `UP`，单槽切换 5s、回滚 5s，MySQL 全量备份 + 恢复演练 27 表一致（`flyway_schema_history` 1 条 `init schema`），告警脚本正常/异常符合预期。当时未测项收窄为：真实 `192.168.0.200` 生产机部署与生产 `linux/amd64` 镜像在本机（arm64）构建、全页面深链 E2E、非 Chromium 浏览器与 `frontend-mobile` 移动端真实浏览器 E2E、真实第三方支付/打款网关，均保持 `Not measured`。

> 2026-12-30 演示种子扩容：`db/demo/demo_seed.sql` 改由 `scripts/generate-demo-seed.mjs` 确定性生成，覆盖 2 个租户（`DEMO_TENANT` 2 级 / `DEMO_TENANT_B` 3 级）、领克/极氪 4S 店商品、租户 1 480 单 + 租户 2 560 单（2026-07~2026-12，全状态订单/约 5% 逆向单/多 SKU/全状态提现与打款/10 种流水 biz_type），两租户业务数据互不重复；`make generate-demo-seed` 重新生成、`make verify-demo-seed` 校验并纳入 `make verify`；`DemoSeedSqlTest` 11/11、`DemoSeedDataMysqlRedisIntegrationTest` 4/4、`make verify` 退出码 0（后端 1226/1226）、全量集成测试 42/42 通过，详见下方 2026-12-30 验证记录。

> 2026-12-30 Issue #24 收口：已全量接入 `cxl-ai-copilot-kit`（后端起 10 模块新增 `dms-assistant`/`dms-agent`、`V1__init_schema.sql` 压平 **31 张核心表**、应用内帮助助手 L0 与外部智能体 L1 MCP/OAuth 2.1 网关、前端帮助抽屉/`/oauth/consent`/`/tenant/profile/agent-grants`/操作日志 `agent` 通道筛选、Nginx 精确透传且不劫持 `/oauth/consent`、Docker BuildKit `cxl_kit` 容器内编译）；`make verify` 退出码 0（`build-knowledge` `chunks=98 helpDocs=7 specDocs=1 routes=23 glossary=37 unsupported=0 guards=0`；Schema 31 表无漂移；后端 **1414/1414**：`dms-common` 64 + `dms-tenant-iam` 152 + `dms-distributor` 118 + `dms-order` 138 + `dms-commission` 204 + `dms-settlement` 125 + `dms-integration` 76 + `dms-assistant` 31 + `dms-agent` 86 + `dms-app` 420；`frontend-admin` Vitest 20 文件 105/105 + 构建；`frontend-mobile` 双端构建）；本地/生产 Compose `config`、`docker build --check`（带 `--build-context cxl_kit=...`）、Nginx `-t` 与 `/oauth/consent` 防劫持检查、全仓 Markdown 相对链接校验（T22 实测 203 docs / 555 links / dead=0；T23 归档后复核 203 docs / 559 links / dead=0）均通过；主计划与 26 份子任务 Spec 已归档至 `docs/exec-plans/completed/`。未测项：真实外网 LLM API 压测、本轮真实 MySQL/Redis 全量集成测试、真实 `192.168.0.200` 生产机部署与生产 `linux/amd64` 镜像本机构建、全页面深链/非 Chromium/移动端真实浏览器 E2E 与 AI 新页面真实浏览器交互验证，均保持 `Not measured`，详见下方 2026-12-30 验证记录。

> 2026-12-30 Issue #24 验收缺陷修复（B1–B7，Draft PR #25）：针对独立集成验收 Failing 的缺陷完成修复——High D1（宿主 `GlobalExceptionHandler` 映射 `AiException` 400..599→语义状态码与 `AgentRateLimitException` 429+`Retry-After`，返回 JSON 前清除 `PRODUCIBLE_MEDIA_TYPES_ATTRIBUTE`，SSE 端点异常返回非空 JSON）、High D-A7-02/D-A9-01（`OAuthModels.GrantView.id` 经 `GrantViewIdStringMixin` 序列化为 JSON 字符串 + `frontend-admin` `fetchImpl` 复用 `parseJsonPreservingIds` 双保险）、Medium D2/D-A8-01（`DmsPrincipalResolver.resolvePlatform()` `superScope=false`，平台端 audience 严格隔离）、Low-1/Low-2（前后端业务域中文标签统一 + 已授权应用表格列宽 1100px ≤ 1145px）、Low-4（`DistributorReadFacadeImpl` 改 MyBatis-Plus `selectPage` 标准分页，文件 0 处 `.last(`）；B6 新增双 Advice 共存回归（400/401/403/404/429 非 500、SSE 非空 JSON、平台 0 `/tenant/*` 路由与 0 TENANT 文档块、19 位 `grant.id` 字符串）；B7 全量门禁 `make verify` 退出码 0，后端 10 模块 **1426/1426**（`dms-common` 64 + `dms-tenant-iam` 152 + `dms-distributor` 118 + `dms-order` 138 + `dms-commission` 204 + `dms-settlement` 125 + `dms-integration` 76 + `dms-assistant` 33 + `dms-agent` 87 + `dms-app` 429），`frontend-admin` Vitest 20 文件 **109/109** + 构建，`frontend-mobile` 双端构建通过，Schema 31 表无漂移、`verify-demo-seed` 一致、知识包 `chunks=98 helpDocs=7 specDocs=1 routes=23 glossary=37 unsupported=0 guards=0`；**状态：已修复并通过门禁；后续 R0–R9 定向复测判定 Passing，F1 修复后 F1-A 独立集成验收判定 Passing（真实隔离环境闭环）**，主计划与 7 份 Spec（B1–B7）已归档至 `docs/exec-plans/completed/`。

## 当前基线

| 维度 | 状态 | 当前证据 |
| --- | --- | --- |
| 产品验收 | Issue #24 独立集成验收 **Passing**（定向复测 R0–R9：424 断言 420 PASS / 4 FAIL 为 R5 Low 口径观察，0 Blocker/High/Medium；R5 Low 口径观察已由 F1 修复关闭（停用租户 AI 入口 `401→403/40302`，提交 `26c923a`，`make verify` 退出码 0 后端 1431/1431，F1-A 独立集成验收判定 Passing（93 项 92 PASS / 1 FAIL 为 RB12 低危口径观察，真实隔离环境 5 个 AI 入口停用租户 403/40302 实测闭环、集成测试 43/43、环境销毁 0 残留），详见 `docs/exec-plans/completed/2026-12-30-cxl-ai-copilot-kit-suspended-tenant-403-fix.md` 与 `docs/exec-plans/completed/2026-12-30-cxl-ai-copilot-kit-suspended-tenant-403-acceptance.md`）；首轮 Failing 的 High D1、High D-A7-02/D-A9-01、Medium D2/D-A8-01 与 Low-1/Low-2/Low-4 已在真实 MySQL 8.0 + Redis 7 + 无痕 Chromium 隔离环境验证闭环；首轮记录 A0–A10 Failing 220 PASS / 22 FAIL 保留归档；修复 B1–B7 后 `make verify` 退出码 0 后端 1426/1426、`frontend-admin` 109/109）；历史 Passing（IAM + distributor + dms-order + dms-settlement + dms-integration + dms-commission + Issue #9 查询与受控导出 + Issue #11 frontend-admin 二次复测通过）/ Baseline（其余业务域） | `dms-tenant-iam` 已通过平台端/租户端/安全红线真实 HTTP 端到端独立验收（R1–R4 共 78 项断言全过）；`dms-distributor` 已通过 Codex A3–A6 真实 HTTP/DB 端到端验收（A3 29/29 + A4 35/35 + A5 43/46 + A6 30/30 = 137 项有效业务断言全绿，0 产品缺陷；A5 唯一 3 项差异为 `affectedSubtreeCount` 含被移节点本身，与代码/单测/接口注释一致）；`dms-order` 已完成 A1–A10 独立集成验收 -> D1–D4 修复 -> R1–R5 定向复测闭环：独立 HTTP 黑盒累计 **132/132 PASS**（R3 32/32 + A5 25/25 + A6 38/38 + A7 37/37），**0 遗留缺陷**，判定 **Passing**，见下方验证记录；`dms-settlement` 已完成 A1–A10 独立集成验收 -> D1 修复 -> R1 定向复测闭环：独立 HTTP/DB 黑盒累计 **376/376 PASS**（A4 66/66 + A5 79/79 + A6 67/67 + A7 104/104 + A8 60/60）、`dms-settlement` 单测 107/107、`dms-app` 4 门禁 25/25、`make verify-integration` 25/25、全量后端测试 824/824，**0 遗留缺陷**，判定 **Passing**，见下方验证记录；`dms-integration` 已完成 A1–A10 独立集成验收 -> D1 修复 -> R1 定向复测闭环：累计黑盒断言 **260/260 全部通过**，**0 遗留缺陷**，最终判定 **Passing**，验收计划已归档，见下方验证记录；`dms-commission` 已完成 A1–A9 独立集成验收：累计黑盒断言 **449/449 PASS**（A4 124 + A5 77 + A6 163 + A7 40 + A8 45），**0 阻断/高危/中危缺陷**，最终判定 **Passing**，3 项观察已于 2026-12-28 修复并通过全量回归，且经 Codex R1 定向复测正式关闭（0 遗留缺陷），验收计划已归档，见下方验证记录；Issue #9 / `013` 业务时间补齐、统一查询与双端受控 CSV 导出已随 `feat/document-query-csv-export` 完成全量后端单测、真实 MySQL/Redis 集成验证与独立集成验收（`make verify-backend` 1205/1205、`make verify-integration` 38/38、独立黑盒 A1–A5 累计 **197/197 PASS**，0 阻断/高危/中危缺陷，详见下方验证记录）；`frontend-admin` 已完成 Issue #11 独立集成验收与二次复测：首轮验收 104 PASS / 6 FAIL / 7 未测并捕获 8 项缺陷（B1/M2/M3/M1/M4/L1/L2/L3），修复后二次复测 **129 PASS / 0 FAIL、0 新增缺陷、5 项非阻断观察**，判定 **Passing**（复测计划已归档至 `docs/exec-plans/completed/2026-12-29-frontend-admin-retest-acceptance.md`）；前端 `make verify-frontend` 已于 2026-12-29 通过（Vitest 9 文件 55/55、双端构建成功）；2026-12-29 `feat/frontend-element-plus`（Issue #13）完成 `frontend-admin` 组件库迁移至 Element Plus，基础范围 `make verify-frontend` 与浏览器核心页面冒烟通过（见下方验证记录），不涉及后端业务验收变更；同日完成 Issue #13 独立集成验收（隔离环境 MySQL:18701 / Redis:18702 / 后端:18703 / 前端:18704，7 个 `codex` 子任务只验不改源码，验收后环境已销毁，验收计划归档至 `docs/exec-plans/completed/2026-12-29-frontend-element-plus-acceptance.md`）：A1.1–A2.2 合计 **317 项断言：316 PASS / 1 FAIL（Low 非阻断）**，**0 阻断/高危/中危缺陷**，判定 **Passing**（1 项 Low 为迁移引入的 `RuleOverrideSection` 覆盖抽屉层级序号输入框 padding 缺失，1 项 Low 为基线既有的结算账户详情抽屉未用 `el-descriptions`，非回归）；随后经 `codex` 独立闭环复测（R1.1/R1.2 只读真实浏览器，R2 门禁，隔离环境 `:18701`–`:18704` 已销毁，复测计划归档至 `docs/exec-plans/completed/2026-12-29-frontend-element-plus-bugfix-retest-acceptance.md`）：**75/75 PASS**（R1.1 30 + R1.2 45），0 缺陷，2 项 Low 均确认修复（`.entry-row`/`.chain-row` padding 10px、输入内宽 42px；`el-descriptions` 2 列带边框、4 项标签、无死样式），判定 **Passing**；全页面深链 E2E、非 Chromium 浏览器与移动端真实浏览器 E2E 为 `Not measured` |
| 自动化测试 | Passing | 2026-12-30 F1 停用租户 403 修复（代码提交 `26c923a`）：`make verify` 退出码 0，后端 10 模块 **1431/1431**（`dms-common` 64 + `dms-tenant-iam` 152 + `dms-distributor` 118 + `dms-order` 138 + `dms-commission` 204 + `dms-settlement` 125 + `dms-integration` 76 + `dms-assistant` 33 + `dms-agent` 89 + `dms-app` 432，0 failures/errors/skipped；含 F1 定向用例 `DmsPrincipalResolverTest` 7 + `DmsAgentTokenAuthenticatorTest` 11 + `DmsAgentToolRestControllerTest` 4 + `AssistantSecurityAndOfflineTest` 9 + `AgentMcpOAuthSecurityTest` 9 + `GlobalExceptionHandlerTest` 15 + `DmsAgentWebMvcConfigTest` 1 共 56/56），`frontend-admin` Vitest 20 文件 **109/109** + `vite build`，`frontend-mobile` 双端构建通过；历史 2026-12-30 Issue #24 验收缺陷修复（代码基线 `7dfbc24` + B7 文档提交）：`make verify` 退出码 0，后端 10 模块 **1426/1426**（`dms-common` 64 + `dms-tenant-iam` 152 + `dms-distributor` 118 + `dms-order` 138 + `dms-commission` 204 + `dms-settlement` 125 + `dms-integration` 76 + `dms-assistant` 33 + `dms-agent` 87 + `dms-app` 429，0 failures/errors/skipped；含 B6 双 Advice 回归 `AssistantSecurityAndOfflineTest` 7 + `AgentMcpOAuthSecurityTest` 9 + `GlobalExceptionHandlerTest` 15 共 31/31），`frontend-admin` Vitest 20 文件 **109/109** + `vite build`，`frontend-mobile` 双端构建通过；当时为已修复并通过门禁、待下一轮 `codex` 定向复测闭环（后续：R0–R9 定向复测判定 Passing；F1 修复后 F1-A 独立验收判定 Passing）；历史 Issue #24 接入基线 `make verify` 退出码 0，后端 10 模块 **1414/1414**（`dms-common` 64 + `dms-tenant-iam` 152 + `dms-distributor` 118 + `dms-order` 138 + `dms-commission` 204 + `dms-settlement` 125 + `dms-integration` 76 + `dms-assistant` 31 + `dms-agent` 86 + `dms-app` 420，0 failures/errors/skipped，含 `AssistantSecurityAndOfflineTest` 5 + `AgentMcpOAuthSecurityTest` 6 共 11/11），`frontend-admin` Vitest 20 文件 105/105，`frontend-mobile` 双端构建通过；本轮未执行 `make verify-integration`，真实 MySQL/Redis 全量集成测试为 `Not measured`。历史记录：2026-12-29 当前分支 `feat/frontend-element-plus`（Issue #13 组件库迁移至 Element Plus）基础门禁 `make verify-frontend` 退出码 0（frontend-admin `pnpm type-check` + Vitest 9 files/55 tests + `vite build`，frontend-mobile `type-check` + `build:h5` + `build:mp-weixin`）；历史记录：`feat/frontend-admin-integration`（Issue #11 frontend-admin 二次独立集成复测通过 Passing，`make verify-frontend` 退出码 0）；`feat/document-query-csv-export`，Issue #9 / `013` 业务时间补齐、统一查询与双端受控流式 CSV 导出）后端 JUnit 5：`dms-common` 62 项 + `dms-tenant-iam` 146 项 + `dms-distributor` 110 项 + `dms-order` 128 项 + `dms-commission` 197 项 + `dms-settlement` 119 项 + `dms-integration` 74 项 + `dms-app` 369 项，合计 **1205/1205 通过**（2026-12-28，0 failures/errors/skipped）；2026-12-29 新增 `DemoSeedSqlTest` 4 项后 `dms-app` 373 项、全量 **1209/1209 通过**（`make verify-backend`，提交 `6048e56`，为最近一次全量后端记录）；`507ac97` 为 `DemoSeedSqlTest` 增补规则 2001 解析断言至 5 项，二次复测 R1.1 后端定向单测 **33/33** 通过（`DemoSeedSqlTest` 5 + `TenantUserServiceTest` 18 + `TenantUserControllerTest` 10），此后未复跑全量后端；`dms-common` 62 项含排序/导出时间窗、安全 CSV 写入与导出审计等新增单测；`dms-app` 369 项含 `TenantOrderControllerTest`、`DistributorOrderControllerTest`、`TenantCommissionControllerTest`、`DistributorCommissionControllerTest`、`TenantSettlementControllerTest`、`DistributorSettlementControllerTest`、`OutboxEventDispatcherTest` 10、`OutboxBridgeConsumersTest` 12、`PayoutQuerySchedulerTest` 5、`PayoutChannelConfigTest` 6、`TenantIntegrationControllerTest` 18、`OpenOrderCallbackControllerTest` 7、`OpenCallbackAuthFilterTest` 14、`CachedBodyHttpServletRequestTest` 5、`ExportRateLimiterTest` 6、`CsvExportExecutorTest` 8、`DevLoggingConfigGuardTest` 2、`DistributorWiringConfigTest` 8、`SourceArchitectureGuardTest` 4、`SchemaGateTest` 10 等；`make verify-integration` 真实 MySQL 8.0.46 + Redis 7 **38/38 通过**（DocumentTimeQuery 2 + DocumentExportSecurity 2 + Order 5 + Iam 2 + Distributor 7 + MysqlRuntime 3 + SettlementPayout 4 + CommissionOutbox 4 + SettlementLedger 4 + Integration 5）；2026-12-29 新增 `DemoSeedDataMysqlRedisIntegrationTest` 1 项后 **39/39 通过** |
| 构建与静态检查 | Passing | 2026-12-30 F1 停用租户 403 修复（代码提交 `26c923a`）：`make verify` 退出码 0（`build-knowledge` chunks=98/helpDocs=7/specDocs=1/routes=23/glossary=37/unsupported=0/guards=0；`generate-db-schema` 31 tables `sha256=244b985a17129e52e7cc35c95e87fa509a3e1a47cb01694f6bcbcba3adc961b2` 无漂移；`verify-demo-seed` 一致；`verify-backend` 10 模块 1431/1431；`verify-frontend` admin `vue-tsc` + Vitest 20 文件 109/109 + `vite build`（built in 2.67s），mobile `vue-tsc` + `build:h5`/`build:mp-weixin` 均 DONE Build complete）；历史 2026-12-30 Issue #24 验收缺陷修复（代码基线 `7dfbc24` + B7 文档提交）：`make verify` 退出码 0（`build-knowledge` chunks=98/helpDocs=7/specDocs=1/routes=23/glossary=37/unsupported=0/guards=0，`manifest.sha256=6c7e8bf53017d44d18f434616a0656f39c16057e54a6e3551e1ba138ba4678a2`；`generate-db-schema` 31 tables `sha256=244b985a17129e52e7cc35c95e87fa509a3e1a47cb01694f6bcbcba3adc961b2` 无漂移；`verify-demo-seed` 一致；`verify-backend` 10 模块 1426/1426；`verify-frontend` admin `vue-tsc` + Vitest 20 文件 109/109 + `vite build`（built in 2.59s），mobile `vue-tsc` + `build:h5`/`build:mp-weixin` 均 DONE Build complete）；全仓相对 Markdown 链接校验 `checked 221 docs, 600 relative links, dead=0`。历史 Issue #24 接入：`make verify` 退出码 0（`build-knowledge` chunks=98/helpDocs=7/specDocs=1/routes=23/glossary=37/unsupported=0/guards=0，`manifest.sha256=6c7e8bf53017d44d18f434616a0656f39c16057e54a6e3551e1ba138ba4678a2`；`generate-db-schema` 31 tables `sha256=244b985a17129e52e7cc35c95e87fa509a3e1a47cb01694f6bcbcba3adc961b2` 无漂移；`verify-demo-seed` 一致；`verify-backend` 10 模块 1414/1414；`verify-frontend` admin `vue-tsc` + Vitest 20 文件 105/105 + `vite build`，mobile `vue-tsc` + `build:h5` + `build:mp-weixin`）；`docker compose -f deploy/local/docker-compose.yml config` 与 `docker compose --env-file deploy/prod/single-node/.env.example -f deploy/prod/single-node/docker-compose.yml config` 均退出码 0；`docker build --check --build-context cxl_kit=... -f deploy/docker/backend.Dockerfile .` 与 `web.Dockerfile` 均退出码 0（`Check complete, no warnings found.`；裸命令缺 `--build-context` 会因 `cxl_kit: pull access denied` 退出 1，属 BuildKit 固有限制）；Nginx 模板 `nginx -t` `syntax is ok`/`test is successful`，容器内 `/` 200、`/oauth/consent` 返回本地 SPA `index.html` 200、`/oauth/token` 反代上游 502；全仓相对 Markdown 链接 `checked 203 docs, 555 relative links, dead=0`。历史记录：2026-12-29 `feat/frontend-element-plus` `make verify-frontend` 退出码 0（`frontend-admin` vue-tsc + Vitest 9 文件 55/55 + vite build；`frontend-mobile` type-check + H5 + mp-weixin build），`rg -n 'ant-design-vue|@ant-design|<a-|\.ant-' frontend-admin/src` 0 命中；历史记录：2026-12-29 Issue #11 `make verify-frontend` 退出码 0（见二次复测 R1.1 与 F2.1）；2026-12-28 `make verify-backend`（Maven 8 模块编译 + 1205 项测试）通过；历史 R1 确认 `dms-integration` 修复未改 POM，JDK 21 重新打包 63M 可执行 JAR `/tmp/dms-app-int-retest.jar`（`Main-Class: org.springframework.boot.loader.launch.JarLauncher`） |
| 数据与 schema 一致性 | Passing（Schema 31 表无漂移；A0 已在真实 MySQL 8.0 完成 31 表建表与 demo_seed 导入，Redis 7 DB0/DB1 实测） | 2026-12-30 Issue #24：Flyway `V1__init_schema.sql` 压平为 **31 张核心表**（新增 `ai_assistant_session`、`ai_assistant_message`、`agt_oauth_client`、`agt_oauth_grant` 与 `tnt_user.token_version` 列，`agt_oauth_client` 含白名单约束），`make generate-db-schema` 生成 `docs/generated/db-schema.md` 无漂移（`sha256=244b985a17129e52e7cc35c95e87fa509a3e1a47cb01694f6bcbcba3adc961b2`），`SchemaGateTest` 与 `SourceArchitectureGuardTest` 随门禁通过；本轮未执行真实 MySQL/Redis 全量集成测试（`make verify-integration`），真实建表与运行时 schema 复验为 `Not measured`。后续：F1-A 独立验收已在真实隔离 MySQL 8.0 + Redis 7 完成 Flyway V1 31 表建表、demo_seed 1040 单导入与独立库集成测试 **43/43**（`mvn -pl dms-app -am test -Dgroups=integration`）。历史记录：Flyway `V1__init_schema.sql` 共 26 张表（含 Issue #9 新增业务时间列与复合索引），`make generate-db-schema` 生成 `docs/generated/db-schema.md` 无漂移（`sha256=c196515b39b3075dac7d5704cafe11336f58495457e1f12678e91a52aa5a0592`，同时包含 `stl_ledger_entry.biz_type` 的 `MANUAL_CLEARANCE` 注释与 `int_channel_config.uk_channel_app_key(channel_type, app_key, delete_token)` 唯一键），`SchemaGateTest` 10/10 通过；`make verify-integration` 在真实 MySQL 8.0.46 + Redis 7 上 **39/39 通过**（原 38 项含 `MysqlRuntimeIntegrationTest` 3/3 运行时 schema 复验、`DocumentTimeQueryMysqlRedisIntegrationTest` 2/2 与 `DocumentExportSecurityMysqlRedisIntegrationTest` 2/2，另新增 `DemoSeedDataMysqlRedisIntegrationTest` 1/1 验证演示种子幂等与账户/流水一致性），26 张表真实建表与迁移无偏差。 2026-12-30 演示种子扩容后：`DemoSeedSqlTest` 11/11、`DemoSeedDataMysqlRedisIntegrationTest` 4/4（真实 MySQL 8.0 + Redis，scratch 库 `ld_distro_dms_seed`），全量集成测试 42/42、`make verify` 退出码 0（后端 1226/1226），详见下方 2026-12-30 验证记录。历史记录保留：主分支 A1 实测 26 张 InnoDB 用户表（含 `dst_distributor.password_hash varchar(128) NULL`、`cmn_event_consume_log`、`uk_tenant_consumer_event` 唯一键）、连续两次 `make demo-up` 退出码 0、`demo_seed.sql` 二次幂等无报错且 `DEMO_TENANT` 中文名“演示品牌租户” `utf8mb4` 无乱码、`stl_account` 负余额 `CHECK` 约束通过；集成分支 A1 实测含 `uk_channel_app_key` 唯一键的 26 表建表与 `:18300/actuator/health` 探针 |
| 安全与隐私 | Passing（IAM 三通道 + distributor 安全红线 + distributor PII 加密/审计实测 + dms-settlement PII 防泄露回归 + dms-integration D1 关闭实测 + 受控 CSV 导出安全实测 + Issue #11 前端受控导出与 RBAC 复测 + Issue #24 助手双通道隔离/代表授权与秒级熔断核心回归；Issue #24 独立验收 Failing 缺陷已修复并通过 `make verify` 门禁：D1 异常语义状态码 400/401/403/404/429、D-A7-02/D-A9-01 19 位 grant id 字符串序列化与前端双保险、D2 平台端 audience 严格隔离；2026-12-30 定向复测 R2/R3/R4/R5/R6/R7/R8 在真实隔离环境验证闭环：异常语义 400/401/403/404/429 非 500、平台 API 与浏览器 0 `/tenant/*` 路由/0 TENANT 文档、19 位字符串 `grant.id` 无损撤销、Agent 工具 429+`Retry-After: 60`、熔断与 RBAC 实时回收；R5 原本 4 条停用租户 401 vs 403 Low 口径观察已由 F1 修复关闭：停用租户 `/api/assistant/suggestions`、`/api/assistant/chat/stream`、`/mcp`、`/api/agent/tools/**` 统一返回 `403/40302` 非空 JSON，无效/过期/撤销/停用账号仍 `401`，单测 `DmsPrincipalResolverTest` 7、`DmsAgentTokenAuthenticatorTest` 11、`AgentMcpOAuthSecurityTest` 9、`AssistantSecurityAndOfflineTest` 9、`DmsAgentWebMvcConfigTest` 1 覆盖，提交 `26c923a`；F1-A 独立集成验收判定 Passing（93 项 92 PASS / 1 FAIL 为 RB12 Low 口径观察 O-F1A-01，5 个入口停用租户 403/40302 实测闭环、无效/撤销/停用账号仍 401、RBAC 仍 403、集成测试 43/43，隔离环境销毁 0 残留）） | 2026-12-30 Issue #24 验收缺陷修复核心安全回归（Mock/测试配置，`dms-app` 内 `AssistantSecurityAndOfflineTest` 7/7 + `AgentMcpOAuthSecurityTest` 9/9 + `GlobalExceptionHandlerTest` 15/15；B4 `dms-assistant` `KnowledgeSearchServiceAudienceIsolationTest` 覆盖平台端 0 `/tenant/*` 路由与 0 `TENANT` 文档块；`DmsPrincipalResolver.resolvePlatform()` `superScope=false`；`GrantViewIdStringMixinTest` 验证 19 位 id 输出 `"2138183355545260034"`；`DistributorReadFacadeImpl` 0 处 `.last(`）；历史 2026-12-30 Issue #24 核心安全与协议回归（Mock/测试配置，`dms-app` 内 `AssistantSecurityAndOfflineTest` 5/5 + `AgentMcpOAuthSecurityTest` 6/6）：租户/平台双通道 audience 隔离、站内链接白名单过滤、分销商与匿名拒绝、伪造 `X-Tenant-Id` 不串租、未配 API Key 走 `OFFLINE_SEARCH`、限流 `429 + Retry-After`、`assistant-tools` 强制为空；`/.well-known/*` 发现 → 受控 DCR（白名单与非法回调拒绝）→ `/oauth/authorize` 部分业务域授权 → PKCE S256 `/oauth/token` → `/mcp` 与 `/api/agent/tools` 主链路、跨租户隔离与跨租户 grantToken 拒绝、平台超管/分销商拒绝、单应用撤销/改密 `token_version`/账号停用/租户停用秒级熔断、PII 脱敏与 `cmn_audit_log`（`channel='agent'`）审计断言；Nginx 模板验证 `/oauth/consent` 走本地 SPA 不被反代劫持，`/oauth/token` 反代上游；真实外网 LLM 压测与真实浏览器 AI 界面交互为 `Not measured`。历史：三通道 Sa-Token 隔离、Fail-Closed `TenantContext`、防伪造 `X-Tenant-Id`、租户 `SUSPENDED` 即时拦截（`40302`）、RBAC 枚举权限、AES-256-GCM PII 加密与盲索引、明文解密 `SECURITY_AUDIT` 日志零明文泄露、5 次失败锁定（`40102`）与禁用/改密即时踢下线均已通过自动化回归与真实 HTTP 端到端实测；`dms-settlement` 收款 PII 编解码/脱敏、`payee-plaintext` 权限与审计、资金并发锁与乐观锁冲突 `409` 已由单测与集成测试覆盖，A7 三渠道 PII 加密/脱敏/`PII_DECRYPT` 权限与日志审计 104/104 PASS（日志 5 条 `AUDIT payee_plaintext_viewed`，0 明文/Token 泄露）、A8 跨租户/伪造 `X-Tenant-Id`/跨通道/RBAC/停用冻结 60/60 PASS；D1 已修复并经 R1 定向复测关闭：`PayoutExecutionService.java` 全文 0 处 `ex.getMessage()`/`getLocalizedMessage()` 写入 WARN 日志、入库 `failMessage` 或返回响应体，`PayoutExecutionServiceTest` 13 项（含新增 PII 防泄露回归覆盖 submitPayout/queryPayout/reconcileSingleCandidate 三条异常路径）与 `dms-settlement` 107/107 单测 PASS；A6 实测 30/30 PASS：伪造 `X-Tenant-Id` 0 串租、三通道隔离 403、未登录白名单收紧 401、租户 `SUSPENDED` 即时 `40302` 与恢复 200；静态检查 0 处 `${}` SQL 拼接、0 处跨模块表/包引用、0 处明文 PII 日志；`/api/open/**` HMAC 回调验签/防重放/渠道密钥加密存储与租户停用拦截已通过 `dms-integration` 单元测试、真实 MySQL/Redis `IntegrationMysqlRedisIntegrationTest` 5/5 与独立验收 A7 实测（篡改/错误签名/缺头/超窗/未知及停用渠道均 401 且 0 回调日志、1MB 超限 400、Redis Nonce TTL 600s/重放 401、密钥轮换立即生效、租户停用 40302 与恢复 200、明文密钥 0 泄露且 0 堆栈）；D1 已关闭：R1 在 `dev` profile 下严格扫描 `/tmp/dms-r1.log`，`plainSecret`/`newSecret`/`cipher_old`/`cipher_new` 各出现 0 次、`ChannelConfigMapper` 的 `==> Parameters:` 0 行、未捕获异常堆栈 0 行；Issue #9 / `013` 受控 CSV 导出安全机制已由真实 MySQL/Redis + HTTP 集成测试覆盖（`DocumentExportSecurityMysqlRedisIntegrationTest` 2/2：租户缺 `export:execute` 403、租户/分销商数据隔离、冻结分销商 403 `40305`、分销商访问租户导出 403、缺时间窗/跨度超 93 天 400、超行数上限 422/`42219` 且无残缺 CSV、真实 Redis 限流 429 + `Retry-After`、UTF-8 BOM、RFC-4180 转义、公式注入前置单引号、金额元/比例百分比、提现导出 0 明文 PII；独立验收 A4 52/52 + A5 42/42 复验权限隔离、限流与 CSV 安全）；Issue #15 T3.2b 容器实测：Nginx `:10020` 对 `/actuator/health`、`/internal/health/liveness`、`/swagger-ui/index.html` 均返回 404，`/internal/health/readiness` 仅内部 `127.0.0.1:18080` 可达（`data.status=READY`，db/redis/diskSpace/ping/ssl UP），生产编排中 MySQL/Redis 零宿主机端口暴露；`/favicon.ico`、`/favicon.svg` 均 200；Issue #11 二次复测 R2.1/R2.2 已验证：未点查询直接按实时草稿导出（空时间/超 93 天 0 请求预检）、真实 429 + `Retry-After` 倒计时、低权限账号菜单仅 12 项授权项且直访 `/tenant/system/roles`、`/users` 跳 `/403`、接口 403/40300，临时账号与角色删除零残留；全页面深链 E2E、非 Chromium 浏览器与移动端真实浏览器 E2E 仍为 `Not measured` |
| 可靠性与运维 | Passing（本地容器仿真、单槽发布/回滚、备份恢复与告警演练已实测）/ Baseline（真实生产机未部署） | 2026-12-29 T3.2b 本地隔离 Docker（原生 `PLATFORM=linux/arm64`）实测：`make docker-build TAG=...` 生成 `dms-app`/`dms-web` 不可变镜像，`release-local.sh latest` 拒绝（exit 1）；生产编排 4 容器 healthy，`http://127.0.0.1:10020/`、`/favicon.ico`、`/favicon.svg` 均 200，`/actuator/health`、`/internal/health/liveness`、`/swagger-ui/index.html` 经 Nginx 404，`/actuator/health/readiness` 200 且 `{"status":"UP"}`，`/internal/health/readiness` `data.status=READY`（db/redis/diskSpace/ping/ssl 均 UP），`dms-app` 日志含 `"traceId"` 结构化 JSON（Sa-Token 启动 banner 4 行为非 JSON 文本）；端口收敛仅 `dms-web` `0.0.0.0:10020->80`、`dms-app` `127.0.0.1:18080->8080`，MySQL/Redis 零宿主机暴露；单槽切换 `smoke-t2` 实测 5s（≤30s，MySQL/Redis 容器 ID 与 StartedAt 未变），`--rollback` 实测 5s 恢复且 `/`、`/favicon.ico`、`/favicon.svg` 均 200；`backup-mysql.sh full` 生成 `.sql.gz` + `.sha256` + `last_full_success`，`binlog` 副本 `copied=2 skipped=0`，`restore-mysql.sh --full --target-db dms_restore_drill` 校验和 OK 且源库/恢复库均 27 表、`flyway_schema_history` 均 1 条 `init schema success=1`、27 表中 26 表 `CHECKSUM TABLE` 一致（`shedlock` 运行中锁时间戳差异为预期）；`ops-alert.sh` 正常退出码 0，模拟异常退出码 1 并写入告警日志；演练后容器/镜像/临时目录已清理、10020/18080 无监听。历史：本地 Colima + `docker-compose.demo.yml` + `make demo-up` 连续两次退出码 0，MySQL 8.0.46 + Redis 7 就绪，`/internal/health/*`、`/actuator/health` 实测通过；真实 `192.168.0.200` 生产机部署与生产 `linux/amd64` 镜像本机构建为 `Not measured` |
| 体验与无障碍 | Baseline（真实浏览器核心链路与迁移后基础冒烟已实测；Issue #24 AI 新页面真实浏览器交互已实测：A8 39 PASS / 1 FAIL（Medium D-A8-01 平台路由卡片越界）、A9 21 PASS / 1 FAIL（High D-A9-01 撤销失败）、0 pageerror；2026-12-30 定向复测真实浏览器验证闭环：R7 79 PASS / 0 FAIL（平台 0 `/tenant/*` 路由卡片/正文链接/TENANT 文档、点击路由不跳 `/tenant/login`、租户离线 SSE 与反馈持久化、0 pageerror）、R8 33 PASS / 0 FAIL（`/oauth/consent` 5 域中文标签与后端一致、1440×900 表格 `scrollWidth=1145 <= clientWidth=1145` 状态/操作列无遮挡、19 位 grant.id 浏览器无损撤销 200 且旧 Token 401、操作日志 `agent` 筛选、0 console.error/pageerror/5xx）） | 2026-12-29 `feat/frontend-element-plus` 迁移后 Orca 内置浏览器基础冒烟全 PASS（平台端/租户端登录与工作台、租户管理表格与抽屉、单据筛选栏与导出预校验、分销商详情树与明文、高危确认弹窗），控制台 0 error/warning，实测 `body` 背景 `#F5F5F7`、`--el-color-primary` `#0071e3`；历史 Issue #11 核心链路与 Issue #13 独立验收/闭环复测均已完成 Chromium 真实浏览器验证；无障碍专项、非 Chromium 浏览器、深色模式（非目标）、全页面深链 E2E 与 `frontend-mobile` 移动端真实浏览器 E2E 为 `Not measured` |
| 文档完整性 | Passing | 术语表（含 IAM 平台超管/租户运营账号/权限点及分润/结算/集成与 AI 术语）、架构、16 份 ADR（`001`~`015`，含两份并列 `011-` 与运维基线 `014-ops-baseline-and-single-node-deployment.md`、AI 基础库接入 `015-cxl-ai-copilot-kit-integration.md`；其中包括 `008` IAM 认证授权与 Fail-Closed 租户上下文、`009` 分销商认证/层级治理/归因快照与自动晋升设计、`010` 订单生命周期/归因快照/逆向分摊/自包含 Outbox 设计、`011` 结算账户四桶账本/提现审批/两阶段非事务打款/超时查单与人工核销设计、`011` 外部集成防腐层开放回调验签幂等/渠道密钥治理/打款 SPI 设计、`012` 分润规则应用层/Redis 规则缓存/双端只读与试算 API/事件乱序防护及全仓 Outbox 异步闭环设计、`013` 业务单据时间补齐/统一查询契约与双通道受控导出设计、`015` 全量接入 `cxl-ai-copilot-kit` 的 10 模块薄适配/L0-L1 分层/31 表基线与 OAuth 2.1 秒级熔断设计）、核心业务流程、安全与可靠性文档已全部对齐无冲突；`dms-order`、`dms-settlement`、`dms-integration` 与 `dms-commission` 实现计划及 `dms-commission` 验收计划均已归档至 `docs/exec-plans/completed/`；Issue #9 / `013` 执行计划 `2026-12-28-document-query-and-export.md`（含 `handoff-t7.md` 与子任务规格目录）与独立验收计划 `2026-12-28-document-query-and-export-acceptance.md` 均已归档至 `docs/exec-plans/completed/`；Issue #11 `frontend-admin` 独立验收计划 `2026-12-29-frontend-admin-acceptance.md` 与子任务规格目录 `2026-12-29-frontend-admin-acceptance-specs/`（A1.1–A2.2 共 8 份）已归档至 `docs/exec-plans/completed/`；Issue #11 验收缺陷修复计划 `2026-12-29-frontend-admin-acceptance-bugfix.md` 与子任务规格目录 `2026-12-29-frontend-admin-acceptance-bugfix-specs/`（F1.1–F2.1 共 7 份）已归档至 `docs/exec-plans/completed/`；Issue #11 `frontend-admin` 二次独立集成复测计划 `2026-12-29-frontend-admin-retest-acceptance.md` 与子任务规格目录 `2026-12-29-frontend-admin-retest-acceptance-specs/`（R1.1–R2.2 共 6 份）已归档至 `docs/exec-plans/completed/`（最终判定 Passing）；`docs/FRONTEND.md`、`docs/DESIGN.md` 与本文档已同步 Issue #11 实现、修复、复测与遗留观察，`docs/exec-plans/tech-debt-tracker.md` 已登记 O1–O5；2026-12-29 `feat/frontend-element-plus`（Issue #13）已同步 `docs/design-docs/004-tech-stack-and-infrastructure.md`、`docs/FRONTEND.md`、`docs/DESIGN.md`、`AGENTS.md` 与本文档为 Element Plus 表述并登记 T3.2 验证记录，执行计划 `2026-12-29-frontend-element-plus-migration.md` 与子任务规格目录 `2026-12-29-frontend-element-plus-migration-specs/`（T0–T3.3 共 20 份）已归档至 `docs/exec-plans/completed/`；2026-12-29 Issue #15 运维基线与文档一致性：新增 ADR `014` 并在 `docs/design-docs/index.md` 登记，`docs/RELIABILITY.md`、`docs/SECURITY.md`、`ARCHITECTURE.md`、`README.md`、`AGENTS.md`、`docs/PRODUCT_SENSE.md`、`docs/product-specs/index.md`、`docs/references/*` 与 `docs/exec-plans/tech-debt-tracker.md` 已对齐；主计划 `2026-12-29-ops-baseline-favicon-and-doc-consistency.md` 与子任务规格目录 `2026-12-29-ops-baseline-favicon-and-doc-consistency-specs/`（T1.1–T3.3 共 14 份）已归档至 `docs/exec-plans/completed/`，`TD-002` 已置为 `Resolved`；2026-12-30 Issue #24 已同步 ADR `015`、`ARCHITECTURE.md`、`AGENTS.md`、`GLOSSARY.md`、`docs/SECURITY.md`、`docs/FRONTEND.md`、`docs/DESIGN.md`、`docs/RELIABILITY.md` 与本文档，主计划 `2026-12-30-cxl-ai-copilot-kit-integration.md` 与子任务规格目录 `2026-12-30-cxl-ai-copilot-kit-integration-specs/`（T01–T23 共 26 份）已归档至 `docs/exec-plans/completed/`；Issue #24 验收缺陷修复计划 `2026-12-30-cxl-ai-copilot-kit-acceptance-bugfix.md` 与子任务规格目录 `2026-12-30-cxl-ai-copilot-kit-acceptance-bugfix-specs/`（B1–B7 共 7 份）、首轮验收计划 `2026-12-30-cxl-ai-copilot-kit-acceptance.md` 与 9 份 Spec、定向复测计划 `2026-12-30-cxl-ai-copilot-kit-retest-acceptance.md` 与 8 份 Spec、F1 修复计划 `2026-12-30-cxl-ai-copilot-kit-suspended-tenant-403-fix.md` 及 F1-A 独立验收计划 `2026-12-30-cxl-ai-copilot-kit-suspended-tenant-403-acceptance.md` 与 1 份 Spec 均已归档至 `docs/exec-plans/completed/`，`TD-007` 已置为 `Resolved`，`docs/exec-plans/active/` 仅余 `.gitkeep`

## 验证记录

```text
Date: 2026-12-30
Commit: 6e904e0 + working tree (Issue #24 F1 停用租户 403/40302 修复独立集成验收 F1-A)
Checks:
- 环境：隔离 MySQL 8.0 `:18801`（Flyway V1 31 表 + demo_seed 1040 单 + 临时租户 `ACC_AI_F1_T`(930) 与 `f1_admin`/`f1_member`/`f1_low`/`f1_user_t1`、角色 `F1_ADMIN`/`F1_LOW_RBAC`）、Redis 7 `:18802`、主后端 `:18803`（prod profile，离线 BM25，`MOBILE_HMAC_SALT` 对齐 demo 种子）；readiness 200、`/.well-known/oauth-authorization-server` 200、平台管理员/f1_admin/分销商 T1 登录 200
- 独立集成验收（F1-A，`codex` 只读黑盒，合计 93 项 92 PASS / 1 FAIL）：
  -> 静态与边界审计 8/8 PASS（diff 18 文件全在 dms-assistant/dms-agent/dms-app/docs、kit 零脏改动、resolver 抛 TENANT_SUSPENDED、GlobalExceptionHandler 清 PRODUCIBLE_MEDIA_TYPES 并返回 JSON、rejectSuspendedTenant 仅验签合法 Token 后查租户、拦截模式 /mcp /mcp/** /api/agent/tools/**、无敏感明文、文档一致）
  -> 运行期黑盒 85 项：84 PASS / 1 FAIL（基线 13/13、停用租户 403/40302 10/10、无效凭据与跨通道 23/23、恢复与账号停用 12/12、RBAC 与恢复基线 11/1、恢复后撤销 401 5/5、清理零残留 10/10）
  -> 重点：`/api/assistant/suggestions`、`/api/assistant/chat/stream`（Accept: text/event-stream）、`/mcp`、`GET /api/agent/tools`、`POST /api/agent/tools/dms_search_orders` 在租户 SUSPENDED 下全部 HTTP 403 + `application/json` 非空 87 字节 + `code=40302`「租户已停用」，无 401/500/406/空体、对应 traceId 无 ERROR/Unhandled 堆栈
  -> 防过度拦截：停用租户下无 Authorization/畸形 Bearer/随机串/篡改签名 JWT 调 `/mcp` 与 `/api/agent/tools*` 均 401 `invalid_token`；`/api/assistant/suggestions` 匿名/随机/畸形 Bearer 均 401；停用账号 f1_member Agent Token 与助手会话 401；平台/分销商跨通道不回归；`DEMO_TENANT` 的 f1_user_t1 正常签发 Agent Token `/mcp tools/list` 200
  -> RBAC：f1_low 仅 distributor:read 角色调用 dms_search_orders REST 403/40300（非 500）、dms_search_distributors 200；恢复 ACTIVE 后 f1_admin 重新登录与重签 Token 200，停用前旧 Agent Token 仍 401
  -> 唯一 FAIL = RB12：停用前签发的 f1_admin 助手会话（Sa-Token）在租户恢复 ACTIVE 后 suggestions 返回 200（Spec 字面预期 401）——裁决 Low 口径观察 O-F1A-01：停用仅递增 token_version（Agent JWT 秒级失效），未 kickout Sa-Token；停用期间已被 403/40302 拒绝，恢复后按既有 ADR 008 设计恢复访问，非 F1 引入缺陷
- 独立库回归：`mvn -B -ntp -pl dms-app -am test -Dgroups=integration -Ddms.test.excludedGroups=none`（DB `ld_distro_dms_it` + Redis DB2）→ 43/43 `BUILD SUCCESS`（exit=0）
- 汇总判定：**Passing**（0 Blocker / 0 High / 0 Medium）
- 隔离环境清理（2026-12-30 17:43）：停止 `:18803` 进程（ps 残留 0）；删除 `ld-distro-dms-aif1-mysql`、`ld-distro-dms-aif1-redis` 容器与 `/private/tmp/dms-aif1`；端口 18801–18805/8080 0 监听、`docker ps -a` 无 aif1/aiacc/airetest 容器
Result: Passing（F1-A 93 项 92 PASS / 1 FAIL Low 口径观察；F1 停用租户 403/40302 五个入口实测闭环，集成测试 43/43）
Scope:
- Issue #24 / Draft PR #25 F1 停用租户 403 修复后的独立集成验收与收口；只读验收（仅 Spec 记录），协调员更新计划/Spec/QUALITY_SCORE/AGENTS/PLANS 并销毁环境
Unverified / failing:
- RB12 低危口径观察 O-F1A-01：停用前签发的人类会话在租户恢复后仍可访问（未 kickout），如需停用即踢下线另立需求
- 未测：过期 JWT 真实环境构造（无签名密钥；篡改签名覆盖 parseAndVerify 失败路径，过期分支由 DmsAgentTokenAuthenticatorTest 覆盖）、真实 `make verify` 与前端/浏览器验证不在本任务范围
- 观察：DCR 无客户端删除 API（`dcr_2138208402322321410` 随环境销毁）；对应 Spec 过程证据（run2.log/evidence.json）已随环境销毁，结论回写 Spec
```

```text
Date: 2026-12-30
Commit: 26c923a (F1 停用租户 403/40302 代码与测试提交) + 文档提交
Checks:
- 定向测试（修复前失败确认）：
  export JAVA_HOME=/opt/homebrew/opt/openjdk@21 PATH="/opt/homebrew/opt/openjdk@21/bin:$PATH"
  mvn -B -ntp -pl dms-assistant,dms-agent,dms-app -am test -Dtest='DmsPrincipalResolverTest,DmsAgentTokenAuthenticatorTest,AssistantSecurityAndOfflineTest,GlobalExceptionHandlerTest' -Dsurefire.failIfNoSpecifiedTests=false
  -> 修复前 BUILD FAILURE：DmsPrincipalResolverTest.suspendedTenantSignalsForbiddenTenantSuspendedError: Expecting code to raise a throwable（停用租户仍返回 Optional.empty）
- 定向测试（修复后）：
  mvn -B -ntp -pl dms-assistant,dms-agent,dms-app -am test -Dtest='DmsPrincipalResolverTest,DmsAgentTokenAuthenticatorTest,DmsAgentToolRestControllerTest,AssistantSecurityAndOfflineTest,AgentMcpOAuthSecurityTest,GlobalExceptionHandlerTest' -Dsurefire.failIfNoSpecifiedTests=false
  -> BUILD SUCCESS：dms-assistant 7/7、dms-agent 15/15（DmsAgentTokenAuthenticatorTest 11 + DmsAgentToolRestControllerTest 4）、dms-app 33/33（GlobalExceptionHandlerTest 15 + AssistantSecurityAndOfflineTest 9 + AgentMcpOAuthSecurityTest 9）
  mvn -B -ntp -pl dms-app -am test -Dtest='DmsAgentWebMvcConfigTest' -Dsurefire.failIfNoSpecifiedTests=false
  -> BUILD SUCCESS：1/1（宿主拦截器映射 /mcp、/mcp/**、/api/agent/tools/**）
- 全量门禁：export JAVA_HOME=/opt/homebrew/opt/openjdk@21 PATH="/opt/homebrew/opt/openjdk@21/bin:$PATH" && make verify
  -> 退出码 0
  -> build-knowledge：chunks=98 helpDocs=7 specDocs=1 routes=23 glossary=37 unsupported=0 guards=0
  -> generate-db-schema：Generated docs/generated/db-schema.md with 31 tables (sha256=244b985a17129e52e7cc35c95e87fa509a3e1a47cb01694f6bcbcba3adc961b2)，无漂移；verify-demo-seed 与生成器输出一致
  -> verify-backend：BUILD SUCCESS；10 模块 Tests run 均 Failures: 0, Errors: 0, Skipped: 0：
     dms-common 64 + dms-tenant-iam 152 + dms-distributor 118 + dms-order 138 + dms-commission 204 + dms-settlement 125 + dms-integration 76 + dms-assistant 33 + dms-agent 89 + dms-app 432 = 1431/1431
  -> verify-frontend：frontend-admin vue-tsc --noEmit 通过 + Vitest Test Files 20 passed (20) / Tests 109 passed (109) + vite build ✓ built in 2.67s；frontend-mobile vue-tsc --noEmit 通过 + build:h5 / build:mp-weixin 均 DONE Build complete
- 修复范围与语义：
  -> 助手：DmsPrincipalResolver.resolveTenant() 在租户停用时抛 BusinessException(ErrorCode.TENANT_SUSPENDED)；宿主 GlobalExceptionHandler.handleBusinessException 清除 PRODUCIBLE_MEDIA_TYPES_ATTRIBUTE 并显式返回 application/json 非空 ApiResponse（403/40302/租户已停用），GET /api/assistant/suggestions 与 POST /api/assistant/chat/stream（Accept: text/event-stream）一致
  -> Agent：DmsAgentTokenAuthenticator 拆分 verifyToken()，租户存在且非 ACTIVE 抛 TENANT_SUSPENDED，新增 rejectSuspendedTenant()；新增宿主 DmsAgentTenantInterceptor + DmsAgentWebMvcConfig 覆盖 /mcp、/mcp/**、/api/agent/tools/**，在 kit MCP 控制器吞异常前统一返回 403/40302 非空 JSON；请求体示例 {"code":40302,"message":"租户已停用","data":null,"traceId":"..."}
  -> 兼容：无效/过期/非法 claims/租户不存在/授权撤销/停用账号/token_version 不匹配仍返回 401（Agent 为 invalid_token，助手为 40100）；RBAC 缺失保持 403（MCP isError=true / REST 40300）；分销商与平台通道隔离、SSE 错误非空 JSON 不变；恢复启用后旧 Agent Token 因 token_version 递增保持 401、新签发 Token 与重新登录助手会话 200
Result: Passing（定向用例与 make verify 全部通过；R5 Low 口径观察关闭）
Scope:
- F1 停用租户 AI 入口状态码统一（dms-assistant / dms-agent / dms-app 源码与测试）；未修改只读 kit（/Volumes/Data_Mac/Workspace/orca/workspaces/cxl-ai-copilot-kit）；未启动 Docker/隔离运行环境
Unverified / failing:
- 无失败；当时未执行真实隔离环境（MySQL 8 + Redis 7 + 无痕 Chromium）停用租户黑盒复跑与 R5 全部 41 项断言复测，未执行 make verify-integration，均为 Not measured（本轮任务明确仅代码 + 自动化回归）；真实停用租户请求级日志中无 Unhandled/ERROR 由代码路径（BusinessException 非 500 分支不写 ERROR）与单元断言保证，未做运行期日志抓取。后续：2026-12-30 F1-A 独立集成验收已在真实隔离 MySQL 8.0 + Redis 7 环境完成停用租户 5 个入口黑盒复跑与独立库集成测试 43/43，判定 Passing（93 项 92 PASS / 1 FAIL 为 RB12 Low 口径观察 O-F1A-01），详见 `docs/exec-plans/completed/2026-12-30-cxl-ai-copilot-kit-suspended-tenant-403-acceptance.md`
```

```text
Date: 2026-12-30
Commit: 73d9d4a / f7f5e6c + working tree (Issue #24 验收缺陷修复定向复测 R0–R9)
Checks:
- R0 隔离环境（真实 MySQL 8.0 `:18801` + Redis 7 `:18802` + 主后端 `:18803` DB0 + 低限流后端 `:18805` DB1 3/min + 隔离前端 `:18804`，显式对齐 `MOBILE_HMAC_SALT` 与 `DMS_CORS_ALLOWED_ORIGIN_PATTERNS=http://127.0.0.1:18804`）：
  -> Flyway V1 31 表 + demo_seed 1040 单 + 13 个 `retest_*` 账号与临时租户 `ACC_AI_RETEST_T5`(920)
  -> 分销商 T1 登录 200、带 `Origin: http://127.0.0.1:18804` 登录 200、经 `:18804` 登录 200、平台管理员登录 200、`/.well-known/oauth-authorization-server` 200
  -> 独立库 `mvn -B -ntp -pl dms-app -am test -Dgroups=integration` 43/43 BUILD SUCCESS
- 独立复测与回归（8 个 `codex` 子任务 R1–R8，最大 5 并发，只验不改源码）：
  -> 断言合计 424：420 PASS / 4 FAIL（R1 18/0、R2 43/0、R3 58/0、R4 108/0、R5 37/4、R6 44/0、R7 79/0、R8 33/0）
  -> R1 静态红线/Schema 31 表/知识包 chunks=98/B6 报告 31/31/Low-4 `.last(` 0 处：18 PASS，仅 1 条 Spec 知识包路径笔误 Observation
  -> R2 D1 语义状态码与 SSE 非空 JSON、D2 平台端严格 PLATFORM 受众（0 `/tenant/*` 路由与 TENANT 文档）、租户离线 SSE/持久化/反馈/软删除：43 PASS
  -> R3 OAuth 2.1 D1 语义状态码、19 位字符串 `grant.id` 无损撤销、发现/授权/PKCE/刷新轮换/跨租户拒绝：58 PASS
  -> R4 MCP `/mcp` & 薄 REST D1 语义状态码、5 域 13 工具真数据、跨租户 0 泄漏、PII 脱敏、`cmn_audit_log(channel=agent)`：108 PASS（3 Observation：pageSize 被忽略、AGENT_TOOL 审计 grantId 空、DCR 无删除 API）
  -> R5 5 类秒级熔断：37 PASS / 4 FAIL；4 FAIL 均为停用租户返回语义化 401（`code=40100` / `invalid_token`）而非 Spec 字面 403（首轮 500 已消除、非空 JSON、无 ERROR 栈、fail-closed；Agent 401 与仓内单测一致），协调员裁决 Low 口径观察不阻塞
  -> R6 `:18805` DB1 三类限流：Agent 工具第 4 次 `429 + Retry-After: 60`+`42900`、MCP 429、助手 SSE 429 JSON、DCR 3×201→429；DB1 限流键与 TTL 真实写入、DB0 0 污染：44 PASS
  -> R7 真实浏览器（无痕 Chrome 1440×900）帮助助手 D-A8-01 闭环：平台端 0 `/tenant/*` 路由卡片/正文链接/TENANT 文档、点击路由留在 `/platform/*` 不跳 `/tenant/login`；租户端仅 `/tenant/*`、离线 SSE、反馈与历史持久化、0 console.error/pageerror/5xx：79 PASS
  -> R8 真实浏览器 `/oauth/consent` 5 域中文标签 Low-1、1440×900 表格 `scrollWidth=1145<=clientWidth=1145` Low-2、19 位 `grant.id` 浏览器无损撤销 200 + 旧 Token `/mcp` 401（D-A9-01）、操作日志 `agent` 筛选、0 异常：33 PASS
- 汇总判定：**Passing**（0 Blocker / 0 High / 0 Medium；R5 4 条 Low 口径观察；隔离环境销毁后 0 残留）
- 隔离环境清理（R9，2026-12-30 17:09）：停止 `:18803`/`:18805`/`:18804`/`:8080` 进程（ps 残留 0）；删除 `ld-distro-dms-airetest-mysql`、`ld-distro-dms-airetest-redis` 容器与 `/private/tmp/dms-airetest`；核验端口 18801–18805 与 8080 0 监听、`docker ps -a` 无 aiacc/airetest 容器
Result: Passing（424 断言 420 PASS / 4 FAIL Low 口径观察；D1、D-A7-02/D-A9-01、D2/D-A8-01、Low-1/Low-2/Low-4 全部闭环）
Scope:
- Issue #24 / Draft PR #25 验收缺陷修复后的定向复测与大范围回归（R0–R9）；只读验收，仅回写复测计划、8 份 Spec、QUALITY_SCORE/AGENTS/PLANS
Unverified / failing:
- 4 条 FAIL 为 R5 字面 403 与实际语义化 401 的口径差异（Low）：停用租户 `/api/assistant/*` 返回 401 `code=40100`，`/mcp`、`/api/agent/tools` 返回 401 `invalid_token`，与 `/api/tenant/**` 停用租户 403/40302 口径不一致，建议后续统一
- 观察项：R4 `pageSize` 参数被忽略、AGENT_TOOL 审计 detail 中 grantId 为空、DCR 客户端无删除 API（随环境销毁）；R8 管理员所属账号显示 `-`、OPERATOR 角色含 `iam:user:read` 致成员视角同管理员布局、严格非管理员视角未单独观测
- 未测边界：真实外网 LLM API/限流压测、非 Chromium 浏览器与无障碍专项、真实 192.168.0.200 生产机部署、13 工具次要参数笛卡尔积、60s 限流窗口滚动后配额恢复

```text
Date: 2026-12-30
Commit: 7dfbc24 (B1–B6 代码基线) + B7 文档提交（本验证记录、QUALITY_SCORE、计划归档与 PR 评论）
Checks:
- 命令：export JAVA_HOME=/opt/homebrew/opt/openjdk@21 PATH="/opt/homebrew/opt/openjdk@21/bin:$PATH" && make verify
  -> 退出码 0
  -> build-knowledge：chunks=98 helpDocs=7 specDocs=1 routes=23 glossary=37 unsupported=0 guards=0，manifest.sha256=6c7e8bf53017d44d18f434616a0656f39c16057e54a6e3551e1ba138ba4678a2
  -> generate-db-schema：Generated docs/generated/db-schema.md with 31 tables (sha256=244b985a17129e52e7cc35c95e87fa509a3e1a47cb01694f6bcbcba3adc961b2)，无漂移
  -> verify-demo-seed：demo_seed.sql 与生成器输出一致
  -> verify-backend：BUILD SUCCESS；10 模块 Tests run 均 Failures: 0, Errors: 0, Skipped: 0：
     dms-common 64 + dms-tenant-iam 152 + dms-distributor 118 + dms-order 138 + dms-commission 204 + dms-settlement 125 + dms-integration 76 + dms-assistant 33 + dms-agent 87 + dms-app 429 = 1426/1426
     （含 B6 双 Advice 回归 AssistantSecurityAndOfflineTest 7 + AgentMcpOAuthSecurityTest 9 + GlobalExceptionHandlerTest 15 共 31/31）
  -> verify-frontend：frontend-admin vue-tsc --noEmit 通过 + Vitest Test Files 20 passed (20) / Tests 109 passed (109) + vite build ✓ built in 2.59s；
     frontend-mobile vue-tsc --noEmit 通过 + build:h5 与 build:mp-weixin 均 DONE Build complete
- 修复范围与状态：
  -> High D1（B1）：宿主 GlobalExceptionHandler 显式映射 AiException（400..599→语义状态码与 status*100 业务码，5xx 才记 ERROR）与 AgentRateLimitException（429 + Retry-After + 42900），返回 JSON 前清除 PRODUCIBLE_MEDIA_TYPES_ATTRIBUTE；SSE 端点异常返回非空 application/json
  -> High D-A7-02/D-A9-01（B2+B3）：后端 GrantViewIdStringMixin + Jackson2ObjectMapperBuilderCustomizer 将 GrantView.id 序列化为 JSON 字符串；前端 fetchImpl 复用 parseJsonPreservingIds 双保险
  -> Medium D2/D-A8-01（B4）：DmsPrincipalResolver.resolvePlatform() superScope=false，平台端 0 /tenant/* 路由、0 TENANT 受众文档块
  -> Low-1/Low-2（B3）：业务域中文标签统一并对齐 DmsAgentDomains（授权页优先后端 option.label）；已授权应用表格总宽 1100px（含管理员列）≤ 1145px
  -> Low-4（B5）：DistributorReadFacadeImpl 改用 Page + selectPage 标准分页，文件 0 处 .last(
  -> B6 跨 Advice/熔断/隔离/GrantID 回归单测与 B1–B5 合流完成（commit 7dfbc24）；B7 全量门禁、质量登记与计划归档完成
- 全仓相对 Markdown 链接校验（临时 Node 脚本，排除 node_modules/target/dist/.git 与行内代码反引号内链接）：
  -> checked 221 docs, 600 relative links, dead=0，退出码 0
Result: 已修复并通过门禁，待下一轮 codex 定向复测闭环（真实隔离环境重测为 Not measured）；未宣称验收 Passing
Scope:
- Issue #24 验收缺陷修复 B1–B7 的基础门禁与文档收口；未修改业务源码或测试断言；未执行 make verify-integration 与 A0–A10 隔离环境全量黑盒复测
Unverified / failing:
- 无失败；未测边界：下一轮 codex 定向复测闭环（真实 MySQL 8.0 + Redis 7 + 隔离浏览器复验 D1/D-A7-02/D-A9-01/D2 与 Low-1/Low-2/Low-4）、真实外网 LLM API 压测、非 Chromium/移动端真实浏览器 E2E、真实 192.168.0.200 生产机部署
- 已知观察（非目标未改）：kit 公共 DTO 未暴露 userId/username，管理员视角已授权应用所属账号列仍显示 `-`；DCR 客户端无删除 API
```

```text
Date: 2026-12-30
Commit: 71e75e3 + working tree (Issue #24 独立集成验收 A0–A10，验收计划与 9 份 Spec 记录)
Checks:
- A0 隔离环境（真实 MySQL 8.0 `:18801` + Redis 7 `:18802` + 主后端 `:18803` DB0 + 低限流后端 `:18805` DB1 3/min + 隔离前端 `:18804`）：
  -> Flyway V1 31 表 + demo_seed 1040 单 + A0 预置 12 个 `acc_ai_*` 账号与临时租户 `ACC_AI_TMP_T6`
  -> 生产 profile 启动校验、Fail-Fast 探针 exit=1、Nginx 模板 `nginx -t` 与 `/oauth/consent` 本地 200 防劫持探针、独立库 `mvn -pl dms-app -am test -Dgroups=integration` 43/43 BUILD SUCCESS
- 独立黑盒验收（9 个 `codex` 子任务 A1–A9，最大 5 并发，只验不改源码）：
  -> 断言合计 242：220 PASS / 22 FAIL（A1 16/0、A2 23/5、A3 16/4、A4 36/4、A5 30/4、A6 19/1、A7 20/2、A8 39/1、A9 21/1）
  -> A1 静态合规/边界/Schema/知识包/文档：16 PASS / 0 FAIL
  -> A2 帮助助手双通道/离线 SSE/持久化：租户/平台受众、CSV/软删除/反馈落库通过；平台 superScope 绕过 audience 过滤（Medium D2）
  -> A3 OAuth 2.1 发现/DCR/PKCE/轮换撤销：16 PASS；AiException 兜底 500（High D1）
  -> A4 MCP `/mcp` & 薄 REST + 工具组 A：36 PASS；REST 工具/授权管理 AiException 兜底 500（High D1）
  -> A5 工具组 B/跨租户隔离/PII 脱敏/审计：30 PASS，跨租户 0 串读；越权/超上限/限流异常兜底 500（High D1）
  -> A6 五类秒级熔断/权限实时回收：19 PASS；租户停用后 suggestions 返回 500（High D1）
  -> A7 三类 Redis 429：助手与 DCR 429+Retry-After 通过（DB1 真实写入、DB0 未污染）；Agent 限流 500（High D1）；19 位 grant id JSON 精度丢失致撤销失败（High D-A7-02）
  -> A8 浏览器帮助助手/HIG：39 PASS / 1 FAIL；平台路由卡片混入 `/tenant/*`（Medium D-A8-01，与 D2 同根因）
  -> A9 浏览器 `/oauth/consent`/已授权应用/操作日志 `agent` 筛选：21 PASS / 1 FAIL；纯前端撤销确认后 19 位 ID 精度丢失致 500（High D-A9-01，与 D-A7-02 同根因）；0 pageerror
  -> E1 环境修复后补测（协调员）：`MOBILE_HMAC_SALT` 对齐 demo 占位盐重启后分销商 T1 登录 200，A2 1.3 与 A3 分销商 Token 隔离子项在业务层均被 `AiException: Unauthenticated principal` 拒绝（无越权），HTTP 状态码仍受 D1 影响为 500
- 汇总判定：Failing（按验收计划判定标准，存在 High×2 + Medium×1 真实产品缺陷，进入缺陷修复与定向复测；未修改产品代码）
  -> High D1：宿主 `GlobalExceptionHandler` 未映射 kit `AiException`/`AgentRateLimitException`，401/403/404/400/429 一律返回 HTTP 500 code 50000（A2/A3/A4/A5/A6/A7/A9 同根因）
  -> High D-A7-02 = D-A9-01：`agt_oauth_grant.id`（19 位雪花 ID）以 JSON number 返回，浏览器 `JSON.parse` 精度丢失，`/tenant/profile/agent-grants` 撤销请求发往错误 ID，用户无法撤销已授权应用
  -> Medium D2 = D-A8-01：平台端 `superScope=true` 绕过 L0 audience 过滤，平台回答/路由卡片含 `/tenant/*`，平台 Token 以租户问题提问返回租户文档与路由
- 隔离环境清理（A10）：停止 `:18803`/`:18804`/`:18805`/`:8080` 进程，删除 `ld-distro-dms-aiacc-mysql`、`ld-distro-dms-aiacc-redis` 容器与 `/private/tmp/dms-aiacc`；核验端口 18801–18805 无监听、`docker ps -a` 无 aiacc 容器
Result: Failing（220 PASS / 22 FAIL；High×2 + Medium×1 待修复后定向复测）
Scope:
- Issue #24 / Draft PR #25 全量接入代码在真实 MySQL 8.0 + Redis 7 + 独立无痕 Chromium 环境下的独立集成验收（A0–A10）；验收过程只读，仅回写验收计划、9 份 Spec 与 QUALITY_SCORE
Unverified / failing:
- 失败项：High D1（异常映射 500）、High D-A7-02/D-A9-01（grant id 精度丢失致 UI 无法撤销）、Medium D2/D-A8-01（平台端 audience 过滤被 superScope 绕过）
- 未测边界：真实外网 LLM API/Rate Limit、非 Chromium 浏览器与无障碍专项、真实 192.168.0.200 生产机部署、13 工具次要参数笛卡尔积
- 观察项：A1 发现 7 处数值型 `.last("...")` LIMIT 拼接（1 处新增于 `DistributorReadFacadeImpl`）；A9 Low：授权页业务域中文标签前后端不一致、1440px 下已授权应用表格状态列需横向滚动、管理员视角所属账号列显示 `-`；DCR 客户端无删除 API，验收残留 `acc-a3/a4/a5/a6/a7/a9` 客户端行随隔离环境销毁
```

```text
Date: 2026-12-30
Commit: e4bd192 (Issue #24 T22 `make verify` + 运维静态校验；T23 归档记录)
Checks:
- make verify 退出码 0：
  -> build-knowledge：chunks=98 helpDocs=7 specDocs=1 routes=23 glossary=37 unsupported=0 guards=0，manifest.sha256=6c7e8bf53017d44d18f434616a0656f39c16057e54a6e3551e1ba138ba4678a2
  -> generate-db-schema：Generated docs/generated/db-schema.md with 31 tables (sha256=244b985a17129e52e7cc35c95e87fa509a3e1a47cb01694f6bcbcba3adc961b2)，无漂移
  -> verify-demo-seed：demo_seed.sql 与生成器输出一致
  -> verify-backend：BUILD SUCCESS；10 模块 Tests run 均 Failures: 0, Errors: 0, Skipped: 0：dms-common 64 + dms-tenant-iam 152 + dms-distributor 118 + dms-order 138 + dms-commission 204 + dms-settlement 125 + dms-integration 76 + dms-assistant 31 + dms-agent 86 + dms-app 420 = 1414/1414（含 T21 AssistantSecurityAndOfflineTest 5 + AgentMcpOAuthSecurityTest 6）
  -> verify-frontend：frontend-admin vue-tsc --noEmit 通过 + Vitest Test Files 20 passed (20) / Tests 105 passed (105) + vite build ✓ built in 3.28s；frontend-mobile vue-tsc --noEmit 通过 + build:h5 与 build:mp-weixin 均输出 DONE  Build complete.
- 运维静态校验：
  -> docker compose -f deploy/local/docker-compose.yml config → 退出码 0
  -> docker compose --env-file deploy/prod/single-node/.env.example -f deploy/prod/single-node/docker-compose.yml config → 退出码 0
  -> docker build --check --build-context cxl_kit=/Volumes/Data_Mac/Workspace/orca/workspaces/cxl-ai-copilot-kit -f deploy/docker/backend.Dockerfile . → 退出码 0，Check complete, no warnings found.；web.Dockerfile 同命令 → 退出码 0，Check complete, no warnings found.
  -> 裸 docker build --check（不带 --build-context cxl_kit）→ 退出码 1（cxl_kit: pull access denied，与 T06b 已记录固有限制一致，按 Makefile docker-build 显式传上下文即可）
  -> Nginx 模板校验：按 web.Dockerfile 方式打入测试镜像后 nginx -t → 退出码 0，syntax is ok / test is successful；容器内 curl 验证 / 返回 200、/oauth/consent 返回本地 SPA index.html 200（未被反代劫持）、/oauth/token 反代上游返回 502；模板中 /oauth/* 均为精确 location =（无 /oauth/ 前缀反代）
  -> 全仓相对 Markdown 链接校验（Node 脚本，排除 node_modules/target/dist/.git 等）→ checked 203 docs, 555 relative links, dead=0，退出码 0
  -> git status --short 仅 T22 的 Makefile 与 T22 Spec 改动，无预编译二进制产物入库
Result: 全部通过（make verify 退出码 0，Compose/Nginx/docker build --check 与链接校验均通过）
Scope:
- Issue #24 基础范围全量门禁与运维静态校验；T22 仅调整 Makefile verify-frontend 在同级 ../cxl-ai-copilot-kit 缺失时临时软链 CXL_AI_COPILOT_KIT_DIR 并退出清理，未修改业务源码、测试断言、QUALITY_SCORE 或计划文件；T23 仅更新 QUALITY_SCORE、PLANS 与计划归档
Unverified / failing:
- 无失败；未测边界：真实外网 LLM API 压测、本轮真实 MySQL/Redis 全量集成测试（make verify-integration）、真实 192.168.0.200 生产机部署与生产 linux/amd64 镜像本机构建、全页面深链/非 Chromium/移动端真实浏览器 E2E、Issue #24 新增 AI 界面（帮助抽屉 SSE/离线模式、/oauth/consent、/tenant/profile/agent-grants、操作日志 agent 筛选）真实浏览器交互验证；已知观察：T15b 管理员视角已授权应用列表 owner 列因后端 AgentGrantView 未暴露 userId/username 暂显示 `-`
```

```text
Date: 2026-12-30
Commit: working tree (演示种子扩容：生成器 + 2 租户 2/3 级分销 + 4S 商品 + 全状态样本)
Checks:
- 新增 scripts/generate-demo-seed.mjs（确定性生成，固定随机种子与 2026-07~2026-12 日期区间，复刻后端分润 floor / 逆向冲正取整与尾差 / 提现 HALF_UP / 规则覆盖优先级 / PII AES-GCM 与手机号 HMAC 盲索引），输出 dms-app/src/main/resources/db/demo/demo_seed.sql（2.26 MB，128 条 INSERT IGNORE 批量多行写入，约 1.25 万行）。
- 数据覆盖：2 个租户（DEMO_TENANT 2 级 / DEMO_TENANT_B 3 级），20 / 29 个分销商（5 种状态全覆盖、depth 0..1 / 0..2、2 / 3 档等级），分润规则 3 条/租户（MULTI_LEVEL_RATE/TIER_DIFF/HYBRID + 覆盖规则），订单 480 / 560（PAID/SHIPPED/RECEIVED/SETTLED/CLOSED 全覆盖，多 SKU 172 / 232 单，时间 2026-07-01~12-26 / 2026-07-06~12-29），逆向单 24 / 28（占 5.0%，REFUND_ONLY/RETURN_REFUND、PROCESSING/REFUNDED/CLOSED、带/不带明细全覆盖），分润明细 2553、冲正 103（FROZEN/SETTLED 两种来源）、账户 39、流水 5782（10 种 biz_type 全覆盖，含 REV_TO_ARREARS/ARREARS_OFFSET/MANUAL_CLEARANCE）、提现 12 / 15（7 状态全覆盖）、打款 8 / 10（INIT/PAYING/PAID/PAY_FAILED 与 attempt_no=2）、回调 10 / 12、移线/调级审计与规则覆盖。
- 两租户业务数据互不重复：商品 SKU/名称/类目、分销商编号/邀请码/手机脱敏与盲索引、订单号/逆向单号/提现单号/打款单号、规则名称、等级编码、回调事件号、渠道 AppKey 在静态与集成测试中均断言交集为空。
- 新增 make generate-demo-seed / verify-demo-seed，verify-demo-seed 纳入 make verify。
- DemoSeedSqlTest 重写为 11 项：生成标记、23 张表覆盖、全 INSERT IGNORE、无敏感串、双租户 2/3 级与 4S 商品、订单状态/多 SKU/时间跨度、逆向 5%、规则 JSON 可被 RuleConfigCodec 解析、分润/结算/提现/打款/流水状态覆盖、账户与流水按桶一致、在途提现一致、跨租户不重复、PII 密文格式与时间边界。
- DemoSeedDataMysqlRedisIntegrationTest 重写为 4 项（真实 MySQL 8.0 + Redis）：连续两次导入幂等；订单/逆向/分销商/规则/回调/审计断言；账户四桶=流水按桶汇总、流水逐桶连续、提现中余额=在途提现、分润冲正一致、提现手续费与自动审批一致、打款与提现状态一致、物化路径与统计口径一致；跨租户业务数据不重复；租户 1/2 经真实查询服务读取（480/560 单、归因链 2/3 级、账户 16/23、提现 12/15、打款 8/10、回调 10/12）；PII 密文在演示密钥下可解密。
- make verify 退出码 0：generate-db-schema 无漂移（sha256=c196515b39b3075dac7d5704cafe11336f58495457e1f12678e91a52aa5a0592）、verify-demo-seed 一致、后端 1226/1226（dms-common 62 + dms-tenant-iam 147 + dms-distributor 110 + dms-order 128 + dms-commission 197 + dms-settlement 119 + dms-integration 74 + dms-app 389，其中 DemoSeedSqlTest 11/11）、frontend-admin Vitest 55/55 + 双端构建通过。
- 全量集成测试（真实 MySQL 8.0 + Redis，scratch 库 ld_distro_dms_seed）：42/42 通过（原 39 项 + DemoSeedDataMysqlRedisIntegrationTest 4 项，0 failures/errors/skipped，BUILD SUCCESS 28s）。
- 补充说明：因种子 ID 段调整，旧本地演示库（ld_distro_dms）若仍含旧种子数据需重建后再执行 make demo-up；本次验证使用独立 scratch 库 ld_distro_dms_seed，未改动旧演示库数据。
Result: 全部通过
Scope:
- 演示种子生成器、demo_seed.sql、Makefile、DemoSeedSqlTest、DemoSeedDataMysqlRedisIntegrationTest、README/AGENTS/QUALITY_SCORE 文档；未改后端业务代码、前端代码与 V1__init_schema.sql
Unverified / failing:
- 无失败；未在本轮执行浏览器端页面回归（由查询服务与 SQL 断言覆盖）
```

```text
Date: 2026-12-29
Commit: 5433936 / 7fe7772 (feat/ops-baseline-and-cleanup，Issue #15 T3.1 合流与静态校验、T3.2a make verify 门禁、T3.2b 本地容器/发布/备份/告警/favicon 冒烟)
Checks:
- T3.1 合流与静态校验（提交 aa08c3a）：
  -> 按顺序 --no-ff 合流 Wave 1/2 共 10 个分支（ops/t1-1…ops/t1-5、ops/t2-1…ops/t2-5），保留台账提交 fa15da9，10 份子任务 Spec 已完成记录完整保留；10 个临时 worktree 与分支已删除，git worktree list 仅剩 main 与 feat/ops-baseline-and-cleanup
  -> docker compose -f deploy/local/docker-compose.yml config >/dev/null → exit 0；docker compose --env-file deploy/prod/single-node/.env.example -f deploy/prod/single-node/docker-compose.yml config >/dev/null → exit 0
  -> bash -n scripts/release-local.sh deploy/prod/single-node/scripts/*.sh → exit 0
  -> 过期组件库扫描：仅 README.md:113 历史迁移说明保留；修正 docs/presentations/ld-distro-dms-business-architecture.html:990 为 Element Plus
  -> 全仓相对 Markdown 链接校验：markdown_files=168 relative_links_checked=463 dead_links=0（exit 0）
- T3.2a 基础门禁（提交 88c8ff8，make verify 一次通过 EXIT=0）：
  -> generate-db-schema：Generated docs/generated/db-schema.md with 26 tables (sha256=c196515b39b3075dac7d5704cafe11336f58495457e1f12678e91a52aa5a0592)，生成后 git status --short 无变更（无漂移）
  -> verify-backend：BUILD SUCCESS，dms-common 62 + dms-tenant-iam 147 + dms-distributor 110 + dms-order 128 + dms-commission 197 + dms-settlement 119 + dms-integration 74 + dms-app 383 = 1220/1220（0 failures/errors/skipped）
  -> verify-frontend：frontend-admin vue-tsc --noEmit 通过 + Vitest 9 文件 55/55 + vite build 成功（built in 2.46s）；frontend-mobile type-check 通过 + build:h5 + build:mp-weixin 均 DONE Build complete
  -> favicon 产物：frontend-admin/dist、frontend-mobile/dist/build/h5 与 mp-weixin 三处均存在 favicon.ico（337 bytes）与 favicon.svg（334 bytes），index.html 均声明 <link rel="icon" ...> 与 <link rel="alternate icon" ...>
- T3.2b 本地容器仿真、单槽发布/回滚、备份恢复与告警演练（提交 5433936 / 7fe7772；按执行期调整使用 PLATFORM=linux/arm64，生产默认 linux/amd64 未改动；演练后容器/镜像/临时目录已清理，10020/18080 无监听）：
  -> 镜像构建：make docker-build TAG=$(git rev-parse --short HEAD) PLATFORM=linux/arm64 → exit 0，生成 dms-app:c3bf9b4（547MB）与 dms-web:c3bf9b4（78.6MB）；release-local.sh latest → 输出 TAG=latest is not allowed，exit 1
  -> 容器与安全路径（隔离临时 .env，生产编排 4 容器 healthy）：GET http://127.0.0.1:10020/ → 200（532 bytes）；GET /favicon.ico → 200（337 bytes）；GET /favicon.svg → 200（334 bytes）；GET /actuator/health → 404；GET /internal/health/liveness → 404；GET /swagger-ui/index.html → 404；GET http://127.0.0.1:18080/actuator/health/readiness → 200 {"status":"UP"}；GET /internal/health/readiness → 200 data.status=READY（db/redis/diskSpace/ping/ssl 均 UP）
  -> 结构化日志：dms-app 日志 9 行中 5 行为合法 JSON（启动 + 2 行错误日志），带 X-Trace-Id: smoke-trace-789 触发错误后 JSON 日志含 "traceId":"smoke-trace-789"（2 行）；Sa-Token 启动 ASCII banner 4 行为非 JSON 文本（观察项）
  -> 端口收敛：MySQL/Redis 容器无宿主机端口映射；dms-app 仅 127.0.0.1:18080->8080，dms-web 仅 0.0.0.0:10020->80
  -> 单槽切换：release-local.sh smoke-t2（RELEASE_MODE=load）→ Release smoke-t2 is serving、Switch finished in 5s; rollback tag: c3bf9b4，实测墙钟 5s（≤30s），.last_release_tag=c3bf9b4，MySQL/Redis 容器 ID 与 StartedAt 切换前后完全一致（未重启），/ 返回 200
  -> 回滚：release-local.sh --rollback → Rollback to c3bf9b4 finished，实测墙钟 5s，IMAGE_TAG=c3bf9b4，dms-app/dms-web 恢复 c3bf9b4，MySQL/Redis 仍未重启，/、/favicon.ico、/favicon.svg 均 200
  -> 备份：backup-mysql.sh full → [full] backup completed（dms-full-20261229-224710.sql.gz），生成 .sql.gz、.sql.gz.sha256（2cbd187c0b8749cd27a53adc7e2b7b8322c0083769e32efb5cc62c7c32589d2b）与 last_full_success=1798555630；backup-mysql.sh binlog → [binlog] backup completed: copied=2 skipped=0，生成 binlog 副本与 .sha256 及 last_binlog_success=1798555631
  -> 恢复演练：restore-mysql.sh --full dms-full-20261229-224710.sql.gz --target-db dms_restore_drill --yes → 校验和 OK，[restore] done: target_db=dms_restore_drill；源库与恢复库均 27 表（26 业务/框架表 + flyway_schema_history），flyway_schema_history 均 1 条 init schema success=1，cmn_outbox_event 行数均为 0；CHECKSUM TABLE 对比 27 表中 26 张完全一致，仅 shedlock 因运行中调度锁时间戳不同（预期运行时状态）
  -> 告警：ops-alert.sh 正常场景退出码 0（DMS ops alert check passed）；模拟异常（PUBLIC_PORT=10099）退出码 1，stderr 输出【DMS 单机运维告警】及 dms-web 首页 HTTP 状态异常（返回 000，期望 200），告警日志写入成功
  -> 清理：docker compose down -v --remove-orphans 移除 4 容器与网络；docker rmi 删除 4 个本地测试镜像；rm -rf /tmp/dms-t32b-smoke；复核无残留容器/卷/网络/镜像，lsof 10020 与 18080 无监听
  -> 后续永久配置：新增 deploy/docker/maven-settings.xml（Aliyun 公共镜像，mirrorOf=central），backend.Dockerfile 构建阶段 COPY 到 /root/.m2/settings.xml（2026-12-29 用户确认）
Result: 全部通过；Issue #15 运维基线、favicon 404 治理与文档一致性收口完成，TD-002 关闭
Scope:
- Issue #15 T3.1/T3.2a/T3.2b 基础范围验证；未改业务源码；不重跑 317 项前端全页面 E2E、跨浏览器与无障碍专项；未在 192.168.0.200 生产机执行
Unverified / failing:
- 无失败；未测边界：真实 192.168.0.200 生产机部署、生产 linux/amd64 镜像在本机（arm64）构建、全页面深链 E2E、非 Chromium 浏览器与 frontend-mobile 移动端真实浏览器 E2E、真实第三方支付/打款网关
```

```text
Date: 2026-12-29
Commit: 7203e37 + 复测记录提交（feat/frontend-element-plus，Issue #13 / PR #14 验收 Bug 修复独立集成复测 R0–R3）
Checks:
- 独立闭环复测（隔离环境 MySQL 127.0.0.1:18701 / Redis 127.0.0.1:18702 / 后端 dms-app 127.0.0.1:18703 / 前端 frontend-admin 127.0.0.1:18704；2 个 `codex` 子任务只验不改源码，独立无痕 Chromium headless；验收后环境已销毁；计划归档至 docs/exec-plans/completed/2026-12-29-frontend-element-plus-bugfix-retest-acceptance.md，Spec 目录 2026-12-29-frontend-element-plus-bugfix-retest-acceptance-specs/ 共 2 份）：
  -> R1.1 分润域 Low-1 闭环 + 核心回归：30 PASS / 0 FAIL；`.entry-row` 的 `#prepend`/`#append` 计算 padding 均为 `10px`（RATE_BPS 与 FIXED_AMOUNT 两模式），外层 `132px`、内部 `input` 宽 `42px`（首轮约 2px）、等级序号输入 `50.41px`，行内无重叠溢出；`.chain-row` `#prepend` padding `10px`、输入宽 `82.06px`/`55.8px`；规则 2001 编辑回显、试算 500+200=700 分合计 `¥7.00` `tabular-nums`、明细 8 行/冲正 1 行筛选重置均正常；`pageerror=0`；源码复核 `RuleOverrideSection.vue:901-904` 与 `RuleSimulatePanel.vue:588-591` 均有同款覆写
  -> R1.2 结算域 Low-2 闭环 + 结算/系统集成回归：45 PASS / 0 FAIL（浏览器 43 + 源码 2）；抽屉内 `.el-descriptions` 数量 1、2 列带边框 `size=small`，4 项标签「分销商 ID」「账户 ID」「账户状态」「更新时间」顺序正确，数值 `tabular-nums`、`StatusBadge` 与格式化时间正常；`.detail-meta`/`.meta-item`/`.meta-label`/`.meta-value` DOM 计数 0；4 张 `.bucket-card` 宽 `294px` 等宽、`MoneyText` `tabular-nums`、`.detail-hint` 保留；流水 18 行、提现 3 行（含打款子表逐行核验）、打款 2 行、业务配置/外部渠道/回调日志/账号/角色只读回归正常，零业务写请求，`pageerror=0`
  -> R2 静态与门禁：`rg -n 'ant-design-vue|@ant-design|<a-|\.ant-' frontend-admin/src` 0 命中（exit 1）；`make verify-frontend` 退出码 0（frontend-admin `vue-tsc --noEmit` + Vitest 9 文件 55/55 + `vite build` built in 2.53s；frontend-mobile `vue-tsc --noEmit` + `build:h5` + `build:mp-weixin` 两处 `DONE Build complete`）
  -> 隔离环境清理确认：已停止隔离后端与前端进程，docker rm -f ld-distro-dms-epacc-mysql ld-distro-dms-epacc-redis，删除 /private/tmp/dms-epacc（含临时凭据）；复核端口 18701–18704 无监听、无 epacc 容器、curl 000
Result: 全部通过；最终判定 Passing（2 项 Low 修复均闭环，0 新增缺陷，75/75 PASS）
Scope:
- Issue #13 验收 Bug 修复独立集成复测 R0–R3；未改业务源码，未重跑 317 项首轮全量验收或全量后端单测
Unverified / failing:
- 无；未测边界：非 Chromium 浏览器、无障碍专项、提现审批/止付/核销等写操作（按复测范围不纳入）
```

```text
Date: 2026-12-29
Commit: c8412af + 文档提交（feat/frontend-element-plus，Issue #13 / PR #14 验收 Bug 修复 B1–B3）
Checks:
- 独立工作树 `pi` worker 修复（B1 `c1ff6c2`、B2 `cced9d5`），主任务合流 `314a1af`、`c8412af` 后基础范围验证：
  -> B1：`RuleOverrideSection.vue` `.entry-row` 与 `RuleSimulatePanel.vue` `.chain-row` 补充 `:deep(.el-input-group__prepend), :deep(.el-input-group__append) { padding: 0 10px; }`（各 +5 行，无业务逻辑改动）；worker 自检 `pnpm type-check && pnpm test` 退出码 0（Vitest 9 文件 55/55）
  -> B2：`SettlementAccountDetailDrawer.vue` `.detail-meta` 网格替换为 `<el-descriptions :column="2" border size="small">`，保留分销商 ID、账户 ID、账户状态 `StatusBadge`、更新时间 `tabular-nums` 4 字段，删除 `.detail-meta`/`.meta-item`/`.meta-label`/`.meta-value` 死样式，`.bucket-grid`/`.detail-hint` 未改；worker 自检 `pnpm type-check && pnpm test -- --run` 退出码 0（Vitest 9 文件 55/55）
  -> 合流后 `make verify-frontend` 退出码 0：frontend-admin `vue-tsc --noEmit` + Vitest 9 文件 55/55 + `vite build`（built in 2.40s）；frontend-mobile `vue-tsc --noEmit` + `build:h5` + `build:mp-weixin`（DONE Build complete，仅 wot-design-uni Dart Sass 弃用警告）
  -> `rg -n 'ant-design-vue|@ant-design|<a-|\.ant-' frontend-admin/src` 0 命中（exit 1）
  -> 临时工作树 `ep-bug-b1`/`ep-bug-b2` 与分支已删除；修复计划与 2 份 Spec 已归档至 docs/exec-plans/completed/2026-12-29-frontend-element-plus-bugfix.md 与 2026-12-29-frontend-element-plus-bugfix-specs/
Result: 全部通过；验收遗留 2 项 Low 均已修复（Low-1 迁移引入 padding 压缩、Low-2 详情抽屉未用 el-descriptions）
Scope:
- Issue #13 验收 Bug 修复 B1–B3；仅改 3 个 `.vue` 文件与文档，未重跑全量后端单测或 317 项隔离环境集成回归
Unverified / failing:
- 无；修复后未再做隔离环境浏览器复验（以 `make verify-frontend` 与静态检查为准）
```

```text
Date: 2026-12-29
Commit: 080b5b9 + 验收记录提交（feat/frontend-element-plus，Issue #13 / PR #14 独立集成验收 A0–A3）
Checks:
- 独立集成验收（隔离环境 MySQL 127.0.0.1:18701 / Redis 127.0.0.1:18702 / 后端 dms-app 127.0.0.1:18703 / 前端 frontend-admin 127.0.0.1:18704；7 个 `codex` 子任务只验不改源码，独立无痕浏览器上下文；验收后环境已销毁；验收计划已归档至 docs/exec-plans/completed/2026-12-29-frontend-element-plus-acceptance.md，子任务 Spec 目录 2026-12-29-frontend-element-plus-acceptance-specs/ 共 7 份）：
  -> A1.1 静态合规/零残留/门禁/文档一致性：28 PASS / 0 FAIL；package.json 与 pnpm-lock.yaml 无 ant-design-vue/@ant-design/icons-vue，无 Tailwind/UnoCSS/unplugin，appleTheme.ts 已删除，http.ts 无 X-Tenant-Id 转发与硬编码密钥，make verify-frontend 退出码 0（frontend-admin type-check + Vitest 9 文件 55/55 + vite build；frontend-mobile type-check + build:h5 + build:mp-weixin），5 份权威文档已同步 Element Plus，GLOSSARY.md 与 completed 历史归档未篡改
  -> A1.2 双通道认证/布局/工作台/平台端/HIG：38 PASS / 0 FAIL；dms_platform_token 与 dms_tenant_token 独立存储不串号，AdminLayout 侧边栏 #F5F5F7 + 1px #E5E5EA、折叠 220↔64px、.apple-glass-bar rgba(255,255,255,0.78)+blur(16px)、el-dropdown 与改密弹窗正常，平台端租户管理 3 抽屉与平台管理员新建抽屉正常，工作台 4 卡片真实数字且 tabular-nums，body #F5F5F7、--el-color-primary #0071e3，pageerror=0（仅既有 /favicon.ico 404）
  -> A1.3 分销商域与订单域：30 PASS / 0 FAIL；分销商/等级列表、详情抽屉 el-tabs、el-tree 子树下钻与面包屑回退、订单列表 ?orderStatus=RECEIVED 与左右固定列、订单行/逆向单筛选空态与重置、pageerror=0；观察：演示子树仅两层、调级/移线日志演示数据为空、favicon 404
  -> A1.4 分润域复杂组件：30 PASS / 0 FAIL；规则 2001 编辑回显（1→5.00%/500bps、2→2.00%/200bps、理论最大 7.00%）、覆盖抽屉渲染、在线试算 100.00×1 返回 500+200=700 分，结果表与 show-summary 合计行 ¥7.00 右对齐且 MoneyText tabular-nums、分润明细 8 行/冲正 1 行与筛选重置；1 Low 非阻断：RuleOverrideSection 覆盖抽屉层级序号 el-input（addon-before「第」/addon-after「级」，width:132px）缺 el-input-group__prepend/append padding 覆写，内宽仅 2px（主编辑页 CommissionRuleEditView 有该覆写）
  -> A1.5 结算财务域与系统集成域：88 项断言 87 PASS / 1 FAIL（Low 非阻断）：4 列表与 2 抽屉、业务配置、外部渠道、回调日志、账号/角色列表、未绑定手机号 422/42200 友好提示均 PASS；唯一 FAIL 为 SettlementAccountDetailDrawer 用自定义 .detail-meta 网格而非 el-descriptions（main 基线原文件亦无 a-descriptions，非迁移回归）
  -> A2.1 筛选栏/实时草稿导出/429 限流：47 PASS / 0 FAIL；订单/资金流水/提现三页空时间导出 0 请求、超 93 天草稿不点查询直接导出 0 请求、近 30 天草稿直接导出 200 + text/csv;charset=UTF-8 + BOM EF BB BF（Blob 原始字节与落盘文件双校验）、金额两位小数、收款列脱敏，成功导出后立即再点返回 HTTP 429 / code=42900 / Retry-After=9，按钮 disabled 倒计时 9→0 恢复，pageerror=0
  -> A2.2 高危弹窗/角色跨组/RBAC 403/PII 销毁：56 PASS / 0 FAIL；DangerConfirmModal 清退弹窗空原因/空确认词/未勾选/错词均拦截且 4 类非法提交 0 请求、取消后重开已重置；TenantRoleFormDrawer 跨组勾选 2→3 不覆盖、组内全选/清空不影响其他组、编辑回显完整；低权限临时账号菜单/按钮隐藏、直访未授权路由跳 /403；PII 明文展示 30s 倒计时与关闭抽屉后 DOM 明文销毁、重开恢复脱敏；临时账号/角色 UI 软删、临时分销商按精确 ID 软删，DB 复核无活跃 acc_ep_tmp_ 记录且基线 3 角色/2 账号/3 分销商/4 订单未受损
  -> 断言合计 317 项：316 PASS / 1 FAIL（Low）；缺陷：1 Low 迁移引入（A1.4 RuleOverrideSection 序号输入框 padding）+ 1 Low 非回归观察（A1.5 SettlementAccountDetailDrawer 非 el-descriptions）；0 Blocker / 0 High / 0 Medium；最终判定 Passing
  -> 隔离环境清理确认：已停止隔离后端与前端进程，docker rm -f ld-distro-dms-epacc-mysql ld-distro-dms-epacc-redis，删除 /private/tmp/dms-epacc（含临时凭据），复核 18701–18704 无监听、无 epacc 容器
Result: 全部通过；最终判定 Passing（0 阻断/高危/中危缺陷，2 项 Low 非阻断）
Scope:
- Issue #13 frontend-admin Element Plus 迁移独立集成验收 A1.1–A2.2 与 A3 汇总清理；未改业务源码
Unverified / failing:
- 无阻断失败；未测边界：非 Chromium 浏览器、无障碍专项、深色模式（非目标）、全页面全路径深链 E2E、frontend-mobile 真机/浏览器 E2E；演示子树仅两层、调级/移线日志与回调 resultSummaryJson 演示数据为空
```

```text
Date: 2026-12-29
Commit: 007401b (feat/frontend-element-plus，Issue #13 T3.2 基础范围验证与浏览器冒烟测试；T3.3 文档同步登记)
Checks:
- 静态与单测门禁（2026-12-29，工作树 feat/frontend-element-plus @ 221f0d1，T3.1 合流提交 2921568）：
  -> make verify-frontend（exit 0）：frontend-admin pnpm install（already up to date）+ pnpm type-check（vue-tsc --noEmit 0 报错）+ pnpm test（9 个测试文件 / 55 项全部通过）+ pnpm build（vue-tsc --noEmit && vite build 成功，built in 2.39s，仅历史 chunk >500 kB 提示）；frontend-mobile pnpm install + type-check + build:h5 + build:mp-weixin 全部成功，DONE Build complete（仅 wot-design-uni/Dart Sass 弃用警告）
  -> rg -n 'ant-design-vue|@ant-design|<a-|\.ant-' frontend-admin/src：0 命中（T3.1 清理结果保持）
- 浏览器基础冒烟（Orca 内置浏览器 headless Chromium 127.0.0.1:5173；本地演示 MySQL/Redis + 隔离前本地 dms-app :8080：/actuator/health 200；本机 .env 由 .env.example 复制仅本地占位未入库；本地演示库临时重置 tnt_user 10001/10002 密码哈希为本地临时值，未写入仓库；双通道 token 并存互不干扰）：
  -> PASS｜平台端登录页 /platform/login 双通道切换与登录后跳转 /platform/tenants；租户管理表格 1 行真实租户 DEMO_TENANT、分页组件存在，点击「详情」打开右侧「租户详情」抽屉并点击关闭按钮后抽屉与遮罩关闭（rect 0、overlay display:none）
  -> PASS｜租户端登录页 /tenant/login 三输入与 DEMO_TENANT/demo_admin 登录跳转 /tenant/workbench，4 张待办卡片加载真实总数，侧边栏菜单与当前账号正常
  -> PASS｜单据筛选栏（/tenant/orders）：时间字段下拉、时间范围选择器与 4 个外置快捷按钮「今天/近 7 天/近 30 天/近 90 天」均渲染；未选时间点击「导出 CSV」弹出预校验「导出必须同时选择开始时间与结束时间」且 0 导出请求；点击「近 7 天」后时间范围自动填充 2026-12-23 00:00:00 ~ 2026-12-30 00:00:00（草稿实时同步）
  -> PASS｜分销商详情抽屉（/tenant/distributors）：4001 演示根分销商「基本信息/下级子树/变更日志」Tab；下级子树树形面板渲染 2 个下级节点；「查看明文」按钮存在；种子占位密文点击返回业务提示「请求参数错误」（数据占位非 UI 缺陷），另同时通过 API 在本地演示库创建临时分销商（手机号 13900001234）点击「查看明文」成功展示明文、「隐藏明文」按钮与「28s 后隐藏」倒计时
  -> PASS｜高危操作二次确认弹窗（清退 DST0002）：DangerConfirmModal 渲染标题、不可逆风险说明、受影响对象摘要、必填原因输入框、必填确认词「清退」输入框与确认勾选框；空值点击「确认清退」出现 3 项校验错误「请填写操作原因」「请输入确认词『清退』」「请勾选确认项后再继续」且未发请求（数据库复核 4002 仍 ACTIVE）；点击「取消」弹窗与遮罩关闭
  -> PASS｜控制台与视觉基线：全流程 agent-browser errors 返回 []；console 仅 [vite] connecting.../connected. debug 日志，0 error/warning/未捕获异常；实测 body 背景 rgb(245, 245, 247)（#F5F5F7）、--el-color-primary #0071e3，表格 1px 边框/毛玻璃顶栏/等宽数字布局正常，符合 Apple HIG 浅色基线
- 环境清理：已停止本地 dms-app（:8080）与 Vite（:5173）进程；本地演示库合计包含 1 条本次冒烟临时创建的分销商记录（仅本地演示容器，未写入仓库）
Result: 全部通过（make verify-frontend 退出码 0；浏览器基础冒烟全 PASS，console 0 error）
Scope:
- Issue #13 T3.2 基础范围静态/单测门禁与浏览器核心页面冒烟；未修改任何业务源码、样式或依赖（冒烟未发现阻断渲染的 UI Bug）
Unverified / failing:
- 无失败；偏差：本地演示种子占位密文无法直接验证明文展示，另以本地临时分销商复验；未测项：Safari/Firefox 等非 Chromium 浏览器、无障碍专项、深色模式（非目标）、全页面全路径深链与 frontend-mobile 真机/浏览器 E2E（frontend-mobile 仅执行构建门禁）
```

```text
Date: 2026-12-29
Commit: 2635b06 (feat/frontend-admin-integration，Issue #11 frontend-admin 二次独立集成复测 R1.1–R2.2 + R3 汇总清理)
Checks:
- 二次独立集成复测（隔离环境 MySQL:18601 / Redis:18602 / 后端:18603 / 前端:18604，6 个 `codex` 子任务只验不改源码，隔离环境验收后已销毁；复测计划已归档至 docs/exec-plans/completed/2026-12-29-frontend-admin-retest-acceptance.md）：
  -> R1.1 PASS：make verify-frontend 退出码 0（frontend-admin type-check + Vitest 9 文件 55/55 + build；frontend-mobile type-check + build:h5 + build:mp-weixin）；后端定向单测 33/33（DemoSeedSqlTest 5 + TenantUserServiceTest 18 + TenantUserControllerTest 10）；L3 闭环（utils/download.ts 无 exportCsvBlob/fetch 死代码，现役 api/http.ts:266；QUALITY_SCORE 种子行数与 demo_seed.sql 一致：流水 18/提现 3/打款 2；frontend-admin/src 无 X-Tenant-Id、无硬编码密钥）
  -> R1.2 PASS：B1 闭环 12/12（GET /commission/rules/2001 levelRates={"1":500,"2":200}；配置页 5.00%/2.00%/理论最大 7.00%；POST /simulate 10000 分 → lines 2 条 500+200=700 分=¥7.00，tabular-nums 右对齐；明细 total=8、详情 7408/7405 200、冲正 total=1；pageerror=0，唯一 console 404 为 favicon）
  -> R1.3 PASS：26 PASS / 1 低危观察（favicon 404）：M3 面包屑 8/8（4001→4002 下钻、返回上一节点/根节点回退；路由注入 4004 验证 3 层完整与两次回退）；L1 3/3（直推有效分销商数 + .rule-summary tabular-nums）；M4 6/6（订单行/逆向单筛选无匹配 + 一键重置，受控空数据显示暂无数据）；工作台 4 卡真实 total；双通道 token 隔离不互踢
  -> R1.4 PASS：L2 闭环（GET /api/tenant/v1/users/10002/mobile → HTTP 422 / code 42200「该运营账号未绑定手机号」，不存在账号 404/40400，浏览器无痕 context fetch 同 422、pageerror=0、后端无 500/NPE）；结算账户/提现申请/外部渠道/回调日志只读回归 PASS（金额列右对齐且 tabular-nums/nowrap）
  -> R2.1 PASS：M1 闭环 13 PASS / 0 FAIL：空时间直接导出提示必须选择起止时间且 0 请求；先查询旧范围再改选超 93 天草稿不点查询直接导出提示跨度不能超过 93 天且 0 请求；近 30 天草稿不点查询直接导出 200/text/csv;charset=UTF-8/UTF-8 BOM 5 行 19 列/金额两位小数；资金流水（近 7 天草稿 200/BOM/13 行）与提现申请（新草稿 200/BOM/4 行/收款脱敏）一致；成功导出后 0.94s 再点 429/code=42900/Retry-After=8，按钮 disabled 请等待 7s 逐秒归零恢复
  -> R2.2 PASS：M2 闭环 78 PASS / 0 FAIL：跨 5 组勾选 7 项计数 1→7、编辑回显 7 项、跨组增删 8 项、组内全选清空 10→8 项其余组不受影响、收口 4 项只读权限；acc_tmp_low_user 菜单仅 12 项授权项、无导出/明文/审批按钮、直访 /tenant/system/roles 与 /users 跳 /403、接口 403/40300；清退分销商高危弹窗空原因/空确认词/未勾选/错词均拦截且取消 0 请求、4001 状态仍 ACTIVE；临时账号与角色 UI 删除后 GET /users 恢复 1 条、GET /roles 恢复 3 条、keyword=acc_tmp total=0、删除后登录 401/40101；主任务独立复核隔离 MySQL：acc_tmp_multi_role 与 acc_tmp_low_user 各 1 条均 deleted_at IS NOT NULL，基线 3 角色与 2 账号未受损
  -> 断言合计 129 PASS / 0 FAIL（R1.2 12 + R1.3 26 + R2.1 13 + R2.2 78；另有 R1.1 门禁与静态全过、R1.4 L2 续测 2 项与 4 页只读回归 PASS）；0 新增缺陷；非阻断观察：O1 /favicon.ico 404、O2 导出成功后按钮不主动预置冷却（429 后进入倒计时）、O3 外部渠道页无只读详情抽屉（以编辑抽屉验证）、O4 mobileMasked 为空时前端不渲染明文按钮（接口层验证）、O5 种子子树仅 1 层（2–3 层下钻用路由注入验证）
- 隔离环境清理确认：已停止隔离后端 PID 94772（:18603）与前端 PID 83823（:18604），docker rm -f ld-distro-dms-retest-mysql ld-distro-dms-retest-redis，删除 /private/tmp/dms-retest（含临时凭据）；复核 18601–18604 无监听（curl 000）、无 retest 容器
Result: 全部通过；最终判定 Passing（首轮 8 项缺陷 B1/M2/M3/M1/M4/L1/L2/L3 全部闭环，复测 0 新增缺陷）
Scope:
- Issue #11 frontend-admin 二次独立集成复测验收 R1.1–R2.2 与 R3 汇总清理；未改业务源码；仅重打包隔离后端（mvn -DskipTests install + dms-app repackage）并重启验证 L2
Unverified / failing:
- 无失败；未测边界：非 Chromium 浏览器、分销商通道导出、其他单据页导出、跨浏览器/无障碍专项、真实雪花 ID 数据与合法 PII 密文明文（种子占位）
```

```text
Date: 2026-12-29
Commit: 1abae57 (feat/frontend-admin-integration，Issue #11 Wave F2.1 合入后基础回归与文档同步)
Checks:
- 修正演示种子行数文档偏差：`demo_seed.sql` 实际为 `stl_ledger_entry` 18 行、`stl_withdrawal_request` 3 行（WD20260001/2/3）、`stl_payout_order` 2 行；同步更正本文件与 `docs/exec-plans/completed/2026-12-28-frontend-admin-implementation.md` 中「流水 22 / 提现 4」及 HTTP 冒烟 total 描述。
- 新增无 DOM 依赖纯函数与基础回归单测：`frontend-admin/src/utils/rolePermission.ts` + `rolePermission.spec.ts`（5 项：分组聚合、跨组勾选保留、跨组取消、分组全选合并、分组清空不覆盖）；`distributorTrail.ts` + `distributorTrail.spec.ts`（5 项：外部打开初始化单节点、名称回退、子树下钻追加、loadDetail 只回填当前节点、面包屑/返回截断）；`documentExport.ts` + `documentExport.spec.ts`（6 项：当前草稿参数覆盖陈旧参数、未点查询改选时间范围、超 93 天预检拦截、缺失时间拦截、显式 from/to 覆盖、筛选查询复制）；组件与 8 类单据页改为复用这些纯函数，未新增任何依赖。
- `cd frontend-admin && pnpm type-check && pnpm test && pnpm build` 退出码 0：vue-tsc 0 报错；Vitest 9 文件 55/55 通过；vite build 成功（仅历史 chunk 体积与动态导入提示）。
- `make verify-frontend` 退出码 0：frontend-admin `pnpm install`（already up to date）+ type-check + Vitest 9 文件 55/55 + build；frontend-mobile `pnpm install`（already up to date）+ type-check + build:h5 + build:mp-weixin 全部成功（仅 wot-design-uni sass 弃用警告）。
- 后端定向单测（JDK 21）：`mvn -pl dms-app,dms-tenant-iam -am test -Dtest=DemoSeedSqlTest,'*User*Test' -Dsurefire.failIfNoSpecifiedTests=false` 退出码 0，BUILD SUCCESS；dms-tenant-iam `TenantUserServiceTest` 18/18、dms-app `TenantUserControllerTest` 10/10 + `DemoSeedSqlTest` 5/5，合计 33/33 PASS。
Result: 全部通过（前端 55/55、后端定向 33/33、双端前端门禁 0 报错）
Scope:
- Issue #11 Wave F2.1 合入后基础范围回归单测、前端双端门禁复跑、演示种子行数文档同步与计划台账更新
Unverified / failing:
- 无失败；本轮未新增真实浏览器 E2E 重测与真实 MySQL/Redis 集成复跑，均由已有自动化与历史验收覆盖
```

```text
Date: 2026-12-29
Commit: working tree (feat/frontend-admin-integration，Issue #11 frontend-admin 独立集成验收 A1.1–A2.2)
Checks:
- 独立集成验收（隔离环境 MySQL:18601 / Redis:18602 / 后端:18603 / 前端:18604，8 个只读或受限写 `codex` 子任务；全部只验不改源码，隔离环境验收后已销毁）：
  -> A1.1 PASS：make verify-frontend 退出码 0（frontend-admin type-check + Vitest 6 文件 39/39 + vite build，frontend-mobile type-check + build:h5 + build:mp-weixin）、make verify-backend 1209/1209、DemoSeedSqlTest 4/4、SchemaGateTest 10/10；静态确认无 X-Tenant-Id、无 PlaceholderView、无硬编码密钥，双通道 Token 键独立，parseJsonPreservingIds 已接入 http.ts
  -> A1.2 conditional pass：双通道登录互切、两套 Token 并存且分别刷新不互踢、Bearer 鉴权 62/62、X-Tenant-Id 0 次、平台租户/管理员列表与详情 200、工作台四卡真实 total 1/1/1/2 并可跳转筛选列表
  -> A1.3 17 PASS / 2 FAIL / 2 未测：列表/筛选/抽屉/子树/日志通过；D1 中危 DistributorDetailDrawer.vue:84 trail 被重置无法返回上级；D2 低危 TierListView.vue 术语不统一且缺 tabular-nums；真实雪花 ID 详情与合法密文明文未测（种子占位）
  -> A1.4 主流程通过：4 订单/5 订单行/1 逆向单/归因链/统一筛选与排序/时间窗/0 导出请求/0 Vue 告警；1 项中低危缺陷：OrderItemListView.vue:323 与 ReverseOrderListView.vue:288 空态未按 hasActiveFilters 区分
  -> A1.5 13 PASS / 2 FAIL：规则列表/独立配置页/覆盖空态/试算整型分请求/明细 8 条/冲正 1 条/时间筛选/详情抽屉通过；阻断 B1：demo_seed.sql:33 用 levels 数组而 RuleConfigCodec 只解析 levelRates 对象，规则 2001 比例为空、试算返回 0 条/0 分
  -> A1.6 29 PASS / 3 未测：结算账户四桶、流水 18 条分页、打款单、提现详情 3 单、业务配置、外部渠道、回调日志 JSON 与排序白名单、角色权限树 7 组 20 点、受控雪花 ID 路由与 0 console error 通过；真实雪花 ID 数据、合法收款密文、运营账号真实手机号受种子限制未测（受控只读响应补证 30s 倒计时与销毁 PASS）；低危观察 /users/{id}/mobile 无手机号返回 500
  -> A2.1 10 PASS / 1 FAIL / 2 未测：未选时间/94 天预检/30 天导出 200+BOM+金额元 2 位/429+Retry-After=4 倒计时/无权限不渲染通过；D1 中危 OrderListView 导出按钮读旧 appliedQuery，导致忽略当前 94 天选择按旧 90 天范围误发一次 200 导出；未测订单 CSV 比例/PII 列
  -> A2.2 35 PASS / 1 FAIL / 0 未测：DangerConfirmModal 摘要/必填 reason/确认词/勾选护栏、临时渠道与一次性 Secret 展示关闭销毁、临时角色账号写入与删除、低权限菜单/按钮隐藏、直访 /tenant/system/roles 等 403 拦截通过；D1 中高危 TenantRoleFormDrawer.vue 跨权限组勾选互相覆盖最终只保留最后点击组 1 项
- 隔离环境清理：停止 18603 后端 PID 75045 与 18604 前端 PID 75057，docker rm -f ld-distro-dms-accept-mysql ld-distro-dms-accept-redis；复核 18601–18604 无监听、无 accept 容器、前后端进程已退出；临时渠道/角色/账号 6 条 `acc_tmp_` 记录 `deleted_at` 均非空（接口复核 0 残留）
Result: Failing（1 个阻断缺陷 B1、3 个中/中高危前端缺陷 M1/M2/M3、1 个中低危 M4、3 个低危 L1/L2/L3；验收断言合计 104 PASS / 6 FAIL / 7 未测）；验收计划已归档至 docs/exec-plans/completed/2026-12-29-frontend-admin-acceptance.md
Scope:
- Issue #11 frontend-admin 全量静态合规、只读浏览器链路、受控导出与 10 秒限流、隔离写操作与 RBAC 403 独立集成验收
Unverified / failing:
- 阻断 B1：demo_seed.sql:33 分润规则 JSON 结构不匹配；中高危 M2：TenantRoleFormDrawer.vue 跨权限组勾选覆盖；中危 M1：OrderListView 导出按钮读取旧 appliedQuery；中危 M3：DistributorDetailDrawer.vue:84 面包屑栈被重置；中低危 M4：订单行/逆向订单空态未按有效筛选区分；低危 L1/L2/L3：等级页术语与等宽、/users/{id}/mobile 无手机号 500、utils/download.ts 死代码
- 未测：真实雪花 ID 数据（分销商/订单/分润/结算 UI 闭环）、合法 PII 密文与运营账号真实手机号、A2.1 订单 CSV 比例/PII 列、A1.1 真实 MySQL+Redis DemoSeedDataMysqlRedisIntegrationTest
```

```text
Date: 2026-12-29
Commit: working tree (feat/frontend-admin-integration，Issue #11 演示种子补充与测试验证)
Checks:
- 演示种子 `dms-app/src/main/resources/db/demo/demo_seed.sql` 补充订单/订单行/归因快照/逆向单/分润明细/冲正/流水/提现/打款/回调日志/待审核分销商演示数据，固定 ID、`INSERT IGNORE` 幂等、金额/比例/时间均使用演示静态值，不含真实密钥或个人信息。
- 新增 `DemoSeedSqlTest`（静态门禁 4 项）：覆盖 10 张业务单据表、全部 INSERT 使用 `INSERT IGNORE`、无敏感模板、含 `PAY_FAILED`/`PENDING_REVIEW`/`PENDING` 示例。
- 新增 `DemoSeedDataMysqlRedisIntegrationTest`（真实 MySQL + Redis 1 项）：连续两次执行 `demo_seed.sql` 幂等；租户 1 经真实查询服务可读出订单 4、订单行 5、逆向单 1、分润明细 8（SETTLED/PENDING/FULLY_REVERSED）、冲正 1、账户四桶余额、流水 18、提现 3（WD20260001/2/3）、打款 2、回调 2、待审核分销商 ≥1；账户余额与流水按桶汇总严格一致（5001=460/0/500/0，5002=400/2000/3000/0）。
- `make verify-backend` 退出码 0：dms-app 373/373 通过（含新增静态 4 项），全部 8 模块 BUILD SUCCESS。
- `make verify-integration` 退出码 0：39/39 通过（原 38 + 新增 1）。
- 真实 HTTP 冒烟（本地 8080，dev profile，租户账号 DEMO_TENANT/demo_admin）：`/orders` total=4、`/orders/items` total=5、`/reverse-orders` total=1、`/commission/records` total=8、`/commission/reversals` total=1、`/settlement/accounts` total=3、`/settlement/ledger` total=18、`/settlement/withdrawals` total=3（含 PENDING_REVIEW WD20260002）、`/settlement/payouts` total=2（含 PAY_FAILED PO20260002）、`/integration/callbacks` total=2、`/distributors` total=4。
Result: 全部通过（后端 373/373、集成 39/39、HTTP 冒烟各列表均有数据）
Scope:
- Issue #11 演示种子补充与测试验证；未改后端业务逻辑与数据库迁移脚本
Unverified / failing:
- 无失败；本次未做浏览器端重跑（改由 HTTP 接口与查询服务断言覆盖）
```

```text
Date: 2026-12-29
Commit: working tree (feat/frontend-admin-integration，T3.3 真实后端 + 浏览器核心链路联调验收)
Checks:
- make verify-frontend（退出码 0）
  -> frontend-admin：pnpm install + vue-tsc --noEmit PASS + vitest run 6 files / 39 tests PASS（含新增 src/utils/__tests__/json.spec.ts 3 项：雪花 ID 字符串化、字符串内长数字不受影响、负数/安全整数原样）+ vite build 成功（约 2.92s，仅有历史 chunk >500 kB 提示）
  -> frontend-mobile：pnpm install + vue-tsc --noEmit + build:h5 + build:mp-weixin 均成功（仅 wot-design-uni sass 弃用警告）
- 真实本地后端与浏览器联调（Colima + MySQL 8.0 + Redis 7 + make demo-up 导入 db/demo/demo_seed.sql；63M 可执行 JAR 启动于 127.0.0.1:8080，dev profile；frontend-admin Vite dev 127.0.0.1:5173 代理 /api；Orca 内置浏览器 orca browser）：
  -> 平台端：/platform/login 登录 → /platform/tenants 租户列表（DEMO_TENANT）→ 详情抽屉 → 业务配置快照抽屉（结算窗口 7 天/最大分润层级 2 等真实值）→ /platform/admins 平台管理员列表（当前账号 10001）
  -> 双通道隔离：同浏览器另一标签页 /tenant/login 登录 DEMO_TENANT/demo_admin，localStorage 中 dms_platform_token 与 dms_tenant_token 同时存在且 same:false；租户接口请求头无 X-Tenant-Id（HAR 复核 0 次）
  -> 租户端工作台：4 张待办卡片（待审核分销商/待审批提现申请/失败待重试打款执行单/待结算挂起分销订单）均加载真实总数
  -> 分销商：列表（演示根/下级分销商）；详情抽屉基本信息 + 下级子树（共 1 个下级节点）；变更日志 Tab 可见；新建本地演示分销商 13900001234 列表点击“查看明文”显示 13900001234 与“29s 后隐藏”倒计时；新建分销商详情下级子树空态“暂无下级分销商”
  -> 分销订单：未选时间点导出预检提示“导出必须同时选择开始时间与结束时间”；开始 2026-01-15 / 结束 2026-12-30 预检“导出时间跨度不能超过 93 天”；近 90 天 + 查询后导出成功（SECURITY_AUDIT outcome=SUCCESS，CSV 下载）；连续点击触发真实 429（SECURITY_AUDIT outcome=RATE_LIMITED），按钮禁用并显示“请等待 8s”倒计时与“导出过于频繁，请 9 秒后重试”
  -> 分润规则：/tenant/commission/rules 规则列表 → “配置与试算”独立页；第 1 级比例改 10.00% 保存成功（version v2，SECURITY_AUDIT 记录）；执行在线试算得到 1 条直推分润明细：基数 ¥100.00、比例 10.00%、预计分润 ¥10.00、合计 ¥10.00
  -> 提现申请：列表（WD2137723410395750402，分销商 2137723311162712065）→ 详情抽屉 → 收款信息明文查看“demo-payee@example.test (演示收款人)”+“29s 后隐藏” → “审批通过”弹出高危二次确认弹窗（含受影响对象、提示不可撤回、原因必填，取消不提交）→ “拒绝”弹窗空原因校验“请填写操作原因”，填写原因后确认状态变更为“已拒绝”
  -> 控制台：新建标签页完成分销商详情/子树/提现详情后仅 [vite] connecting/connected debug 日志，0 error/warning，无未捕获 JS/Promise 异常
- 联调中发现并修复的缺陷：
  -> D1 雪花 ID 精度丢失：Long 雪花 ID 2137723410399944706 经 JSON.parse 舍入为 2137723410399944700，提现详情请求 404“提现申请不存在”；修复：新增 src/utils/json.ts（parseJsonPreservingIds 将超出安全整数的 JSON 整数字面量保留为字符串），接入 src/api/http.ts axios transformResponse；新增 json.spec.ts 3 项；复测提现详情/明文/拒绝与新建分销商详情均正常
  -> D2 ID 类型与 UI 告警：新增 EntityId = string | number 收敛 api/*.ts 与详情抽屉/列表页 ID 字段与参数类型，修复 Vue prop type 告警；RuleSimulatePanel row-key 去除 index 参数、WithdrawalDetailDrawer / DistributorDetailDrawer a-descriptions span 配平，复测控制台 0 error/warning
- 环境说明与未测项：
  -> 本次联调时本地演示库订单/分润明细/打款执行单等表 0 行，订单列表/分润明细/打款单仅验证空态与导出/限流/预检；**2026-12-29 后续已在 `demo_seed.sql` 补充订单/订单行/归因快照/逆向单/分润明细/冲正/流水/提现/打款/回调/待审核分销商演示数据**（提交 `6048e56`），并用 `DemoSeedSqlTest`（4 项）与 `DemoSeedDataMysqlRedisIntegrationTest`（1 项真实 MySQL+Redis）及真实 HTTP 列表接口验证各表不再为空态，详见上方 2026-12-29「演示种子补充与测试验证」记录；种子分销商密文为演示占位串，明文查看返回 400 属数据占位，已用新建本地演示分销商验证通过
  -> 浏览器测试仅覆盖 orca 内置浏览器（Chromium），未测 Safari/Firefox；无障碍专项未测
Result: 全部通过（make verify-frontend 0 报错；核心链路浏览器实测通过，0 未捕获异常）
Scope:
- Issue #11 frontend-admin 真实后端联调、雪花 ID 修复、EntityId 类型收敛、执行计划归档与 QUALITY_SCORE 登记
Unverified / failing:
- 无失败；生产备份恢复演练、跨浏览器/无障碍专项仍为 Not measured
```

```text
Date: 2026-12-28
Commit: aaec828 (feat/document-query-csv-export，Codex 独立集成验收 A1–A5 收口)
Checks:
- 独立黑盒与静态集成验收 A1–A5（主智能体维护 MySQL 8.0.46 + Redis 7 及 :18501/:18502/:18503 隔离实例；全部验收子任务委派 codex 只验不改代码、不动环境）：
  -> A1 PASS：Schema SHA-256 零漂移（9 个新增 DATETIME(3) 业务时间列）；6 模块 src/main 0 ${...} / 0 .last( / 0 跨模块直查；租户 8/8 双权限 AND、14/14 filterSummary 无 PII；OpenAPI 116 路径 / 28/28 参数统一且无旧参数（附 2 项既有历史范围外观察项）
  -> A2 PASS（45/45，:18503 独占 Outbox）：开放回调显式时间与缺省回退、expected_settle_at(+7d)、2 条分润 FULLY_REVERSED 且 reversed_at 精准落库、提现 terminated_at 与打款 failed_at 落库；日志尾部 0 未捕获异常（观察：未启 mock payout，paid_at 成功路径按 Fail-Closed CHANNEL_NOT_CONFIGURED 拒绝，已由集成测试/单测覆盖）
  -> A3 PASS（58/58，:18501）：8 类单据代表性 timeField [from,to)、sortBy/sortDir、订单行与打款单独立分页、分销商订单行隔离与非法参数 400
  -> A4 PASS（52/52，:18501）：匿名 401、OPERATOR 无 export:execute 403(40300)、租户导出 200、伪造 X-Tenant-Id 跨租户隔离、分销商仅本人/越权 403/冻结 40305、不存在路径 404、缺时间窗/超 93 天 400、真实 Redis 限流 429(42900)+Retry-After(9/59)
  -> A5 PASS（42/42，:18502 小上限 max-rows=2）：租户与分销商超限均返回 422(42219) JSON 无 BOM/CSV 流出；代表性 CSV 通过 BOM、中文表头、RFC-4180、公式注入前置单引号、脱敏无明文 PII、负数金额与百分比；8 条 SECURITY_AUDIT 日志完整无 PII
  -> A6 清理核查：:18501/:18502/:18503 已按 PID 停服且端口无监听；临时 JAR/日志/凭据/脚本已删；tnt_tenant=0、cmn_outbox_event=0、临时平台账号已删、Redis dms:export:rl:*=0
Result: Passing（累计独立黑盒断言 197/197 PASS，0 阻断/高危/中危缺陷）；验收计划已归档至 docs/exec-plans/completed/2026-12-28-document-query-and-export-acceptance.md
Scope:
- Issue #9 / 013 设计 8 类核心业务单据时间字段补齐、统一查询与双通道受控 CSV 导出独立集成验收
Unverified / failing:
- 无阻断缺陷；A2 的提现 paid_at 成功路径在无 mock payout 环境下按 Fail-Closed 拒绝（观察项），前端双端构建与真实浏览器 E2E、生产备份恢复演练仍为 Not measured
```

```text
Date: 2026-12-28
Commit: e3eca00 (feat/document-query-csv-export，T8 全量门禁回归与文档收口)
Checks:
- make generate-db-schema：Generated docs/generated/db-schema.md with 26 tables (sha256=c196515b39b3075dac7d5704cafe11336f58495457e1f12678e91a52aa5a0592)，git diff docs/generated/db-schema.md 无漂移（0 行变更）
- make verify-backend（JDK 21）：BUILD SUCCESS，1205/1205 PASS（0 failures/errors/skipped）
  -> dms-common 62 + dms-tenant-iam 146 + dms-distributor 110 + dms-order 128 + dms-commission 197 + dms-settlement 119 + dms-integration 74 + dms-app 369
- make verify-integration（本地 .env + 真实 MySQL 8.0.46 + Redis 7）：BUILD SUCCESS，38/38 PASS（0 failures/errors/skipped）
  -> DocumentTimeQueryMysqlRedisIntegrationTest 2 + DocumentExportSecurityMysqlRedisIntegrationTest 2 + OrderMysqlRedisIntegrationTest 5 + IamMysqlRedisIntegrationTest 2 + DistributorMysqlRedisIntegrationTest 7 + MysqlRuntimeIntegrationTest 3 + SettlementPayoutMysqlRedisIntegrationTest 4 + CommissionOutboxMysqlRedisIntegrationTest 4 + SettlementLedgerMysqlRedisIntegrationTest 4 + IntegrationMysqlRedisIntegrationTest 5
Result: 全部通过（PASS）
Scope:
- Issue #9 / 013 业务时间补齐、统一查询与双端受控 CSV 导出全量后端单测、真实 MySQL/Redis 集成测试与 Schema 无漂移复核，以及 QUALITY_SCORE.md、AGENTS.md、PLANS.md 与执行计划归档
Unverified / failing:
- 无失败；前端双端构建本轮未复跑（历史通过），受控导出独立浏览器 E2E、生产备份恢复演练与真实浏览器 E2E 仍为 Not measured；Draft PR #10 推送与更新由协调者统一执行
```

```text
Date: 2026-12-28
Commit: b64c8c0 (feat/commission-module，Codex R1 独立定向复测收口)
Checks:
- 静态复审：DatabaseActiveRuleProvider.java 0 处 .last(；OutboxEventDispatcher 5 档退避（10/30/120/600/1800s）与第 6 次失败置 FAILED；IamWebMvcConfig/CorsProperties/application-prod.yml 仅放行 /api/** 白名单来源（开发默认 localhost/127.0.0.1，生产默认空拒绝，无 credentials）
- make verify-backend（JDK 21）：1097/1097 PASS（含 DatabaseActiveRuleProviderTest 4/4、OutboxEventDispatcherTest 10/10、IamWebMvcConfigTest 7/7）
- make verify-integration（真实 MySQL 8.0.46 + Redis 7）：34/34 PASS
- 真实 HTTP/MySQL 黑盒（:18406，/tmp/dms-commission-r1.jar）：
  -> CORS 预检：/api/tenant/v1/commission/rules、/api/distributor/v1/commission/summary 带 Origin http://localhost:5173 返回 200 + ACAO，带 https://evil.example.com 返回 403 无 ACAO；/actuator/health 运维探针按最小暴露面保持拒绝浏览器 CORS（已确认）
  -> Outbox 5 档退避：驱动 6 次损坏事件失败，前 5 次保持 NEW 且实测退避精确为 10s / 30s / 120s / 600s / 1800s，第 6 次转 FAILED（retry_count=6，next_retry_at=NULL）
  -> 清理核查：:18406 已按 PID 停服无监听，临时 JAR/日志/脚本已删除，cmn_outbox_event 0 行、0 残留
Result: PASS（3 项验收观察全部关闭，0 遗留缺陷）
Scope:
- dms-commission 验收观察项修复（b64c8c0）的独立源码复审、全量回归与真实 HTTP/MySQL 黑盒复测
Unverified / failing:
- 无；受控 CSV 导出、生产备份恢复演练与真实浏览器 E2E 仍为 Not measured
```

```text
Date: 2026-12-28
Commit: working tree (fix/commission 3 observations: .last removal, 1800s backoff, configurable CORS)
Checks:
- make verify-backend（JDK 21）：BUILD SUCCESS，1097/1097 PASS（0 failures/errors/skipped）
  -> dms-common 38 + dms-tenant-iam 146 + dms-distributor 110 + dms-order 110 + dms-commission 193 + dms-settlement 107 + dms-integration 73 + dms-app 320
  -> 新增 DatabaseActiveRuleProviderTest 4 项（selectPage(Page(1,1,false)) 无 .last/LIMIT、无规则/空结果返回 empty）；IamWebMvcConfigTest 7 项（+3：预检合法 Origin 200 + Access-Control-Allow-Origin、非法 Origin 403、空配置拒绝全部来源）；OutboxEventDispatcherTest 10 项（完整 5 档退避 10/30/120/600/1800s，第 6 次失败置 FAILED）
- make verify-integration（本地 .env + 真实 MySQL 8.0.46 + Redis 7）：BUILD SUCCESS，34/34 PASS（0 failures/errors/skipped）
- grep -c '.last(' DatabaseActiveRuleProvider.java：0
Result: 全部通过（3 项独立验收观察已修复，全量单测与真实集成测试全绿）
Scope:
- DatabaseActiveRuleProvider 参数化分页、OutboxEventDispatcher 退避/死信边界、IamWebMvcConfig 可配置 CORS 放行及对应单测
Unverified / failing:
- 无；真实浏览器跨域 E2E 仍未执行（Not measured）
```

```text
Date: 2026-12-28
Commit: working tree (feat/commission-module，A9 独立验收收口与文档登记)
Checks:
- dms-commission 独立集成验收 A1–A9（只验不改 Java 业务源码/测试/DDL，0 源码改动）
  -> A1 PASS：MySQL 8.0.46 / Redis 7.4.12 PONG / 26 表 0 漂移 / 63M 可执行 JAR / :18400 UP 0 堆栈
  -> A2 PASS（核心 5/5）：domain 零框架/单向依赖/逆向零回读/缓存 afterCommit/双端权限；记录 2 项低危观察：① DatabaseActiveRuleProvider.java:43 含硬编码 .last("LIMIT 1") 无注入风险但建议改参数化分页；② OutboxEventDispatcher.java:86-110 在 maxRetries=5 时第 5 次直接置 FAILED 导致退避末项 1800s 未触发；另有 application-dev.yml 既有 dev DEBUG 范围观察
  -> A3 PASS：双轮 0 flake，dms-commission 189/189、dms-app 专项+门禁 75/75、make verify-integration 34/34
  -> A4 PASS（124/124，:18401，0 缺陷，0 残留）
  -> A5 PASS（77/77，:18402，0 缺陷，0 残留）
  -> A6 PASS（163/163，:18403 独占 Outbox，18 条 Outbox 全 SENT，四桶逐桶 SUM == 余额，0 缺陷，0 残留）
  -> A7 PASS（40/40，:18405 独占 Outbox，乱序自愈/0 分润/5 次退避转 FAILED/幂等重放全过，实测退避 10s/30s/120s/600s 后转 FAILED，0 新缺陷，0 残留）
  -> A8 PASS（45/45，:18404，OpenAPI 18/18 分润端点、四通道零干扰、匿名 401、X-Trace-Id、日志 0 堆栈 0 明文；记录全仓既有观察：应用未配全局 CORS，带 Origin 的浏览器预检 4 路径返回 403，普通 OPTIONS 200）
  -> A9 PASS：/tmp/dms-commission-accept.jar、/tmp/dms-cms-a*.log 与本次验收脚本/缓存已清理；18400–18405 均无监听；tnt_tenant 仅 DEMO_TENANT（id=1），cmn_outbox_event 0 行
  -> 独立黑盒 HTTP/DB/Redis 核心断言累计：449/449 PASS（A4 124 + A5 77 + A6 163 + A7 40 + A8 45），0 阻断/高危/中危缺陷
Result: Passing（0 阻断缺陷；3 项观察已于 2026-12-28 修复并通过全量回归）；验收计划已归档至 docs/exec-plans/completed/2026-12-28-dms-commission-acceptance.md
Scope:
- dms-commission 模块（规则/覆盖 CRUD、试算、Redis 规则缓存、双端只读与汇总、正逆向订单事件消费、OutboxEventDispatcher 与事件桥接）独立集成验收 A1–A9
Unverified / failing:
- 无阻断/高危/中危缺陷；受控 CSV 导出、生产备份恢复演练与真实浏览器 E2E 仍为 Not measured
```

```text
Date: 2026-12-28
Commit: working tree (feat/commission-module，T10 全量门禁复核与文档收口)
Checks:
- make generate-db-schema：Generated docs/generated/db-schema.md with 26 tables (sha256=2fd2c852098c3d3095d32a18e6e992bb2b8c1138d12e0bd9ea6391803221d404)，git diff docs/generated/db-schema.md 无漂移（0 行变更）
- make verify-backend：BUILD SUCCESS，1090/1090 PASS（0 failures/errors/skipped）
  -> dms-common 38 + dms-tenant-iam 146 + dms-distributor 110 + dms-order 110 + dms-commission 189 + dms-settlement 107 + dms-integration 73 + dms-app 317
- make verify-integration（本地 .env + 真实 MySQL 8.0.46 + Redis 7）：BUILD SUCCESS，34/34 PASS（0 failures/errors/skipped）
  -> OrderMysqlRedisIntegrationTest 5 + IamMysqlRedisIntegrationTest 2 + DistributorMysqlRedisIntegrationTest 7 + MysqlRuntimeIntegrationTest 3 + SettlementPayoutMysqlRedisIntegrationTest 4 + CommissionOutboxMysqlRedisIntegrationTest 4 + SettlementLedgerMysqlRedisIntegrationTest 4 + IntegrationMysqlRedisIntegrationTest 5
Result: 全部通过（PASS）
Scope:
- 全量后端门禁、真实 MySQL/Redis 集成门禁、Schema 生成物无漂移复核，以及 006、ARCHITECTURE.md、AGENTS.md、QUALITY_SCORE.md、PLANS.md 与执行计划归档
Unverified / failing:
- 无；受控 CSV 导出、生产备份恢复演练与真实浏览器 E2E 仍为 Not measured（dms-commission 独立 HTTP 黑盒验收见上方 449/449 记录）
```

```text
Date: 2026-12-28
Commit: working tree (feat/integration-module，基线 eb3542d；合并 dms-settlement 与 dms-integration 后文档与基线核对)
Checks:
- node scripts/generate-db-schema.mjs：Generated docs/generated/db-schema.md with 26 tables (sha256=2fd2c852098c3d3095d32a18e6e992bb2b8c1138d12e0bd9ea6391803221d404)，git diff 0 漂移；V1 同时包含 stl_ledger_entry.biz_type 的 MANUAL_CLEARANCE 注释与 int_channel_config.uk_channel_app_key(channel_type, app_key, delete_token) 唯一键
- JAVA_HOME=/opt/homebrew/opt/openjdk@21 PATH="/opt/homebrew/opt/openjdk@21/bin:$PATH" mvn test：943/943 PASS（dms-common 38 + dms-tenant-iam 146 + dms-distributor 109 + dms-order 110 + dms-commission 98 + dms-settlement 107 + dms-integration 73 + dms-app 262，0 failures/errors/skipped）
- make verify-frontend：exit 0（frontend-admin vue-tsc + vite build；frontend-mobile type-check + build:h5 + build:mp-weixin）
- make verify-integration：本轮未执行（合并后真实 MySQL/Redis 集成测试复跑为 Not measured；历史主分支 25/25、集成分支 22/22 记录保留为历史事实）
Result: 全部通过（PASS；文档现状与当前工作树一致）
Scope:
- 文档核对与更新：ARCHITECTURE.md、AGENTS.md、docs/QUALITY_SCORE.md、docs/design-docs/011-integration-acl-callback-and-payout-spi.md、docs/exec-plans/completed/2026-12-28-dms-integration-*.md、docs/SECURITY.md、docs/RELIABILITY.md、README.md
Unverified / failing:
- 合并后真实 MySQL/Redis 集成测试（make verify-integration）未在本轮复跑；真实第三方支付/打款网关、受控 CSV 导出、生产备份恢复演练与真实浏览器 E2E 仍为 Not measured
```

```text
Date: 2026-12-28
Commit: working tree (dms-settlement D1 修复 + Codex R1 独立定向复测 PASS)
Checks:
- D1 源码与回归测试复审（PASS）
  -> PayoutExecutionService.java 全文 0 处 ex.getMessage()/getLocalizedMessage() 写入 WARN 日志、入库 failMessage 或响应体；原 192–193 行仅记录 errorType=ex.getClass().getSimpleName()，原 272、307 行改为固定安全文案「打款通道调用异常」/「打款查单调用异常」
  -> PayoutExecutionServiceTest 13 项（新增 PII 防泄露回归覆盖 submitPayout、queryPayout、reconcileSingleCandidate 三条异常路径，含日志与落库 failMessage 零明文卡号/openId/姓名断言）
- 独立复跑验证命令（JDK 21，0 代码修改）
  -> JAVA_HOME=/opt/homebrew/opt/openjdk@21 PATH="/opt/homebrew/opt/openjdk@21/bin:$PATH" mvn -pl dms-settlement test：107/107 PASS（0 failures/errors/skipped）
  -> JAVA_HOME=/opt/homebrew/opt/openjdk@21 PATH="/opt/homebrew/opt/openjdk@21/bin:$PATH" mvn -pl dms-app -Dtest=SourceArchitectureGuardTest,SchemaGateTest,PayoutChannelConfigTest,PayoutQuerySchedulerTest test：25/25 PASS（PayoutChannelConfigTest 6 + PayoutQuerySchedulerTest 5 + SourceArchitectureGuardTest 4 + SchemaGateTest 10）
  -> 加载主仓库 /Volumes/Data_Mac/Workspace/orca/workspaces/ld-distro-dms/.env 复跑 make verify-integration：25/25 PASS（Order 5 + Distributor 7 + Iam 2 + MysqlRuntime 3 + SettlementLedger 4 + SettlementPayout 4）
  -> 全量 mvn test：824/824 PASS（dms-common 38 + dms-tenant-iam 146 + dms-distributor 109 + dms-order 110 + dms-commission 98 + dms-settlement 107 + dms-app 216，0 failures/errors/skipped）
- 独立 HTTP 黑盒累计：376/376 PASS（A4 66 + A5 79 + A6 67 + A7 104 + A8 60）
Result: 全部通过（PASS，0 遗留缺陷，判定 Passing）
Scope:
- dms-settlement 模块（D1 修复后的 PayoutExecutionService、PayoutExecutionServiceTest、dms-app 门禁、真实 MySQL/Redis 集成测试与全量后端测试）
Unverified / failing:
- 无遗留 dms-settlement 缺陷；dms-integration（含 /api/open/** 验签与受控 CSV 导出）、生产备份恢复演练与真实浏览器 E2E 验收仍为 Not measured
```

```text
Date: 2026-12-28
Commit: working tree (dms-integration D1 修复 + Codex R1 独立定向复测 PASS；基线 272d07a)
Checks:
- R1 定向复测与文档归档（只验不改业务代码，0 源码/测试/DDL 修改）
  -> 单测与配置守卫（JDK 21）：DevLoggingConfigGuardTest 2 + SourceArchitectureGuardTest 4 + SchemaGateTest 10 = 16/16 PASS（0 failures/errors/skipped）
  -> 可执行 JAR 重建（JDK 21，不改 POM）：mvn -DskipTests -pl dms-app -am install && mvn -DskipTests -pl dms-app package spring-boot:repackage -> 63M /tmp/dms-app-int-retest.jar（Main-Class: org.springframework.boot.loader.launch.JarLauncher；BOOT-INF/classes/application-dev.yml 含 ChannelConfigMapper: INFO）
  -> dev profile 真实 HTTP/MySQL/Redis 定向复测（:18314，独立隔离库 ld_distro_dms_r1，settlement-scan-initial-delay-ms=3600000，日志 /tmp/dms-r1.log）：23/23 PASS
     - 平台登录 200 -> 创建随机租户 200（tenantId=2137450621021556738）-> 租户登录 200 -> 创建等级/分销商 200
     - 创建 MALL_WEBHOOK 渠道 200：plainSecret 64 位一次性回显、cipher_old 读取成功（v1: 密文，不含明文）
     - 旧密钥合法签名回调 POST /api/open/v1/orders/paid -> 200（orderStatus=PAID）
     - POST /api/tenant/v1/integration/channels/{id}/rotate-secret -> 200：newSecret 64 位且与旧密钥不同、cipher_new 已更新
     - 旧密钥回调 -> 401；新密钥回调 -> 200
  -> /tmp/dms-r1.log 严格扫描（166 行；另独立 grep 复核）：plainSecret 出现 0 次、newSecret 出现 0 次、cipher_old 出现 0 次、cipher_new 出现 0 次、ChannelConfigMapper 的 ==> Parameters: 行 0 行、未捕获异常堆栈 0 行（总 ==> Parameters 38 行均为非敏感 Mapper）
  -> 清理：:18314 进程已停止；ld_distro_dms_r1 临时库、Redis 测试 key、/tmp/dms-app-int-retest.jar、/tmp/dms-r1.log 已清理，0 残留
  -> make verify（JDK 21，exit 0）：generate-db-schema 26 tables 0 drift（sha256=89829a3fed1ae4a3d677f7f5a59e000a09d895831f352afae0249f79d947bf01）；verify-backend 799/799 PASS（dms-common 38 + dms-tenant-iam 146 + dms-distributor 109 + dms-order 110 + dms-commission 98 + dms-integration 73 + dms-app 225）；verify-frontend 双端构建通过
- dms-integration 独立集成验收最终闭环（A1–A10 + R1）：真实 HTTP/DB/Redis 黑盒断言累计 260/260 全部通过（A4 58 + A5 52 + A6 35 + A7 62 + A8 12 + A9 39 + R1 2 项 D1 定向复测），0 遗留缺陷，最终判定 Passing
Result: 全部通过（PASS，0 遗留缺陷）；验收计划已归档至 docs/exec-plans/completed/2026-12-28-dms-integration-acceptance.md
Scope:
- dms-integration 模块与 dms-app 开放回调/租户集成治理装配（D1 修复后的单测/配置守卫、真实 dev profile HTTP/MySQL/Redis 复测、日志零泄露与全量门禁）
Unverified / failing:
- 无遗留 dms-integration 缺陷；dms-settlement 模块、受控 CSV 导出、真实第三方支付/打款网关、生产备份恢复演练与真实浏览器 E2E 验收仍为 Not measured
```

```text
Date: 2026-12-28
Commit: working tree (dms-settlement A1–A10 独立集成验收)
Checks:
- A1 环境/Schema/JAR 与健康冒烟（PASS）
  -> MySQL 8.0.46 healthy + Redis 7.4.12 PONG；26 张 InnoDB 表 0 漂移；65.6M 可执行 JAR
  -> 本地测试库修复 V1 checksum=175290441 后 :18300 /actuator/health 返回 UP 并释端口
- A2 真实 MySQL/Redis 集成基线（PASS）
  -> make verify-integration：25/25 PASS（0 flakes）；dms-settlement 单测 105/105 PASS
- A3 源码静态合规与 011 契约审计（FAIL，7/8 PASS，4 门禁测试 25/25 PASS）
  -> 捕获 D1：PayoutExecutionService.java:192-193,272,307 将三方通道异常原始 ex.getMessage() 直接写入 WARN 日志与 failMessage（落库并返回响应），未做 PII 脱敏/清洗，存在明文卡号/账号/姓名/openId 透传泄露风险
- A4 租户端账户/流水/止付/人工核销/清退守卫 HTTP + DB 黑盒（PASS，66/66，端口 18311）
  -> 0 缺陷，进程已停、MySQL/Redis 零残留
- A5 提现审批/打款三态重试（attempt_no=2）/驳回/终止状态机 HTTP + DB 黑盒（PASS，79/79，端口 18312）
  -> 0 缺陷，进程已停、MySQL/Redis 零残留
- A6 分销商端/自动免审/单笔在途/默认 Fail-Closed HTTP + DB 黑盒（PASS，67/67，端口 18313）
  -> 0 缺陷，进程已停、MySQL/Redis 零残留
- A7 三渠道 PII 加密/脱敏/PII_DECRYPT 权限与日志审计 HTTP + DB 黑盒（PASS，104/104，端口 18314）
  -> 0 缺陷；日志 5 条 AUDIT payee_plaintext_viewed，0 明文/Token 泄露；进程已停、零残留
- A8 跨租户隔离/伪造 X-Tenant-Id/跨通道/RBAC 矩阵/停用冻结/参数边界 HTTP 黑盒（PASS，60/60，端口 18315）
  -> 0 缺陷，进程已停、MySQL/Redis 零残留
- A9 资金边界与并发/调度对抗复验（PASS，4/4 维度）
  -> 26 单测 + 5 调度单测 + 8 集成测试全绿，0 阻断缺陷
- A10 汇总判定与清理（PASS）
  -> /tmp/dms-settlement-acceptance.jar 已删除；端口 18300/18311/18312/18313/18314/18315 lsof 均无残留监听
- 独立 HTTP 黑盒累计：376/376 PASS（A4 66 + A5 79 + A6 67 + A7 104 + A8 60），0 FAIL
Result: Failing（D1 修复后由 R1 定向复测升级为 Passing，见上方 R1 记录）
Scope:
- dms-settlement 模块（账户/四桶账本/提现审批/两阶段打款/查询 Facade、dms-app 双端结算 Controller、默认打款通道配置、PayoutQueryScheduler、清退守卫）独立集成验收 A1–A10
Unverified / failing:
- D1（高危，PII 泄露）：PayoutExecutionService.java:192-193,272,307 将三方通道异常原始 ex.getMessage() 直接写入 WARN 日志与 failMessage，未做 PII 脱敏/清洗
- dms-integration（含 /api/open/** 验签与受控 CSV 导出）、生产备份恢复演练与真实浏览器 E2E 验收仍为 Not measured
```

```text
Date: 2026-12-28
Commit: working tree (dms-settlement 模块实现 + 真实 MySQL/Redis 集成测试；后续 D1 修复增补 2 项 PII 回归后最终为 dms-settlement 107 项单测 / 全量 824 项测试，见上方 R1 记录)
Checks:
- make verify (JDK 21, exit code 0)
  -> JAVA_HOME=/opt/homebrew/opt/openjdk@21 PATH="/opt/homebrew/opt/openjdk@21/bin:$PATH" make verify
  -> generate-db-schema: 26 tables (sha256=cada59d940687334345aee3358bb92348ed8c0aff7f3e96ec12d482d1a32b422), 0 drift
  -> verify-backend: dms-common 38 + dms-tenant-iam 146 + dms-distributor 109 + dms-order 110 + dms-commission 98 + dms-settlement 105 + dms-app 216 = 822 tests, 0 failures/errors/skipped
     dms-settlement 分布：SettlementLedgerServiceTest 15、WithdrawalRequestServiceTest 24、PayoutExecutionServiceTest 11、TenantSettlementQueryServiceTest 11、DistributorSettlementQueryServiceTest 9、SettlementAccountServiceTest 11、WithdrawalFeeCalculatorTest 9、PayeeInfoCodecTest 6、ManualClearanceServiceTest 5、SettlementAccountFacadeImplTest 4（合计 105）
     dms-app 含：TenantSettlementControllerTest 16、DistributorSettlementControllerTest 8、PayoutQuerySchedulerTest 5、PayoutChannelConfigTest 6、DistributorWiringConfigTest 8、SourceArchitectureGuardTest 4、SchemaGateTest 10、DistributorSecurityRegressionTest 7、IamSecurityRegressionTest 6、OrderMysqlRedisIntegrationTest 默认排除
     BUILD SUCCESS (9 reactor modules incl. parent)
  -> verify-frontend: frontend-admin (vue-tsc + vite build, 3266 modules, built in 2.17s) 与 frontend-mobile (type-check + build:h5 + build:mp-weixin) 全部通过
- make verify-integration (JDK 21 + 本地真实 MySQL 8.0.46 + Redis 7, exit code 0)
  -> set -a && . /Volumes/Data_Mac/Workspace/orca/workspaces/ld-distro-dms/.env && set +a && JAVA_HOME=/opt/homebrew/opt/openjdk@21 PATH="/opt/homebrew/opt/openjdk@21/bin:$PATH" make verify-integration
  -> 25/25 passed: OrderMysqlRedisIntegrationTest 5/5 + IamMysqlRedisIntegrationTest 2/2 + DistributorMysqlRedisIntegrationTest 7/7 + MysqlRuntimeIntegrationTest 3/3 + SettlementPayoutMysqlRedisIntegrationTest 4/4 + SettlementLedgerMysqlRedisIntegrationTest 4/4
  -> dms-settlement 相关集成测试 8/8：四桶账本/逆向冲正/人工核销/账户止付与提现审批/两阶段非事务打款编排/超时与滞留 INIT 查单收敛/收款 PII 落库与脱敏
  -> BUILD SUCCESS
Result: 全部通过（make verify PASS + make verify-integration PASS；独立 HTTP 黑盒验收随后由 A1–A10/R1 完成并判定 Passing，见上方记录）
Scope:
- dms-settlement 模块（账户/四桶账本/逆向冲正/人工核销/提现/打款编排/查询 Facade，105 项单测）、dms-common 结算错误码 42210–42216、dms-app 双端结算 Controller、默认 PayoutChannelPort 装配、PayoutQueryScheduler（ShedLock）与 2 套真实 MySQL/Redis 集成测试
Unverified / failing:
- 本记录时点 dms-settlement 独立 HTTP 黑盒端到端验收尚未执行，随后已由 A1–A10/R1 验收覆盖（376/376 PASS，判定 Passing）；dms-integration（含 /api/open/** 验签与受控 CSV 导出）、生产备份恢复演练与真实浏览器 E2E 验收为 Not measured
```

```text
Date: 2026-12-28
Commit: working tree (dms-integration Codex A1–A10 独立集成验收；基线 272d07a)
Checks:
- dms-integration Codex A1–A10 独立集成验收（只验不改业务代码，0 源码/测试/DDL 修改）
  -> A1 PASS：MySQL 8.0.46 healthy、Redis 7.4.12 PONG、make generate-db-schema 26 表 0 漂移（int_channel_config 含 uk_channel_app_key）；JDK 21 打包 63M /tmp/dms-app-int-accept.jar，:18300/actuator/health 返回 200 UP（已停进程）
  -> A2 PASS：make verify-integration 22/22 PASS（0 flake，14.996s）+ dms-integration 单测 73/73 PASS + dms-app 专项 58/58 PASS（合计 153/153）
  -> A3 PASS（7/7）：64 个新增文件静态审计 0 缺陷（0 ${...} / .last( / SQL 拼接；单向依赖无违规；PayoutGatewayService 无 @Transactional；SimulatedPayoutChannelAdapter 有 @Profile("!prod")；OpenCallbackAuthFilter 5 步顺序与 finally 清理完整；密钥零明文泄露；回调日志只读分页合规）
  -> A4 PASS（实质 58/58，原始 57/58，:18301）：渠道 CRUD/密钥生成与一次性回显/轮换/启停/软删重建/uk_channel_app_key 409/RBAC/跨租户隔离全通过；原始 1 项观察为 PAYOUT_WECHAT 创建因全局 spring.jackson.default-property-inclusion: non_null 省略 plainSecret 字段（与 011 永不回显密钥一致，判定非缺陷）；0 残留
  -> A5 PASS（52/52，:18302）：真实 HTTP 回调日志分页/筛选/[from, to) 左闭右开/参数校验 400/脱敏详情/写方法 POST/PUT/DELETE 返回 HTTP 405（code=40500）/RBAC 全通过，日志 0 ERROR/堆栈，0 残留
  -> A6 PASS（35/35，:18303）：真实 HTTP + MySQL 7 端点正逆向全链路、同 X-Event-Id 幂等重放、乱序 404 独立事务落 FAILED 与原 X-Event-Id 重试转 PROCESSED、请求体伪造 channelCode 防护全通过，0 残留
  -> A7 FAIL（62/64，:18304）：核心安全防线（篡改/错误签名/缺头/超窗/未知与停用渠道均 401 且 0 回调日志、1MB 超限 400、Redis Nonce 键与 TTL 600s/重放 401、密钥轮换立即生效、租户停用 40302 与恢复 200、明文密钥 0 泄露且 0 堆栈）全部 PASS；2 项 FAIL 为真实缺陷 D1；0 残留
  -> A8 PASS（12/12 HTTP/DB/Redis + 32/32 + 14/14 定向单测 + prod profile 探针）：并发/已占 RECEIVED 409、FAILED 并发抢占 1 胜 1 409、验签失败 0 次 Redis Nonce 写入、打款三态、prod profile 下 SimulatedPayoutChannelAdapter 不装配且 PayoutGatewayService 抛 422 全通过，0 残留
  -> A9 PASS（39/39，:18305）：OpenAPI 完整暴露 7 个开放端点 + 6 个租户集成治理路径、四通道路由零干扰、OPTIONS 预检放行、X-Trace-Id 与响应体 traceId 一致性全通过，0 残留
  -> A10 PASS（汇总登记与清理）：临时 /tmp/dms-app-int-accept.jar（63M）、16 个 /tmp/dms-a*.log、7 个 /tmp/acc_a*.py 已清理；18300–18306 无监听，无遗留 Java 验收进程
  -> 真实 HTTP/DB/Redis 黑盒断言累计 258/260 PASS（A4 58 + A5 52 + A6 35 + A7 62 + A8 12 + A9 39）；扣除 A4 非缺陷 non_null 观察后核心功能 258/258 PASS；D1 日志密文 2 项 FAIL
Result: Failing（初始验收；待修复 D1 后定向复测关闭；后由上方 R1 复测关闭 D1 并升级为 Passing，验收计划已归档至 docs/exec-plans/completed/2026-12-28-dms-integration-acceptance.md）
Scope:
- dms-integration 模块与 dms-app 开放回调/租户集成治理装配的真实环境独立验收（A1–A10）
Unverified / failing:
- D1（未关闭，阻断验收）：dms-app/src/main/resources/application-dev.yml 将 com.ld.dms 设为 DEBUG，导致 ChannelConfigMapper.insert/update 的 MyBatis SQL 参数 DEBUG 日志打印 int_channel_config.secret_encrypted 新旧密文各 1 次（仅影响 dev profile，非明文），违反日志不打印敏感密文要求；修复建议：在 application-dev.yml 将 com.ld.dms.integration.infrastructure.mapper.ChannelConfigMapper 设为 info，并定向复测 A7 日志断言
- dms-settlement 模块、dms-integration 受控 CSV 导出、真实第三方支付/打款网关、生产备份恢复演练与真实浏览器 E2E 验收为 Not measured
```

```text
Date: 2026-12-28
Commit: working tree (dms-integration 模块 + dms-app 开放回调/租户渠道治理装配 + T3.2 全量门禁)
Checks:
- make generate-db-schema
  -> 26 tables (sha256=89829a3fed1ae4a3d677f7f5a59e000a09d895831f352afae0249f79d947bf01), 0 drift
- make verify (JDK 21, exit code 0)
  -> JAVA_HOME=/opt/homebrew/opt/openjdk@21 PATH="/opt/homebrew/opt/openjdk@21/bin:$PATH" make verify
  -> verify-backend: dms-common 38 + dms-tenant-iam 146 + dms-distributor 109 + dms-order 110 + dms-commission 98 + dms-integration 73 + dms-app 223 = 797 tests, 0 failures/errors/skipped（dms-settlement 尚无测试）
     dms-integration 分布：ChannelConfigServiceTest 18、CallbackLogTransactionServiceTest 12、CallbackPayloadSanitizerTest 4、OpenOrderCallbackServiceTest 12、OpenSignatureVerifierTest 7、OpenNonceReplayGuardTest 5、PayoutGatewayServiceTest 15
     dms-app 新增：IntegrationMysqlRedisIntegrationTest 默认排除、TenantIntegrationControllerTest 18、OpenOrderCallbackControllerTest 7、OpenCallbackAuthFilterTest 14、CachedBodyHttpServletRequestTest 5
  -> verify-frontend: frontend-admin (vue-tsc + vite build) 与 frontend-mobile (type-check + build:h5 + build:mp-weixin) 全部通过
  -> BUILD SUCCESS (8 模块 + parent)
- make verify-integration (JDK 21 + 真实 MySQL 8.0.46 + Redis 7, exit code 0)
  -> set -a && . ./.env && set +a && JAVA_HOME=/opt/homebrew/opt/openjdk@21 PATH="/opt/homebrew/opt/openjdk@21/bin:$PATH" make verify-integration
  -> 22/22 passed: OrderMysqlRedisIntegrationTest 5/5 + IamMysqlRedisIntegrationTest 2/2 + DistributorMysqlRedisIntegrationTest 7/7 + MysqlRuntimeIntegrationTest 3/3 + IntegrationMysqlRedisIntegrationTest 5/5
  -> IntegrationMysqlRedisIntegrationTest 真实 MySQL/Redis 覆盖：开放回调验签/篡改/过期/重放拦截、渠道密钥生成/一次性回显/轮换/唯一约束、回调日志幂等回放与 FAILED 重试、正逆向订单链路、租户停用拦截、打款三态模拟 SPI
  -> 首次执行时本地 Colima 未运行导致数据库连接被拒（22 errors），启动 Colima 与 MySQL/Redis 容器后重跑通过，0 代码改动
Result: 全部通过（make verify PASS + make verify-integration PASS）
Scope:
- dms-integration 模块（开放回调验签/防重放/脱敏/幂等状态机/7 命令路由、渠道密钥治理、只读回调日志查询、打款三态 SPI 与非生产模拟适配器 + 73 项单测）、dms-app 开放回调鉴权过滤器/7 端点/租户渠道治理 Controllers、IntegrationMysqlRedisIntegrationTest 5 项
Unverified / failing:
- dms-integration 独立 HTTP 黑盒端到端验收、dms-settlement 模块、受控 CSV 导出、真实第三方打款网关、生产备份恢复演练与真实浏览器 E2E 验收为 Not measured
```

```text
Date: 2026-12-28
Commit: working tree (dms-order D1–D4 修复 + Codex R1–R5 独立定向复测 PASS)
Checks:
- Claude 修复基线（D1–D4 已修复并补充回归测试）
  -> make verify (JDK 21)：exit 0；generate-db-schema 26 tables 0 drift；双端前端构建通过
  -> 后端 JUnit 5：680/680 通过（dms-common 38 + dms-tenant-iam 146 + dms-distributor 109 + dms-order 110 + dms-commission 98 + dms-app 179），0 failures/errors/skipped
  -> make verify-integration (JDK 21)：exit 0；17/17 通过（Order 5/5 + Distributor 7/7 + Iam 2/2 + MysqlRuntime 3/3）
- Codex 独立定向复测 R1–R4（0 代码修改）
  -> R1（PASS）：重新打包 62M 可执行 JAR（/tmp/dms-app-retest.jar，JarLauncher verified）+ make verify-integration 17/17 PASS（Order 5/5、Distributor 7/7、Iam 2/2、MysqlRuntime 3/3）
  -> R2（PASS，7/7；复测 A3 的 D1 & D2）：dms-order 内 .last( 命中 0 处；Page<T> 参数化分页且 PaginationInnerInterceptor 注册在 TenantLineInnerInterceptor 之后；ReverseOrderService 全部 3 个方法强制跨订单 orderId 归属校验并抛出 42207；SourceArchitectureGuardTest + MyBatisPlusConfigTest 13/13 PASS
  -> R3（PASS，32/32，端口 18211；复测 A4 的 D1 & D3）：真实 MySQL Page<T> 分页（pageNo=1&pageSize=1 与 pageNo=2&pageSize=1 返回不同订单）+ 全部 29 项读/筛选/详情/404 断言 PASS + 全部 3 个写端点（POST /api/tenant/v1/orders、PUT/DELETE /api/tenant/v1/orders/{id}）返回 HTTP 405（code=40500）且 traceId 非空，/tmp/dms-r3.log 中 0 ERROR/堆栈；18211 端口已停止、测试租户已清理
  -> R4（PASS；复测 A8 的 D2 & D4）：ReverseRefundAllocator 尾差分摊与 dms-commission CommissionReversalCalculator 100% 一致（(100,100,100)/T=2 -> {item1:2} 且后续 98 分 item 明细退款对齐；(5000,3000,2000)/T=3333 -> (1668,999,666) 对齐）；D2 跨订单 PROCESSING 归属守卫复验通过（零 DB 写入，42207）；mvn -pl dms-order test 110/110 PASS
  -> R5（PASS）：文档收口与归档（QUALITY_SCORE 升级 Passing、验收计划归档、/tmp/dms-app-retest.jar 清理），未修改源码/测试/DDL
- 独立 HTTP 黑盒累计：132/132 PASS（R3 32/32 + A5 25/25 + A6 38/38 + A7 37/37），0 遗留缺陷
Result: 全部通过（PASS，0 遗留缺陷）
Scope:
- dms-order 模块（D1–D4 修复后的静态合规、真实 MySQL 分页与 405 写端点、尾差分摊对齐、跨订单归属守卫、真实 MySQL/Redis 集成测试与全量门禁）
Unverified / failing:
- 无遗留 dms-order 缺陷；dms-settlement / dms-integration（含 /api/open/** 验签与受控 CSV 导出）、生产备份恢复演练与真实浏览器 E2E 验收仍为 Not measured
- dms-app/pom.xml 仍未绑定 spring-boot:repackage（R1 通过显式 repackage 验证 JarLauncher 可用，本次仅文档改动未修改 pom）
```

```text
Date: 2026-12-28
Commit: working tree (dms-order Codex A1–A10 独立集成验收)
Checks:
- A1 环境/Schema/JAR（PASS）
  -> MySQL 8.0.46 healthy + Redis 7.4.12 PONG；26 张 InnoDB 表
  -> make generate-db-schema：0 drift（sha256=5851481467b5c4f2e2334dbb19ad7870cac12e7ef34376106a257645374a3340）
  -> dms-app 62M 可执行 JAR 构建并 smoke 测试 UP（注：dms-app/pom.xml 缺少 spring-boot:repackage execution binding）
- A2 真实 MySQL/Redis 集成基线（PASS）
  -> make verify-integration：17/17 PASS（13.67s，0 failures/errors/flakes）
     Order 5/5 + Distributor 7/7 + Iam 2/2 + MysqlRuntime 3/3
- A3 源码静态合规与 010 契约审计（FAIL，6/7）
  -> 捕获 D1：TenantOrderQueryService.java:72,132 与 DistributorOrderQueryService.java:61 共 3 处 QueryWrapper.last("LIMIT " + offset + ", " + pageSize) 字符串拼接
  -> 捕获 D2：ReverseOrderService.java:150-161 refundReverseOrder 在已有逆向单为 PROCESSING 时缺少跨订单 existing.orderId 归属校验
- A4 租户端正向订单 HTTP 黑盒（FAIL，29/32，端口 18201）
  -> 29 项读/列表/筛选/分页/详情/404 断言全 PASS
  -> 3 项写端点断言 FAIL，捕获 D3：GlobalExceptionHandler.java 未处理 HttpRequestMethodNotSupportedException，对只读订单端点 POST/PUT/DELETE 返回 HTTP 500（code=50000）而非 405
- A5 租户端逆向单与 RBAC HTTP 黑盒（PASS，25/25，端口 18202）
  -> 逆向单列表/筛选/分页与低权限 RBAC（order:read -> 40300）25/25 PASS，0 缺陷
- A6 分销商端订单与脱敏/冻结 HTTP 黑盒（PASS，38/38，端口 18203）
  -> 列表/详情、buyerExternalId/attributionSnapshot 零泄露、归属隔离 40400、冻结即时踢出 40100，38/38 PASS，0 缺陷
- A7 订单域安全红线与跨租户隔离 HTTP 黑盒（PASS，37/37，端口 18204）
  -> 伪造 X-Tenant-Id 0 串租、跨通道 403、未登录 401、租户 SUSPENDED 即时 40302 与恢复 200、日志 0 堆栈/敏感泄露，37/37 PASS，0 缺陷
- A8 正逆向状态机与尾差分摊边界对抗复验（FAIL；Check 3 107/107 PASS，Check 1/2 FAIL）
  -> 捕获 D4：ReverseRefundAllocator.java:82-89 每行补 1 分，与 dms-commission CommissionReversalCalculator.java:141-145 的 min(delta, space) 尾差算法不一致，导致整单转明细混合退款在 delta >= 2 时出现 1 分漂移
  -> 独立复现 D2：ReverseOrderService.java:150-161
- A9 Outbox（TD-001）与 ShedLock 跨租户结算复验（PASS，15/15）
  -> MyBatisOutboxEventPublisher、自包含 Order Outbox payload、OrderSettlementScheduler 的 ShedLock / REQUIRES_NEW / TenantContext 审计 15/15 PASS，0 缺陷
- HTTP 黑盒合计：129/132 PASS（A4 29/32 + A5 25/25 + A6 38/38 + A7 37/37），0 读/RBAC/脱敏/安全缺陷，3 项失败全部来自 D3
- 真实缺陷汇总：D1（SQL 字符串拼接，3 处）、D2（跨订单归属校验缺失）、D3（405 未处理）、D4（尾差分摊 1 分漂移）
Result: Failing（待修复 D1–D4 后复测）
Scope:
- dms-order 模块（静态合规、租户端/分销商端/安全红线 HTTP 黑盒、正逆向边界、Outbox 与 ShedLock）独立集成验收 A1–A10
Unverified / failing:
- D1：TenantOrderQueryService.java:72,132、DistributorOrderQueryService.java:61 的 QueryWrapper.last("LIMIT ...") 字符串拼接
- D2：ReverseOrderService.java:150-161 对已存在 PROCESSING 逆向单缺少跨订单 orderId 归属校验
- D3：GlobalExceptionHandler.java 未处理 HttpRequestMethodNotSupportedException（只读端点写请求返回 500 而非 405）
- D4：ReverseRefundAllocator.java:82-89 与 CommissionReversalCalculator.java:141-145 尾差算法不一致（1 分漂移）
- dms-settlement / dms-integration（含 /api/open/** 验签与受控 CSV 导出）、生产备份恢复演练与真实浏览器 E2E 验收为 Not measured
```

```text
Date: 2026-12-28
Commit: working tree (dms-order 模块实现 + MyBatisOutboxEventPublisher 清偿 TD-001)
Checks:
- make verify (JDK 21, exit code 0)
  -> JAVA_HOME=/opt/homebrew/opt/openjdk@21 PATH="/opt/homebrew/opt/openjdk@21/bin:$PATH" make verify
  -> generate-db-schema: 26 tables (sha256=5851481467b5c4f2e2334dbb19ad7870cac12e7ef34376106a257645374a3340), 0 drift
  -> verify-backend: dms-common 38 + dms-tenant-iam 146 + dms-distributor 109 + dms-order 107 + dms-commission 98 + dms-app 178 = 676 tests, 0 failures/errors/skipped
     dms-order 分布：OrderAmountValidatorTest 19、ReverseRefundAllocatorTest 21、OrderCreationServiceTest 14、OrderFulfillmentServiceTest 15、ReverseOrderServiceTest 24、OrderQueryServiceTest 14
     dms-app 新增：OrderSettlementSchedulerTest 7、TenantOrderControllerTest 5、DistributorOrderControllerTest 3、MyBatisOutboxEventPublisherTest 4
     BUILD SUCCESS (8 模块 + parent)
  -> verify-frontend: frontend-admin (vue-tsc + vite build) 与 frontend-mobile (type-check + build:h5 + build:mp-weixin) 全部通过
- make verify-integration (JDK 21 + 本地真实 MySQL 8.0.46 + Redis 7, exit code 0)
  -> set -a && . ./.env && set +a && JAVA_HOME=/opt/homebrew/opt/openjdk@21 PATH="/opt/homebrew/opt/openjdk@21/bin:$PATH" make verify-integration
  -> 17/17 passed: OrderMysqlRedisIntegrationTest 5/5 + DistributorMysqlRedisIntegrationTest 7/7 + IamMysqlRedisIntegrationTest 2/2 + MysqlRuntimeIntegrationTest 3/3
  -> OrderMysqlRedisIntegrationTest 真实 MySQL 验证：正向落单 + 归因快照 + cmn_outbox_event 持久化、履约节点推进/T+N 结算与挂起、逆向三态与尾差分摊、ShedLock 定时扫描、双端跨租户只读隔离
  -> BUILD SUCCESS
Result: 全部通过（make verify PASS + make verify-integration PASS；独立 HTTP 黑盒验收随后由 A1–A10/R1 完成并判定 Passing，见上方记录）
Scope:
- dms-order 模块（领域实体/Mapper/正逆向服务/查询 Facade + 107 项单测）、dms-app MyBatisOutboxEventPublisher（4 项单测 + 集成落库验证，TD-001 Resolved）、租户/分销商只读订单 Controller、OrderSettlementScheduler（ShedLock）、OrderMysqlRedisIntegrationTest 5 项
Unverified / failing:
- dms-order 独立 HTTP 黑盒端到端验收、dms-settlement / dms-integration（含 /api/open/** 验签与受控 CSV 导出）、生产备份恢复演练与真实浏览器 E2E 验收为 Not measured
```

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

```text
Date: 2026-12-30
Commit: working tree (admin list drilldown, settlement account unified pager, operation column alignment)
Checks:
- make verify-backend
  -> dms-common 62 + dms-tenant-iam 147 + dms-distributor 111 + dms-order 131 + dms-commission 197 + dms-settlement 119 + dms-integration 74 + dms-app 393 = 1234 tests, 0 failures/errors/skipped
  -> 新增/更新：OrderQueryServiceTest（逆向单 distributorId 映射）、TenantOrderControllerTest（逆向单详情返回 distributorId）、TenantSettlementControllerTest.listAccountsSkipsTotalWhenWithTotalFalse
- frontend-admin: pnpm type-check && pnpm test && pnpm build
  -> vue-tsc --noEmit 通过；Vitest 12 files / 69 tests 通过；vite build 成功
Result: 全部通过
Scope:
- 逆向订单补关联分销商 ID 并支持下钻；订单行明细归因分销商下钻；分销商列表手机号眼睛图标与上级 ID 下钻；结算账户列表合计行/按需计数/统一分页（/settlement/accounts 新增 withTotal）；资金流水账户/分销商/业务单号下钻；14 处操作列右对齐
Unverified / failing:
- 192.168.0.200 部署验证（2026-12-30，Tag `3329fbb-drilldown`，回滚 Tag `89f6418-auto-height`，切换 10s）：`dms-app` / `dms-web` healthy，`/` 200、`/favicon.ico` 200、容器内 readiness `UP`，Demo 登录 `code=0`，`GET /reverse-orders` 返回 `distributorId`，`GET /settlement/accounts` `withTotal=false` 时 `total=0`、`withTotal=true` 时 `total=16`
- 真实浏览器点击与布局验证为 Not measured
```

```text
Date: 2026-12-30
Commit: working tree (release step: demo PII re-encryption)
Checks:
- bash -n scripts/release-local.sh && python3 -m py_compile scripts/reencrypt-demo-pii.py -> 通过
- 目标机幂等空跑：ENV_FILE=/home/derek-chen/dms-prod/deploy/.env python3 scripts/reencrypt-demo-pii.py
  -> tnt_tenant 2/2、dst_distributor 49/49、stl_withdrawal_request 27/27、int_channel_config 8/8 均为 already；reencrypted=0 failed=0 verify_failed=0 hash_mismatch=0
- 完整发布演练：ENV_FILE=/home/derek-chen/dms-prod/deploy/.env ROLLBACK_FILE=/home/derek-chen/dms-prod/deploy/.last_release_tag RELEASE_MODE=build scripts/release-local.sh 3329fbb-pii-step
  -> 日志包含 "Re-encrypting demo seed PII with current environment keys..." 与 "demo PII re-encryption done: reencrypted=0 failed=0 verify_failed=0 hash_mismatch=0"
  -> 切换 10s；回滚 Tag 3329fbb-drilldown；dms-app/dms-web healthy；/ 200、/favicon.ico 200、容器内 readiness UP；Demo 登录 code=0；plain-mobile 4129 code=0
Result: 全部通过
Scope:
- 新增 scripts/reencrypt-demo-pii.py，scripts/release-local.sh 在镜像准备后、切换前自动执行；deploy/README.md 与 docs/RELIABILITY.md 同步说明
Unverified / failing:
- 解密失败阻止发布、SKIP_DEMO_PII_REENCRYPT=1 跳过分支未在目标机实测
```

```text
Date: 2026-12-30
Commit: working tree (withdrawal payee eye icon)
Checks:
- frontend-admin: pnpm type-check && pnpm test && pnpm build
  -> vue-tsc --noEmit 通过；Vitest 13 files / 73 tests 通过；vite build 成功
Result: 全部通过
Scope:
- 提现申请列表「收款信息」列与详情抽屉改用 PiiPlaintextButton iconOnly 眼睛图标按需查看明文；新增 utils/payee.ts 与 4 项单测
Unverified / failing:
- 192.168.0.200 部署验证（2026-12-30，Tag `19bc25b-payee-eye`，回滚 Tag `3329fbb-pii-step`，切换 10s）：`dms-app` / `dms-web` healthy，`/` 200、`/favicon.ico` 200、容器内 readiness `UP`，Demo 登录 `code=0`，`plain-mobile` 与 `payee-plaintext` 均 `code=0`，提现列表与详情抽屉构建产物包含 `PiiPlaintextButton`
- 真实浏览器点击验证为 Not measured
```

```text
Date: 2026-12-30
Commit: working tree (PiiPlaintextButton always icon-only)
Checks:
- frontend-admin: pnpm type-check && pnpm test && pnpm build
  -> vue-tsc --noEmit 通过；Vitest 13 files / 73 tests 通过；vite build 成功
- rg "查看明文|隐藏明文" frontend-admin/src
  -> 仅剩 PiiPlaintextButton 的 title/aria-label 与代码注释，无可见按钮文字
Result: 全部通过
Scope:
- PiiPlaintextButton 移除 iconOnly 开关与文字按钮，所有使用处（分销商列表/详情、租户账号列表、提现列表/详情）统一为眼睛图标
Unverified / failing:
- 192.168.0.200 部署验证（2026-12-30，Tag `19bc25b-pii-icon`，回滚 Tag `19bc25b-payee-eye`，切换 10s）：`dms-app` / `dms-web` healthy，`/` 200、`/favicon.ico` 200、容器内 readiness `UP`，Demo 登录 `code=0`，`payee-plaintext` `code=0`，`PiiPlaintextButton` 构建产物仅保留 title/aria-label 两处「查看明文」
- 真实浏览器点击验证为 Not measured
```

```text
Date: 2026-12-30
Commit: working tree (operation audit log page, Flyway merged into V1)
Checks:
- make verify
  -> generate-db-schema: 27 tables (sha256=e195cf7361165444f9db85039339c4e16f73cee46d86a16063566f7bf4898693)
  -> verify-demo-seed: demo_seed.sql 与生成器输出一致
  -> verify-backend: dms-common 64 + dms-tenant-iam 147 + dms-distributor 111 + dms-order 131 + dms-commission 197 + dms-settlement 119 + dms-integration 74 + dms-app 402 = 1245/1245，0 failures/errors/skipped
  -> verify-frontend: frontend-admin vue-tsc + Vitest 13 files / 73 tests + vite build 通过；frontend-mobile type-check + build:h5 + build:mp-weixin 通过
- 真实 MySQL 8.0 + Redis 集成测试（本地演示库重建后执行，Flyway 仅 V1__init_schema.sql）：
  -> AuditLogMysqlRedisIntegrationTest 1/1 通过（审计表、落库、租户隔离查询）
  -> MysqlRuntimeIntegrationTest 3/3 通过（27 表校验）
  -> make verify-integration 全量 43/43 通过（DemoSeedDataMysqlRedisIntegrationTest 4/4）
Result: 全部通过（make verify 退出码 0；make verify-integration 43/43）
Scope:
- Flyway V2__audit_log.sql 合并入 V1__init_schema.sql（单一迁移文件，27 张核心表，含 cmn_audit_log）；SecurityAuditLogger 增加 SecurityAuditSink 持久化；新增 /api/tenant/v1/audit-logs 与租户后台「操作日志」页面；补充提现审批/驳回/终止、打款重试、账户止付/解冻/人工核销审计事件；修正演示种子 DEMO_BCRYPT 为匹配 demo1234 的哈希
Unverified / failing:
- 192.168.0.200 演示库重建并部署验证（2026-12-30，Tag `19bc25b-audit-log`，回滚 Tag `19bc25b-pii-icon`，切换 12s）：旧库已备份至 `/home/derek-chen/dms-prod/backup-before-db-rebuild-20261230133114.sql`；重建库后 Flyway V1 成功（28 表含 flyway history、27 核心表），导入 demo_seed.sql 并重加密 86 行 PII；`dms-app` / `dms-web` healthy，`/` 200、`/favicon.ico` 200、readiness `UP`；Demo 登录 `code=0` 且权限含 `audit:read`，`plain-mobile`、`payee-plaintext`、`audit-logs` 均 `code=0`（登录与 PII 解密写入 2 条审计日志）
- 真实浏览器页面验证为 Not measured
```

```text
Date: 2026-12-30
Commit: working tree (tenant branding, light/dark theme, collapsible sidebar groups)
Checks:
- make verify
  -> generate-db-schema: 31 tables (sha256=e19d47755e72f71f6c262a60a577a4b5d69eb3e76421cac9ea60a2245257ef43)
  -> verify-demo-seed: demo_seed.sql 与生成器输出一致
  -> verify-backend: 10 modules 合计 1437/1437，0 failures/errors/skipped
     （dms-common 64、dms-tenant-iam 155、dms-distributor 118、dms-order 138、dms-commission 204、
       dms-settlement 125、dms-integration 76、dms-assistant 33、dms-agent 89、dms-app 435）
  -> verify-frontend: frontend-admin vue-tsc + Vitest 21 files / 121 tests + vite build 通过；
     frontend-mobile type-check + build:h5 + build:mp-weixin 通过
Result: 全部通过（make verify 退出码 0）
Scope:
- 新增租户品牌外观：tnt_tenant.logo_url / theme_color 列，GET/PUT /api/tenant/v1/setting/branding，
  /auth/me 返回 tenantName/tenantLogoUrl/tenantThemeColor；租户设置页新增品牌外观配置（名称、标志图上传/URL、主题色）；
  演示种子为两个租户预置独立标志图与主题色（自绘圆角矩形品牌标（主题色底 + 白色单字“领”/“极”）/tenant-logos/tenant-1.svg #0f766e（青绿）、tenant-2.svg #0061ff）
- 前端新增 utils/theme.ts、ThemeToggle 与暗色 Apple/Element Plus Token；顶栏、登录页、OAuth 授权页支持明暗切换，
  偏好持久化到 localStorage（dms-theme）；租户登录后应用主题色/标志图/标题，退出或进入平台端清理租户品牌
- 侧边栏菜单分组改为 el-sub-menu 可折叠，保留菜单区纵向滚动与菜单分组默认全部展开
- 顶栏移除 `DEMO_TENANT · demo_admin` 身份串与「租户运营后台」通道标签；明暗切换移到账号按钮左侧（右起第二位）
- 新增/更新测试：theme.spec.ts（9 项）、authIsolation 品牌应用/清理、TenantSettingServiceTest 品牌校验/持久化/审计、
  TenantSettingControllerTest 品牌接口与权限、TenantAuthServiceTest/ControllerTest 品牌字段、TenantEntitiesMappingTest 列对齐
Unverified / failing:
- 真实浏览器点击验证（明暗切换、分组折叠/展开、标志图上传预览、暗色样式覆盖）为 Not measured
- 未部署到 192.168.0.200；部署前需处理既有库 V1 校验和与 tnt_tenant 新增列（重建演示库或手工 ALTER + flyway repair）

Commit: merged with main (Spring Boot 3.5.16 + MyBatis-Plus 3.5.19 + Redisson 3.52.0)
Checks:
- make verify
  -> generate-db-schema: 31 tables (sha256=e19d47755e72f71f6c262a60a577a4b5d69eb3e76421cac9ea60a2245257ef43)
  -> verify-demo-seed: demo_seed.sql 与生成器输出一致
  -> verify-backend: 10 modules 合计 1437/1437，0 failures/errors/skipped
     （dms-common 64、dms-tenant-iam 155、dms-distributor 118、dms-order 138、dms-commission 204、
       dms-settlement 125、dms-integration 76、dms-assistant 33、dms-agent 89、dms-app 435）
  -> verify-frontend: frontend-admin vue-tsc + Vitest 21 files / 121 tests + vite build 通过；
     frontend-mobile type-check + build:h5 + build:mp-weixin 通过
- 真实 MySQL 8.0 + Redis 集成测试（临时库 ld_distro_dms_upgrade_test，Flyway V1 + demo_seed.sql）：
  -> 43/43 通过（DemoSeedData 4/4、MysqlRuntime 3/3、SettlementPayout 4/4）
  -> 仅升级 Spring Boot 3.5.16 + MyBatis-Plus 3.5.19、保留 Redisson 3.45.0 时，
     DistributorMysqlRedisIntegrationTest 2 项因 Spring Data Redis 3.5 与 redisson-spring-data-34 不兼容失败
     （DefaultedRedisConnection.pExpire StackOverflowError）；升级 Redisson 3.52.0 后 43/43 通过
Result: 全部通过（make verify 退出码 0；集成测试 43/43）
Scope:
- 根 pom.xml：spring-boot.version 3.4.13 -> 3.5.16，mybatis-plus.version 3.5.14 -> 3.5.19，
  redisson.version 3.45.0 -> 3.52.0（redisson-spring-data-35 适配 Spring Data Redis 3.5）
Unverified / failing:
- 未在 192.168.0.200 部署验证；Flyway 仍保留 10.20.1（Boot 3.5 默认管理 11.7.2，实测 10.20.1 启动与迁移正常）
```

```text
Date: 2026-12-30
Commit: merged with main (frontend toolchain: Vite 8.4.6, Vitest 5.1.2, vue-tsc 3.4.5)
Checks:
- make verify-frontend 退出码 0
  -> frontend-admin: vue-tsc 3.4.5 通过；Vitest 5.1.2 21 files / 121 tests 通过；vite 8.4.6 build 成功（built in 521ms）
  -> frontend-mobile: vue-tsc 3.4.5 通过；build:h5 / build:mp-weixin 均 DONE Build complete
- 依赖约束核对：
  -> Vite 8.4.6 engines `^20.19.0 || >=22.12.0`；Vitest 5.1.2 engines `^22.12.0 || ^24.0.0 || >=26.0.0`；当前 Node 24.16.0 满足
  -> @vitejs/plugin-vue 6.1.2 peer 支持 vite ^8.0.0；vue-tsc 3.4.5 peer typescript >=5.0.0；当前 TS 5.9.3 满足
  -> @dcloudio/vite-plugin-uni 3.0.0-5030920261208003 peer 精确要求 vite 5.2.8，frontend-mobile 不升级 Vite
Result: 全部通过
Scope:
- frontend-admin: vite 7.3.8 -> 8.4.6，vitest 3.2.4 -> 5.1.2，vue-tsc 2.2.12 -> 3.4.5
- frontend-mobile: vue-tsc 2.2.12 -> 3.4.5；Vite 保持 5.2.8（uni-app peer 锁定）
Unverified / failing:
- 未在 192.168.0.200 部署验证；真实浏览器页面验证为 Not measured
- Vite 8 构建仍有既有 chunk >500 kB 与 router 动态/静态混用提示（非阻塞）
```

```text
Date: 2026-12-31
Commit: working tree (SpringDoc 2.8.17 -> 2.10.3)
Checks:
- make verify 退出码 0
  -> generate-db-schema: 31 tables (sha256=e19d47755e72f71f6c262a60a577a4b5d69eb3e76421cac9ea60a2245257ef43)
  -> verify-demo-seed: demo_seed.sql 与生成器输出一致
  -> verify-backend: 10 modules 合计 1437/1437，0 failures/errors/skipped
  -> verify-frontend: frontend-admin vue-tsc + Vitest 21 files / 121 tests + vite build 通过；
     frontend-mobile type-check + build:h5 + build:mp-weixin 通过
- 真实 MySQL 8.0 + Redis 集成测试（临时库 + 临时容器）：MysqlRuntimeIntegrationTest 3/3 通过
  -> /v3/api-docs 返回 200 且包含 "ld-distro-dms API"；/actuator/health、liveness、readiness 正常
Result: 全部通过
Scope:
- 根 pom.xml：springdoc.version 2.8.17 -> 2.10.3（Spring Boot 3.5.x 对应版本线，官方基于 3.5.16 构建）
Unverified / failing:
- 未在 192.168.0.200 部署验证；Swagger UI 真实浏览器访问为 Not measured
```

```text
Date: 2026-12-31
Commit: working tree (Flyway managed by Spring Boot 3.5.16 -> 11.7.2)
Checks:
- make verify 退出码 0
  -> generate-db-schema: 31 tables (sha256=e19d47755e72f71f6c262a60a577a4b5d69eb3e76421cac9ea60a2245257ef43)
  -> verify-demo-seed: demo_seed.sql 与生成器输出一致
  -> verify-backend: 10 modules 合计 1437/1437，0 failures/errors/skipped
  -> verify-frontend: frontend-admin vue-tsc + Vitest 21 files / 121 tests + vite build 通过；
     frontend-mobile type-check + build:h5 + build:mp-weixin 通过
- 依赖树确认：flyway-core 11.7.2、flyway-mysql 11.7.2（由 Spring Boot BOM 管理）
- 真实 MySQL 8.0 + Redis 集成测试：
  -> Flyway 10.20.1 建库后由 Flyway 11.7.2 校验并 migrate 通过（兼容既有 flyway_schema_history）
  -> Flyway 11.7.2 新建库 + demo_seed.sql 后全量集成测试 43/43 通过
Result: 全部通过
Scope:
- 根 pom.xml 移除 flyway.version 与 flyway-core / flyway-mysql 显式版本管理，交由 Spring Boot BOM 管理（11.7.2）
- dms-app/pom.xml 的 flyway-maven-plugin 版本固定为 11.7.2（仅用于本地 make demo-up）；docs/RELIABILITY.md 同步说明
Unverified / failing:
- 未在 192.168.0.200 部署验证；生产既有库的 V1 校验和仍需按既有发布流程处理
```

```text
Date: 2026-12-31
Commit: working tree (root pom -> spring-boot-starter-parent 3.5.16)
Checks:
- make verify 退出码 0
  -> generate-db-schema: 31 tables (sha256=e19d47755e72f71f6c262a60a577a4b5d69eb3e76421cac9ea60a2245257ef43)
  -> verify-demo-seed: demo_seed.sql 与生成器输出一致
  -> verify-backend: 10 modules 合计 1437/1437，0 failures/errors/skipped
  -> verify-frontend: frontend-admin vue-tsc + Vitest 21 files / 121 tests + vite build 通过；
     frontend-mobile type-check + build:h5 + build:mp-weixin 通过
- mvn -pl dms-app -am -DskipTests install 成功，产出 68M 可执行 JAR（父 POM 自动执行 spring-boot:repackage）
- 真实 MySQL 8.0 + Redis 集成测试（临时容器，Flyway 11.7.2 + demo_seed.sql）：43/43 通过
- effective-pom 确认 spring-boot-maven-plugin 3.5.16 含 repackage execution；Flyway 11.7.2、SpringDoc 2.10.3 版本保持
Result: 全部通过
Scope:
- 根 pom.xml 改用 org.springframework.boot:spring-boot-starter-parent:3.5.16（relativePath 为空），移除 spring-boot.version 属性与 spring-boot-dependencies BOM 导入，移除 pluginManagement 中 spring-boot-maven-plugin 显式版本
- deploy/docker/backend.Dockerfile 移除多余的显式 spring-boot:repackage 步骤（父 POM 已自动执行）
Unverified / failing:
- Docker 镜像构建与 192.168.0.200 部署未重跑；真实浏览器验证为 Not measured
```

```text
Date: 2026-12-31
Commit: working tree (cxl-ai-copilot-kit 0.1.0 update adaptation)
Checks:
- kit: make install-local 成功（JS packages build + Java 7 modules install）
- make verify 退出码 0
  -> generate-db-schema: 31 tables (sha256=e19d47755e72f71f6c262a60a577a4b5d69eb3e76421cac9ea60a2245257ef43)
  -> verify-demo-seed: demo_seed.sql 与生成器输出一致
  -> verify-backend: 10 modules 合计 1440/1440，0 failures/errors/skipped
     （dms-agent 92/92，含新增 OriginGuard 与 issuer 校验测试）
  -> verify-frontend: frontend-admin vue-tsc + Vitest 21 files / 121 tests + vite build 通过；
     frontend-mobile type-check + build:h5 + build:mp-weixin 通过
- 真实 MySQL 8.0 + Redis 集成测试（临时容器，Flyway 11.7.2 + demo_seed.sql）：43/43 通过
Result: 全部通过
Scope:
- 适配 kit 0.1.0：新增 ai-runtime-autoconfigure 版本管理；DmsAgentGrantController / DmsOAuthAuthorizationController 适配新构造与方法签名并执行同源校验；DmsAgentJwtTokenCodec 增加 iss 签发与校验；DmsAssistantChatService 使用虚拟线程与动态 SSE 超时；Nginx Host 改为 $http_host；Vite 开发代理 /api 与 /oauth/authorize 保持 changeOrigin=false；frontend-admin pnpm-lock 更新 kit engines 元数据
Unverified / failing:
- 未在 192.168.0.200 部署验证；真实浏览器 OAuth 授权确认/撤销交互为 Not measured；Docker 镜像未重构建
```

## 记录约定

- 每个维度使用 `Passing` / `Baseline` / `Not measured` / `Failing` 标注，并附可复现的命令或证据。
- 只记录实际执行过的验证；未执行、失败或环境受限的项目必须单独列出。
- 新增测试或验证后，在本文件补充日期、提交、命令、结果与未覆盖范围。