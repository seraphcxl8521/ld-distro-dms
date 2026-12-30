# A1：静态合规、10 模块边界、Schema/知识包与文档审计

## 任务元数据

- **任务编号**：A1（阶段 1 并行，优先级 P0）
- **关联 Issue / PR**：Issue #24 / Draft PR #25
- **预估完成时长**：4 分钟
- **难度评分**：2 / 4
- **委派智能体**：`codex`
- **工作树**：主工作树（只读，不开新工作树）
- **目标实例**：只读源码与文档（不访问运行服务，不碰容器）
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-acceptance.md](../2026-12-30-cxl-ai-copilot-kit-acceptance.md)

## 环境与防冲突禁令

- **只验不改源码、不提交 Git commit**；仅允许回写本 Spec 文件底部「已完成记录」。
- **严禁执行** `docker`、`kill`/`pkill`、启停服务进程或修改数据库/Redis。

## 大范围验收清单

1. **10 模块隔离与零传递依赖**：
   - 检查 `dms-common` 与 6 个业务模块（`dms-tenant-iam`、`dms-distributor`、`dms-order`、`dms-commission`、`dms-settlement`、`dms-integration`）的 `pom.xml` 与 `src/main` 零 `com.cxl.ai` 引用且不反向依赖 `dms-assistant` / `dms-agent`；
   - 检查 `dms-assistant` 零业务域（分销商/订单/分润/结算/集成）与 `dms-agent` 依赖，且 `assistant-tools` 默认为空；
   - 检查 `dms-agent` 零引用其他业务模块 `infrastructure` / `*Mapper`，且 13 个 `AiTool` 全部为 `L1_READ`、0 写操作、物理级无 `pii:decrypt` 工具。
2. **持久层与 Schema 门禁**：
   - 扫描 10 模块 `src/main` 确认 0 处 `${...}` 非参数化 SQL 插值、0 处原生 SQL 拼接；
   - 核验 `V1__init_schema.sql` 31 张表（4 张新表 + `tnt_user.token_version`）全部遵循 `BIGINT` 主键/租户模型、0 物理外键、0 自增、`extra_json` 与中文注释，并与 `docs/generated/db-schema.md` SHA-256 零漂移；
   - 核验 `MyBatisPlusConfig.PLATFORM_TABLES` 包含 `agt_oauth_client`，且 kit 默认 `JdbcClient` 存储未启用。
3. **帮助知识包与中文净化门禁**：
   - 核查 `docs/help/tenant/*.md`（5 篇）与 `docs/help/platform/*.md`（2 篇）0 数据库表名、0 `/api/` 路径、0 真实密钥；
   - 复核 `scripts/build-knowledge-bundle.mjs` 生成的 `manifest.json` 门禁指标（`unsupported=0`、`guards=0`）与双端 23 条路由白名单完整。
4. **权威文档与配置合规**：
   - 核查 ADR `015`、`GLOSSARY.md`（4 条新术语）、`ARCHITECTURE.md`、`SECURITY.md`、`FRONTEND.md`、`RELIABILITY.md`、`AGENTS.md` 一致性，无硬编码密钥/Token；
   - 核查 `deploy/docker/nginx/default.conf.template` 中 8 条精确 `location =` 透传且无 `location /oauth/` 前缀劫持。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新检查，将已完成断言、命令输出、发现缺陷与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Completed
