# Issue #24 停用租户 AI 入口状态码统一修复（F1：401 → 403/40302）

- 状态：Completed
- 负责人：Claude Code（F1 worker）
- 开始日期：2026-12-30
- 关联规格/设计/Issue：Issue #24 / Draft PR #25；关联定向复测计划 [2026-12-30-cxl-ai-copilot-kit-retest-acceptance.md](2026-12-30-cxl-ai-copilot-kit-retest-acceptance.md) 与 R5 Spec [R5-circuit-breaker-d1-retest.md](2026-12-30-cxl-ai-copilot-kit-retest-acceptance-specs/R5-circuit-breaker-d1-retest.md)；基线设计 [ADR 015](../../design-docs/015-cxl-ai-copilot-kit-integration.md)；安全基线 [SECURITY.md](../../SECURITY.md)

## 目标

统一租户 `SUSPENDED` 时 AI 入口的 fail-closed 状态码为 HTTP `403` / `code=40302`（`租户已停用`，与 `/api/tenant/**` 口径一致），同时保持无效、过期、已撤销授权、停用账号与 `token_version` 不匹配凭据的 `401` 语义，且不修改只读依赖 `cxl-ai-copilot-kit`。

## 背景与约束

2026-12-30 定向复测 R5 记录 Low 口径观察：停用租户后 `GET /api/assistant/suggestions` 与 `POST /api/assistant/chat/stream` 返回 `401 code=40100 Unauthenticated principal`；`POST /mcp` 与 `GET/POST /api/agent/tools/**` 返回 `401 invalid_token`；与 `/api/tenant/**` 的 `403/40302` 不一致。`cxl-ai-copilot-kit`（`/Volumes/Data_Mac/Workspace/orca/workspaces/cxl-ai-copilot-kit`）为只读参考，不允许修改；本轮不启动隔离运行时环境，仅做源码修复、自动化回归与全量门禁。

## 根因

- `DmsPrincipalResolver.resolveTenant()` 在 `tenantQueryFacade.isTenantActive(tenantId)` 为 `false` 时返回 `Optional.empty()` → kit `AssistantController.requirePrincipal()` 抛 `AiException.unauthorized(...)` → 宿主 `GlobalExceptionHandler` 映射为 `401/40100`。
- `DmsAgentTokenAuthenticator.authenticate()` 对停用租户返回 `Optional.empty()`；kit `McpStreamableHttpController.authenticate()` 捕获全部 `RuntimeException` 并统一返回 `401 invalid_token`，薄 REST `DmsAgentToolRestController` 亦将空结果映射为 `401`。

## 范围与非目标

- 范围：`dms-assistant`、`dms-agent`、`dms-app` 内的停用租户状态码处理与对应回归测试；最小化更新 `AGENTS.md`、`docs/QUALITY_SCORE.md`、`docs/SECURITY.md`、`docs/PLANS.md`、`docs/exec-plans/tech-debt-tracker.md` 与本文档。
- 非目标：不修改 `cxl-ai-copilot-kit`；不改变 RBAC 缺失 `403`、匿名/无效/过期/撤销/停用账号 `401`、分销商与平台通道隔离、SSE 错误响应非空 `application/json` 行为；不重跑真实 MySQL/Redis/浏览器黑盒复测，不回写已归档的复测计划与 Spec 历史记录。

## 步骤

