# R1：静态红线、`DistributorReadFacadeImpl` 标准分页、双 Advice 回归与门禁基线审计

## 任务元数据

- **任务编号**：R1（阶段 1 并行，优先级 P0）
- **关联 Issue / PR**：Issue #24 / Draft PR #25
- **对应闭环缺陷 / 回归范围**：Low-4（`DistributorReadFacadeImpl` 移除 `.last("LIMIT ...")`）+ B1–B6 静态合规与架构边界回归
- **预估完成时长**：4 分钟
- **难度评分**：2 / 4
- **委派智能体**：`codex`
- **工作树**：主工作树（只读，不开新工作树）
- **目标实例**：只读源码与本地仓库检查（不连接运行时服务）
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-retest-acceptance.md](../2026-12-30-cxl-ai-copilot-kit-retest-acceptance.md)

## 环境与防冲突禁令

- **只验不改源码、不提交 Git commit**；仅允许回写本 Spec 文件底部「已完成记录」。
- **绝对不动环境**：严禁 `docker`、`kill`/`pkill`、启停任何服务或修改隔离测试库/目录。

## 大范围验收清单

1. **零侵入 kit 边界校验**：
   - 核对 `../cxl-ai-copilot-kit` 工作区无因本次修复产生的脏改动；
   - 核对 `git diff 4397ae1..7dfbc24 --stat` 全部修改严格限定在本仓 `dms-app`、`dms-agent`、`dms-assistant`、`dms-distributor`、`frontend-admin` 与文档。
2. **Low-4 闭环验证（SQL 拼接零回归）**：
   - 检查 `dms-distributor/src/main/java/com/ld/dms/distributor/facade/DistributorReadFacadeImpl.java` 全文 `0` 处 `.last(`，改用 MyBatis-Plus `Page<DistributorEntity>` + `selectPage` 标准分页；
   - 扫描 `dms-assistant/`、`dms-agent/`、`dms-app/src/main/java/com/ld/dms/app/web/GlobalExceptionHandler.java` 确认 `0` 处 `${...}` SQL 拼接、`0` 处跨模块 Mapper 直接注入、`0` 处敏感明文/密钥硬编码。
3. **B1–B5 代码级防回归静态核对**：
   - `GlobalExceptionHandler`：确认同时显式捕获 `AgentRateLimitException`（`429` + `Retry-After` + `application/json`）与 `AiException`（400..599 语义映射，仅 5xx 记 `log.error`），且返回 JSON 前清除 `HandlerMapping.PRODUCIBLE_MEDIA_TYPES_ATTRIBUTE`；
   - `GrantViewIdStringMixin` + `DmsAgentOAuthConfig`：确认仅针对 `OAuthModels.GrantView.id()` 配置 `ToStringSerializer`，未改变全局 Long 序列化行为；
   - `DmsPrincipalResolver.resolvePlatform()`：确认 `superScope = false`，且 `audience` 为 `PLATFORM`；
   - `frontend-admin/src/api/agentOAuth.ts`：确认 `fetchImpl` 接入 `parseJsonPreservingIds`，5 个 `AGENT_DOMAIN_LABELS` 与后端 `DmsAgentDomains` 完全一致。
4. **门禁与双 Advice 回归单测复核**：
   - 只读复核 `docs/generated/db-schema.md`（31 表）、`dms-assistant/src/main/resources/knowledge/knowledge-bundle.json.gz`（`chunks=98`）及 B6 新增的双 Advice 回归用例覆盖 `AssistantSecurityAndOfflineTest`、`AgentMcpOAuthSecurityTest`、`GlobalExceptionHandlerTest`（只读运行上述定向单测或静态核验，确保不与并行任务冲突）。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新检查，将已完成断言、实测证据、发现缺陷与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Completed