- 断言统计（PASS / FAIL）：PASS 16 / FAIL 0
- 已完成检查与证据：
  - **模块边界（1/1）**：`rg -n "com\.cxl\.ai|cxl-ai-copilot" --glob '**/src/main/**'` 仅命中 `dms-assistant`、`dms-agent`；`dms-common` 与 6 个业务模块 `src/main` 0 命中，各模块 `pom.xml` 均无 `com.cxl.ai` 依赖且无 `dms-assistant` / `dms-agent` 反向依赖（`rg -n "dms-assistant|dms-agent" --glob '**/pom.xml'` 仅根 `pom.xml`、`dms-app/pom.xml` 与两模块自引用）。
  - **助手模块边界（1/1）**：`dms-assistant/pom.xml` 仅依赖 `dms-common`、`dms-tenant-iam` 与 kit starter；`dms-assistant/src/main` 对 6 个业务域与 `dms-agent` 的 forbidden import 扫描结果为 `[]`；`dms-app/src/main/resources/application.yml:86` 为 `assistant-tools: []`，`DmsAssistantConfig` 额外强制 `properties.setAssistantTools(List.of())`，`DmsAssistantConfigTest.wiresHostAdaptersAndForcesL0Boundary` 断言为空。
  - **Agent 边界（1/1）**：`dms-agent/src/main` 引用其他业务模块仅限公开 Facade/领域/查询视图包，对业务模块 `infrastructure` / `*Mapper` 扫描结果为 `[]`（`agent.store` 自有 Mapper 除外）；`implements AiTool` 共 13 个，13/13 返回 `AiToolRiskLevel.L1_READ`，非 `L1_READ` 命中 0；工具仅调用 Facade 只读方法（`search*/get*/list*/page*/count*/simulate`），写入类方法命中 0；`pii:decrypt` 在 `dms-agent/src/main` 命中 0。
  - **持久层红线（1/1）**：10 模块 `src/main` 的 MyBatis XML 与 `@Select/@Insert/@Update/@Delete` 注解 `${...}` 插值命中 0；原生 SQL 拼接守卫（`createNativeQuery`、`jdbcTemplate.(query|update|execute)("..." +`、`Statement("..." +`、`executeQuery("..." +`）命中 0。
  - **Schema 基线（1/1）**：解析 `V1__init_schema.sql` 得 31 张表，含 4 张新表 `ai_assistant_session`、`ai_assistant_message`、`agt_oauth_client`、`agt_oauth_grant` 与 `tnt_user.token_version INT NOT NULL DEFAULT 1`；31/31 中文表注释、0 缺中文列注释、`FOREIGN KEY=0`、`AUTO_INCREMENT=0`；除框架表 `shedlock` 外 30 表均有 `BIGINT` 主键、`extra_json` 与 `tenant_id BIGINT`（`tnt_tenant` 为无 `tenant_id` 的平台元表）；`agt_oauth_client.tenant_id` 为 `BIGINT NULL`（全局客户端设计）。
  - **Schema 零漂移（1/1）**：在 `/private/tmp/dms-aiacc/A1/gen` 复跑 `node scripts/generate-db-schema.mjs`（未写仓库）输出 `Generated docs/generated/db-schema.md with 31 tables (sha256=244b985a17129e52e7cc35c95e87fa509a3e1a47cb01694f6bcbcba3adc961b2)`；生成物与仓库 `docs/generated/db-schema.md` SHA-256 同为 `97ab615d0082890924e2cdb058b9a0cd0dc8c79d4c65ee90f97f1e554aca1858`，`diff -q` 无差异。
  - **租户白名单与 Store 覆盖（1/1）**：`MyBatisPlusConfig.PLATFORM_TABLES` 含 `tnt_tenant`、`shedlock`、`flyway_schema_history`、`agt_oauth_client`；宿主 `@Component DmsAssistantSessionStore` / `DmsAssistantMessageStore` 与 `@Bean DmsOAuthClientStore` / `DmsOAuthGrantStore` 覆盖 kit 的 `OAuthJdbcStoreConfiguration` / `AssistantJdbcStoreConfiguration`（均 `@ConditionalOnMissingBean`）；`DmsAgentOAuthStoreOverrideTest` 在注册 `JdbcClient` Bean 下断言注入的 Store 为宿主实现。
  - **帮助文档净化（1/1）**：`docs/help/tenant/*.md` 5 篇 + `docs/help/platform/*.md` 2 篇（共 719 行），`/api/` 命中 0、31 个 schema 表名与表前缀/SQL 关键字命中 0、JWT/`sk-`/私钥/Bearer/带凭据连接串命中 0。
  - **知识包门禁（1/1）**：`node scripts/build-knowledge-bundle.mjs --check` 退出码 0，输出 `KnowledgeBundle check passed: dms-app/src/main/resources/knowledge-bundle` 与 `chunks=98 helpDocs=7 specDocs=1 routes=23 glossary=37 unsupported=0 guards=0`、`manifest.sha256=6c7e8bf53017d44d18f434616a0656f39c16057e54a6e3551e1ba138ba4678a2`；解压 bundle 得 `unsupported=[]`、`guards=[]`、routes 23 条（TENANT 21 + PLATFORM 2），与 `frontend-admin/src/router/modules` 的 25 条静态路由去掉 2 条 `:ruleId` 动态路由后逐条一致。
  - **权威文档一致性（1/1）**：ADR 015 为 `Accepted` 且 `docs/design-docs/index.md:29` 已收录；`GLOSSARY.md` 新增 4 条术语（应用内帮助助手、帮助知识包、外部智能体、委托授权）；`AGENTS.md`、`ARCHITECTURE.md`、`docs/SECURITY.md`、`docs/FRONTEND.md`、`docs/RELIABILITY.md` 对 10 模块、31 表、13 工具、5 个只读业务域、`assistant-tools: []`、`pii:decrypt`、`token_version` 的表述一致；12 份文档/配置密钥模式扫描全部 clean（仅 dev 占位默认值，prod 下 `DMS_AGENT_OAUTH_JWT_SECRET` 默认空并由 `ProductionSecurityValidator` Fail-Fast）。
  - **Nginx 精确透传（1/1）**：`deploy/docker/nginx/default.conf.template` 共 8 条精确反代 `location =`：2 条 `/.well-known/oauth-*`、5 条 `/oauth/{authorize,authorize/decision,token,register,revoke}` 与 `/mcp`；`rg 'location\s+(\^~\s+)?/oauth/'` 命中 0，`/oauth/consent` 落入 `location /` 由本地 SPA 提供。