- [x] 测试先行：更新/新增 `DmsPrincipalResolverTest`、`DmsAgentTokenAuthenticatorTest`、`AssistantSecurityAndOfflineTest`、`GlobalExceptionHandlerTest` 等用例；修复前定向运行确认 `DmsPrincipalResolverTest.suspendedTenantSignalsForbiddenTenantSuspendedError` 失败（`Expecting code to raise a throwable`）。
- [x] `DmsPrincipalResolver`：停用租户抛出 `BusinessException(ErrorCode.TENANT_SUSPENDED)`；停用账号与分销商/匿名仍返回空（保持 kit `401`）。
- [x] `GlobalExceptionHandler.handleBusinessException`：显式返回 `application/json` 并在返回前清除 `PRODUCIBLE_MEDIA_TYPES_ATTRIBUTE`，保证 `POST /api/assistant/chat/stream`（`produces=text/event-stream`）在 `Accept: text/event-stream` 下也返回非空 JSON。
- [x] `DmsAgentTokenAuthenticator`：拆分 `verifyToken()`（验签/过期/`act`/Scope/`aud=TENANT`/正整数 ID/`tv` claim）；租户存在且非 `ACTIVE` 时抛 `TENANT_SUSPENDED`，租户不存在仍返回空；新增 `rejectSuspendedTenant()` 供宿主拦截器使用（仅验签静态 claims + 查询租户状态，不重复查询用户与授权）。
- [x] 新增宿主侧 `DmsAgentTenantInterceptor` + `DmsAgentWebMvcConfig`，注册到 `/mcp`、`/mcp/**`、`/api/agent/tools/**`，在 kit MCP 控制器吞掉异常前由宿主 `GlobalExceptionHandler` 统一返回 `403/40302`。
- [x] 更新/新增测试：`DmsAgentTokenAuthenticatorTest`（停用租户、`rejectSuspendedTenant` 边界、停用账号/改密/撤销/无效仍为空）、`DmsAgentToolRestControllerTest`（REST 直接透传 `TENANT_SUSPENDED`）、`AgentMcpOAuthSecurityTest`（双 Advice + 宿主拦截器下 `/mcp` 与 `/api/agent/tools/**` 停用租户 `403/40302`，恢复启用后旧 Token 因 `token_version` 递增 `401`、新 Token `200`）、`AssistantSecurityAndOfflineTest`、`DmsAgentWebMvcConfigTest`。
- [x] 运行定向测试与全量 `make verify`，登记质量与安全文档，关闭技术债条目。

## 变更文件

- `dms-assistant/src/main/java/com/ld/dms/assistant/spi/DmsPrincipalResolver.java`
- `dms-agent/src/main/java/com/ld/dms/agent/security/DmsAgentTokenAuthenticator.java`
- `dms-agent/src/main/java/com/ld/dms/agent/security/DmsAgentTenantInterceptor.java`（新增）
- `dms-app/src/main/java/com/ld/dms/app/security/DmsAgentWebMvcConfig.java`（新增）
- `dms-app/src/main/java/com/ld/dms/app/web/GlobalExceptionHandler.java`
- 测试：`DmsPrincipalResolverTest`、`DmsAgentTokenAuthenticatorTest`、`DmsAgentToolRestControllerTest`、`AgentMcpOAuthSecurityTest`、`AssistantSecurityAndOfflineTest`、`GlobalExceptionHandlerTest`、`DmsAgentWebMvcConfigTest`（新增）
- 文档：`AGENTS.md`、`docs/QUALITY_SCORE.md`、`docs/SECURITY.md`、`docs/PLANS.md`、`docs/exec-plans/tech-debt-tracker.md`、本计划

## 设计决策

- **为什么采用宿主侧拦截器**：kit 只读，且 `McpStreamableHttpController.authenticate()` 会把所有 `RuntimeException` 吞为 `401 invalid_token`；仅在 `DmsAgentTokenAuthenticator` 抛异常只对薄 REST 生效。新增 `DmsAgentTenantInterceptor` 在 `DispatcherServlet` 进入控制器前调用 `rejectSuspendedTenant()`，抛出的 `BusinessException` 由宿主 `GlobalExceptionHandler` 统一映射，既复用 `IamChannelInterceptor`/`GlobalExceptionHandler` 既有错误契约，又不触碰 kit。
- **错误体约定**：停用租户在 `/api/assistant/**`、`/mcp`、`/api/agent/tools/**` 统一返回 HTTP `403`、`Content-Type: application/json` 与非空宿主 `ApiResponse`：`{"code":40302,"message":"租户已停用","data":null,"traceId":"<traceId>"}`（`/mcp` 不再返回 OAuth 风格 `{"error":"invalid_token"}`，因为该语义仅适用于无效凭据 `401`）。
- **判定顺序与兼容**：先验签/过期/`act`/Scope/`aud`/ID/`tv`，静态 claims 不合法仍由下游 `401`；租户不存在仍为 `401`；租户存在且非 `ACTIVE` 优先判定 `403/40302`；`ACTIVE` 租户下用户停用、`token_version` 不匹配、授权撤销/过期均保持 `401 invalid_token`。停用租户会由平台服务递增全部账号 `token_version`，恢复启用后旧 Agent Token 因 `tv` 过期保持 `401`，重新签发 Token 与重新登录助手会话恢复 `200`。

## 验证