- 断言统计（PASS / FAIL）：18 PASS / 1 FAIL（1 FAIL 为验收规格所列知识包路径不存在，定级 Observation、非产品缺陷；产品与门禁断言 18 PASS / 0 FAIL）
- 已完成检查与证据：
  1. **零侵入 kit 边界（PASS）**：
     - `git -C ../../cxl-ai-copilot-kit status --porcelain=v1 | wc -c` → `0`；`git -C ../../cxl-ai-copilot-kit status --short --branch` → `## main...origin/main`，HEAD `de87cdf`。
     - `git diff 4397ae1..7dfbc24 --stat` → `29 files changed, 1128 insertions(+), 57 deletions(-)`；路径审计 `allowed=29 out_of_scope=0`，全部落在 `dms-app/`、`dms-agent/`、`dms-assistant/`、`dms-distributor/`、`frontend-admin/`、`docs/`。
  2. **Low-4 闭环与 SQL 红线（PASS）**：
     - `rg -c '\.last\(' dms-distributor/src/main/java/com/ld/dms/distributor/application/facade/DistributorReadFacadeImpl.java` → 0 处（无输出）；`DistributorReadFacadeImpl.java:73-75` 已改为 `Page<DistributorEntity> pageResult = distributorMapper.selectPage(new Page<>(pageNo, pageSize, false), pageWrapper)`。
     - `rg -n --glob '*.java' '\$\{[^}]+\}' dms-assistant/src/main dms-agent/src/main dms-app/src/main/java/com/ld/dms/app/web/GlobalExceptionHandler.java` → 0 命中；全目录仅见 `dms-assistant/pom.xml` Maven 属性 `${redisson.version}` 与 `OAuthMapperSqlGuardTest.java:23` 防回归断言字符串 `doesNotContain("${")`，均非 SQL 拼接。
     - `rg -n --glob '*.java' '^import com\.ld\.dms\.(tenant|distributor|order|commission|settlement|integration|common)\..*mapper\.' dms-assistant/src/main dms-agent/src/main` → 0 命中；AI 模块仅注入自属 `AssistantMessageMapper`/`AssistantSessionMapper`（`dms-assistant`）与 `OAuthClientMapper`/`OAuthGrantMapper`（`dms-agent`），跨模块依赖均经 `*Facade` API。
     - main 源码密钥/密码/明文赋值扫描 → 0 命中；测试夹具中 2 处占位 JWT 常量（`DmsAgentTokenAuthenticatorTest.java:30`、`DmsAgentOAuthStoreOverrideTest.java:37`）均含 `test` 字样，仅为单测夹具，非生产硬编码密钥。
  3. **B1–B5 代码级防回归（PASS）**：
     - `GlobalExceptionHandler.java:56-64` 显式 `@ExceptionHandler(AgentRateLimitException.class)` 返回 429 + `Retry-After` + `jsonResponse`（`MediaType.APPLICATION_JSON`）；`:66-77` 显式 `@ExceptionHandler(AiException.class)`，`400..599` 语义映射（越界回退 500），仅 `status >= 500` 记 `log.error`；`:59`、`:68` 均调用 `clearProducibleMediaTypes`，`:150-152` 移除 `HandlerMapping.PRODUCIBLE_MEDIA_TYPES_ATTRIBUTE`。
     - `GrantViewIdStringMixin.java:9-12` 仅在 `id()` 标注 `@JsonSerialize(using = ToStringSerializer.class)`；`DmsAgentOAuthConfig.java:37-39` 仅针对 `OAuthModels.GrantView.class` 注册 `mixIn`；main 源码无其他 `ToStringSerializer`、`WRITE_NUMBERS_AS_STRINGS` 或全局 Long 序列化配置（`rg` 仅命中该混入）。
     - `DmsPrincipalResolver.java:69-82` 平台 Principal 使用 `PLATFORM_TENANT_ID("0")`、`AUDIENCE_PLATFORM("PLATFORM")`，第 80 行 `superScope=false`，授权集合为 `PLATFORM_ADMIN`。
     - `frontend-admin/src/api/agentOAuth.ts:65-86` `fetchImpl` 指向 `fetchPreservingIds`，后者调用 `parseJsonPreservingIds(text)`（`:77`）并重建 Response；只读脚本比对 `AGENT_DOMAIN_LABELS` 与 `DmsAgentDomains` 5 个域 → `exact_match=True count=5`（`分销商 / 订单与售后 / 分润 / 结算与提现 / 系统与集成`）。
  4. **门禁与双 Advice 回归单测（PASS）**：
     - `docs/generated/db-schema.md`：`核心表数量：31`、表概览 31 行、明细 31 节；只读比对 `V1__init_schema.sql` 的 31 张 `CREATE TABLE` 与快照表名集合一致，迁移 SHA-256 `244b985a...` 与文档声明一致。
     - 实际知识包 `dms-app/src/main/resources/knowledge-bundle/knowledge-bundle.json.gz`（`.gitignore` 构建期生成物，见 `scripts/build-knowledge-bundle.mjs:17`、ADR `015`）解压后 `chunks=98`、`routes=23`、`glossary=37`、`unsupported=0`、`guards=0`，解压 payload SHA-256 `6c7e8bf5...` 与 `manifest.json` `sha256` 一致；规格所列 `dms-assistant/src/main/resources/knowledge/knowledge-bundle.json.gz` 不存在（见观察项）。
     - B6 双 Advice 静态核对：`AssistantSecurityAndOfflineTest`（7 用例，`setControllerAdvice(new GlobalExceptionHandler(), new AssistantExceptionHandler())`，覆盖 400/401/404、SSE 非空 JSON、429+`Retry-After`、平台 0 `/tenant/*` 路由与无 TENANT 文档）；`AgentMcpOAuthSecurityTest`（9 用例，`setControllerAdvice(new GlobalExceptionHandler(), new AgentGatewayExceptionHandler())`，覆盖 REST/MCP 429+`Retry-After`、403/400/404、19 位 `grant.id` 字符串）；`GlobalExceptionHandlerTest`（15 用例，覆盖 `AiException` 400/401/403/404/429/500 与越界码、`AgentRateLimitException` 429+`Retry-After`+JSON、SSE 403/429 非空 JSON）。
     - 只读查看既有 `dms-app/target/surefire-reports/TEST-*.xml`（2026-12-30 16:30，非 R1 复跑）→ 三文件分别 `tests=7/9/15, errors=0, skipped=0, failures=0`，合计 `31/31` 通过。R1 未重新执行 Maven，遵守只读与防并行冲突要求。
- 发现缺陷与观察项（含定级）：
  - **Observation（非产品缺陷，验收规格路径偏差）**：R1 规格称知识包位于 `dms-assistant/src/main/resources/knowledge/knowledge-bundle.json.gz`，该路径不存在；实际由 `scripts/build-knowledge-bundle.mjs` 生成到 `dms-app/src/main/resources/knowledge-bundle/knowledge-bundle.json.gz`（ADR `015` 亦记录为 `dms-app` classpath 生成物），实测 `chunks=98`，门禁指标满足。建议修订下轮规格路径。
  - **Observation（非产品缺陷，工作树相对路径说明）**：工作树 `接入AI-copilot` 下 `../cxl-ai-copilot-kit` 不存在，实际共享 kit 位于 `../../cxl-ai-copilot-kit`（`main` @ `de87cdf`，工作区 0 脏改动）。
  - **产品缺陷**：未发现（0 Blocker / 0 High / 0 Medium / 0 Low 产品缺陷）。
- 剩余未完成项：无本任务未完成项；按只读要求未重跑 Maven 定向单测（仅静态复核并读取既有 16:30 surefire 报告），真实隔离环境 D1/D2/GrantID/Low-1/Low-2 闭环由 R2–R8 负责。