- 发现缺陷与观察项（含定级）：
  - Blocker / High / Medium：无。
  - Observation（Low，可加固）：10 模块 `src/main` 存在 7 处 `.last("LIMIT " + 已校验整型)` 运行时数值拼接，其中 1 处为本次新增 `dms-distributor/src/main/java/com/ld/dms/distributor/application/facade/DistributorReadFacadeImpl.java:75`，其余 6 处为既有（`TenantRoleService:74`、`TenantUserService:88`、`PlatformTenantService:98`、`PlatformAdminService:58`、`TenantDistributorService:118`、`DistributorPortalService:71`）。操作数均为校验后的 `int`/`long`，无用户字符串，无 SQL 注入面，按项目 `SourceArchitectureGuardTest` 守卫口径判 PASS；若按“零任何运行时 SQL 文本拼接”严格口径属可加固项。另有 `OAuthGrantMapper`/`OAuthClientMapper` 的 `COLUMNS` 常量拼接与 `UserMapper` 两段 SQL 字面量拼接，均为编译期常量 + `#{}` 参数，无外部输入。
  - Observation（Info）：`agt_oauth_client.tenant_id` 可空（`BIGINT NULL`）用于全局客户端，ADR 015 已明确允许；仍属 BIGINT 租户列模型，非缺陷。
  - Observation（Info）：`DmsSuggestionProvider` 包含 `/tenant/distributors`、`/tenant/orders` 等前端路径前缀字符串，仅用于建议映射，无业务模块 import/依赖，不违反 `dms-assistant` 边界。
  - Observation（Low，范围外既有）：`docs/QUALITY_SCORE.md:859`（commit `4123d8b2`，早于 Issue #24）记录演示种子 `DEMO_BCRYPT` 对应的 8 字符演示口令明文（本次未复述），属本地演示夹具而非生产密钥，且不在本次 7 份权威文档清单内；建议后续记录不再引用口令明文。
- 剩余未完成项：无（A1 大范围验收清单 4 项 16 条断言已全部执行；未访问任何运行服务/容器，未修改源码、配置、测试或计划文件）。