- 定向测试（修复前失败确认）：`mvn -B -ntp -pl dms-assistant,dms-agent,dms-app -am test -Dtest='DmsPrincipalResolverTest,DmsAgentTokenAuthenticatorTest,AssistantSecurityAndOfflineTest,GlobalExceptionHandlerTest' -Dsurefire.failIfNoSpecifiedTests=false`
  - 修复前：`dms-assistant` 失败（`DmsPrincipalResolverTest.suspendedTenantSignalsForbiddenTenantSuspendedError: Expecting code to raise a throwable`）。
- 定向测试（修复后）：
  - `export JAVA_HOME=/opt/homebrew/opt/openjdk@21 PATH="/opt/homebrew/opt/openjdk@21/bin:$PATH" && mvn -B -ntp -pl dms-assistant,dms-agent,dms-app -am test -Dtest='DmsPrincipalResolverTest,DmsAgentTokenAuthenticatorTest,DmsAgentToolRestControllerTest,AssistantSecurityAndOfflineTest,AgentMcpOAuthSecurityTest,GlobalExceptionHandlerTest' -Dsurefire.failIfNoSpecifiedTests=false` → `BUILD SUCCESS`：`dms-assistant` 7/7、`dms-agent` 15/15（`DmsAgentTokenAuthenticatorTest` 11 + `DmsAgentToolRestControllerTest` 4）、`dms-app` 33/33（`GlobalExceptionHandlerTest` 15 + `AssistantSecurityAndOfflineTest` 9 + `AgentMcpOAuthSecurityTest` 9）。
  - `mvn -B -ntp -pl dms-app -am test -Dtest='DmsAgentWebMvcConfigTest' -Dsurefire.failIfNoSpecifiedTests=false` → `BUILD SUCCESS`，1/1。
- 全量门禁：`export JAVA_HOME=/opt/homebrew/opt/openjdk@21 PATH="/opt/homebrew/opt/openjdk@21/bin:$PATH" && make verify` → 退出码 0
  - `build-knowledge`：`chunks=98 helpDocs=7 specDocs=1 routes=23 glossary=37 unsupported=0 guards=0`
  - `generate-db-schema`：`Generated docs/generated/db-schema.md with 31 tables (sha256=244b985a17129e52e7cc35c95e87fa509a3e1a47cb01694f6bcbcba3adc961b2)`，无漂移；`verify-demo-seed` 与生成器输出一致
  - `verify-backend`：10 模块 **1431/1431**（`dms-common` 64 + `dms-tenant-iam` 152 + `dms-distributor` 118 + `dms-order` 138 + `dms-commission` 204 + `dms-settlement` 125 + `dms-integration` 76 + `dms-assistant` 33 + `dms-agent` 89 + `dms-app` 432，0 failures/errors/skipped）
  - `verify-frontend`：`frontend-admin` 20 文件 Vitest 109/109 + `vite build`；`frontend-mobile` `build:h5` / `build:mp-weixin` 均 `DONE Build complete`
- 结果：通过。停用租户在助手与 Agent 入口统一返回 `403/40302` 非空 JSON；无效/过期/撤销/停用账号/`token_version` 不匹配仍为 `401`；RBAC 缺失仍为 `403`；SSE 错误响应保持非空 `application/json`。

## 风险与回退

- 风险：宿主拦截器仅在 `/mcp`、`/mcp/**`、`/api/agent/tools/**` 路径生效；若未来调整 `cxl.ai.mcp.path`，需同步更新 `DmsAgentWebMvcConfig` 的路径模式（当前配置固定 `/mcp`）。
- 回退：回退 F1 代码提交即可恢复旧口径；不涉及数据库迁移或 schema 变更。

## 结果（完成时填写）

- 实际结果：F1 修复完成并合入当前分支，关闭 R5 Low 口径观察；未修改 `cxl-ai-copilot-kit`。
- 验证证据：见上方定向测试与 `make verify` 实测；代码提交 SHA `26c923a`，质量登记见 `docs/QUALITY_SCORE.md` 顶部 2026-12-30 F1 验证记录。
- 与计划的偏差：无；仅未执行真实隔离环境重跑（本轮任务明确不启动容器/服务）。
- 遗留技术债：无新增；`TD-007` 已置 `Resolved`。后续如复跑真实隔离环境，可在 R5 原停用租户用例上复验 `403/40302` 与恢复后新 Token `200`。
