# 015 接入通用 AI 基础库 `cxl-ai-copilot-kit`：10 模块薄适配、L0/L1 分层与 31 表基线

- **状态**：Accepted
- **实现与验收**：已实现并归档（Draft PR #25，尚未合入 `main`）；2026-12-30 独立集成验收 A0–A10 首轮 Failing（220 PASS / 22 FAIL，High×2 + Medium×1）→ 缺陷修复 B1–B7 `make verify` 退出码 0（后端 1426/1426、`frontend-admin` 109/109）→ 定向复测 R0–R9 Passing（424 断言 420 PASS / 4 FAIL 为 R5 Low 口径观察）→ F1 修复停用租户 AI 入口 `403/40302`（`make verify` 后端 1431/1431）→ F1-A 独立集成验收 Passing（93 项 92 PASS / 1 FAIL 为 RB12 Low 口径观察，集成测试 43/43，隔离环境 0 残留）；最新证据见 [QUALITY_SCORE.md](../QUALITY_SCORE.md)
- **最近更新**：2026-12-30
- **关联需求**：[GitHub Issue #24](https://github.com/seraphcxl8521/ld-distro-dms/issues/24)
- **关联文档**：[ARCHITECTURE.md](../../ARCHITECTURE.md)、[GLOSSARY.md](../../GLOSSARY.md)、[SECURITY.md](../SECURITY.md)、[FRONTEND.md](../FRONTEND.md)、[RELIABILITY.md](../RELIABILITY.md)、[001-modular-monolith-and-module-boundaries.md](001-modular-monolith-and-module-boundaries.md)、[002-saas-shared-db-tenant-isolation.md](002-saas-shared-db-tenant-isolation.md)、[004-tech-stack-and-infrastructure.md](004-tech-stack-and-infrastructure.md)、[008-iam-auth-rbac-and-tenant-context.md](008-iam-auth-rbac-and-tenant-context.md)、[014-ops-baseline-and-single-node-deployment.md](014-ops-baseline-and-single-node-deployment.md)、[deploy/README.md](../../deploy/README.md)

---

## 1. 背景与问题

系统已具备分销商、订单、分润、结算与集成核心业务能力，但缺少面向平台超级管理员与租户运营账号的应用内帮助入口，也缺少供外部 AI 应用受控访问租户只读数据的协议入口。通用基础库 `cxl-ai-copilot-kit` 已将构建期帮助知识包编译、OpenAI 兼容 SSE + Tools 客户端、离线 BM25 降级、MCP Streamable HTTP 网关、OAuth 2.1 / PKCE 与受控 DCR 等能力沉淀为可复用运行时。本次接入需要回答四个问题：

1. **接入范围**：一次性接入全部四块能力，还是只接入部分能力并保留自研实现并行？
2. **模块边界与 SPI 归属**：如何在不破坏既有 8 模块后端结构与 `SourceArchitectureGuardTest` 守卫的前提下接入外部基础库，并避免基础库依赖扩散到通用与业务模块？
3. **存储与 Schema 兼容**：基础库默认使用 Spring `JdbcClient` 与自带标准 DDL；本系统既有 `V1__init_schema.sql` 采用 `BIGINT` 租户/用户模型与 MyBatis-Plus，如何避免双套表结构或改写既有持久层边界？
4. **对外契约与构建发布**：如何保证既有渠道 API、前端调用与单槽部署配置零破坏；阶段 1 本地联调免远程发包，以及 Docker 镜像可重复构建且仓库零二进制缓存污染？

## 2. 约束

- **架构守卫不变**：后端保持现有 10 个 Maven 模块与依赖方向，不新增基础库以外的业务模块；`dms-common` 与 6 个业务模块（`dms-tenant-iam`、`dms-distributor`、`dms-order`、`dms-commission`、`dms-settlement`、`dms-integration`）不得引用 `com.cxl.ai` 或反向依赖 `dms-assistant` / `dms-agent`；`SourceArchitectureGuardTest` 继续强制守卫。
- **数据库基线不动**：保留 `V1__init_schema.sql` 既有 `BIGINT` 租户/用户列、中文注释、软删除与 `extra_json` 约定；新表压平并入同一 `V1`（31 表），不启动基础库默认 `JdbcClient` 存储，不修改既有业务表语义。
- **L0 / L1 安全边界**：[SECURITY.md](../SECURITY.md) 优先于实现便利。应用内帮助助手维持 `assistant-tools: []` 的 L0 只读边界；外部智能体一期仅面向租户运营账号开放只读洞察，不开放写操作（L2/L3）与高危动作（L4），物理级永不注册 `pii:decrypt`。
- **对外契约 100% 兼容**：既有四通道 API、前端双通道会话与 `X-Tenant-Id` 删除约定、OAuth/MCP 协议路径、`dms:l1:read` Scope、`DMS_AI_*` / `DMS_AGENT_*` 环境变量及单槽发布流程保持兼容。
- **零密钥与零二进制缓存污染**：严禁在源码、配置、文档、日志或镜像层写入真实密钥/token；严禁把本地编译的 JAR、npm 包或 `~/.m2` 产物提交进仓库。

## 3. 决策

### 3.1 一次性全量接入 4 块能力并保留 2 个薄适配模块

按“全量接入、薄适配、不并行双实现”的原则，一次性接入 `cxl-ai-copilot-kit` 四个能力块，后端模块由 8 个扩展为 10 个（新增 `dms-assistant`、`dms-agent`），`dms-app` 仍为唯一装配入口：

| 能力块 | 基础库产物 | 宿主落点 | 保留的薄适配职责 |
| --- | --- | --- | --- |
| 知识包编译 | `@cxl-ai/knowledge-bundle-cli` | `scripts/build-knowledge-bundle.mjs`、`Makefile` 与 Docker 构建阶段 | 仅保留帮助手册 `docs/help/tenant/*.md`、`docs/help/platform/*.md`、`GLOSSARY.md`、已批准产品规格与 `frontend-admin` 路由权限白名单的来源配置及 `make build-knowledge` 门禁接入；确定性打包、中文语言门禁与 manifest 校验由基础库 CLI 完成 |
| 应用内帮助助手后端 | `ai-assistant-spring-boot-starter`、`ai-runtime-satoken` | `dms-assistant`（薄适配层） | 宿主共用 SPI 与配置映射、双通道身份适配、MyBatis-Plus 会话/消息存储、提示词与建议、异步 SSE 任务 `TenantContext` 传播 |
| 外部智能体网关与委托授权 | `agent-mcp-spring-boot-starter`、`agent-oauth-spring-boot-starter` | `dms-agent`（薄适配层） | 5 个只读业务域目录与 RBAC 映射、13 个 L1 只读工具、MyBatis-Plus OAuth 客户端/授权存储、`token_version` 熔断鉴权、审计桥接、薄 REST 入口与授权管理控制器 |
| 前端助手 SDK | `@cxl-ai/ai-assistant-core`、`@cxl-ai/ai-assistant-vue` | `frontend-admin` | 按通道注入 `Authorization` 请求头、`Element Plus` 右侧抽屉、授权确认页与已授权 AI 应用视图适配 |

模块依赖与边界如下（详见 [ARCHITECTURE.md](../../ARCHITECTURE.md)）：

```mermaid
flowchart TD
    App["dms-app（唯一装配入口）"] --> Assistant["dms-assistant（薄适配层）"]
    App --> Agent["dms-agent（薄适配层）"]
    Assistant --> Iam["dms-tenant-iam（只读 Facade / 安全快照）"]
    Assistant --> KitA["ai-assistant-spring-boot-starter"]
    Agent --> Assistant2["dms-assistant（共用 SPI）"]
    Agent --> KitM["agent-mcp-spring-boot-starter"]
    Agent --> KitO["agent-oauth-spring-boot-starter"]
    Agent --> Biz["6 个业务模块只读 Facade"]
    KitA --> Core["ai-runtime-core"]
    KitM --> Core
    KitO --> Core
```

- **共用 SPI 放在 `dms-assistant`**：`DmsPrincipalResolver`、`DmsAiRateLimiter`、`DmsEphemeralStateStore`、`DmsIdGenerator` 与助手提示词/建议 Provider，以及覆盖基础库默认实现的 `AssistantSessionStore` / `AssistantMessageStore`，均归属 `dms-assistant`；`dms-agent` 通过既有模块依赖单向复用，不反向要求 `dms-assistant` 依赖 `dms-agent`。
- **Agent 专属 SPI 放在 `dms-agent`**：`DmsOAuthClientStore`、`DmsOAuthGrantStore`、`DmsResourceScopeCatalogProvider`、`DmsWorkspaceMetaProvider`、`DmsAgentJwtTokenCodec`、`DmsAgentTokenAuthenticator`、`DmsAgentToolExecutionService`、`DmsAiAuditSink` 与宿主授权控制器全部落在 `dms-agent`。
- **业务模块零 AI 基础设施依赖**：6 个业务模块与 `dms-common` 不引入 `cxl-ai-copilot-kit`，也不承载其 SPI；`dms-agent` 仅通过业务模块公开只读 Facade 取数，严禁引用业务模块 `infrastructure` 或 `*Mapper`；`dms-assistant` 不引用任何业务域模块。
- `SourceArchitectureGuardTest` 将 `dms-assistant`、`dms-agent` 纳入 `${...}` 非参数化 SQL、原生 SQL 拼接与 `@Scheduled` 集中声明守卫，并新增上述依赖方向断言。

### 3.2 L0/L1 分层与通道边界

- **应用内帮助助手（L0 纯文档问答）**：
  - 仅接受 `TENANT` 与 `PLATFORM` 双通道登录态，显式拒绝分销商通道与匿名请求；`tenantId` 只从服务端 Token-Session 读取，绝不信任请求头 `X-Tenant-Id`。
  - 配置映射 `DMS_AI_* → cxl.ai.assistant.*`，助手固定 `assistant-tools: []`（宿主强制清空，保持 L0 只读边界）；会话与消息按 `(tenant_id, user_id)` 与 `audience` 本人隔离。
  - 契约保持 `/api/assistant/*` 路径与 POST SSE 流式协议（前端 `Accept: text/event-stream` 调用 `/api/assistant/chat/stream`）；未配置 `DMS_AI_API_KEY` 时自动降级为离线知识检索（`OFFLINE_SEARCH`）。异步 SSE 工作线程按 `PrincipalContext` 绑定并清理 `TenantContext`。
  - 授权站内路由直达只允许知识包白名单内、且当前用户受众与权限可访问的页面；限流按分钟/天配置。
- **外部智能体（L1 只读洞察）**：
  - 一期仅面向**租户运营账号**开放委托授权；平台超级管理员与分销商不得进入 OAuth 授权或授权管理接口，平台端登录态不会被用于授权。
  - Scope 固定为 `dms:l1:read`，并叠加 5 个只读业务域 `resourceScopes.domains` 裁剪：`distributor`（分销商）、`order`（订单与售后）、`commission`（分润）、`settlement`（结算与提现）、`system`（系统与集成），每个域与租户 RBAC 权限点映射，按用户当前权限动态裁剪可选项。
  - 开放 13 个 L1 只读 `AiTool`（工作台概览 1、分销商 3、订单与逆向 3、分润 3、结算与提现 2、系统诊断 1），同时保留 MCP Streamable HTTP `/mcp` 与薄 REST 入口 `GET /api/agent/tools`、`POST /api/agent/tools/{name}`。
  - 工具执行统一强制分页 `pageSize ≤ 50`、`PiiSanitizer` 二次脱敏、Redisson 限流，并把工具调用与授权撤销审计写入 `cmn_audit_log`（`channel='agent'`）；不提供任何写操作，永不注册 `pii:decrypt`。
  - 前端落地 `/oauth/consent` 独立授权确认页（租户登录态，5 域可勾选子集）、`/tenant/profile/agent-grants`「已授权 AI 应用」页（本人或租户管理员查询/撤销）与操作日志 `agent`（外部智能体）通道筛选。

### 3.3 V1 压平 31 表 + MyBatis-Plus Store SPI

- `V1__init_schema.sql` 由 27 表压平扩展为 **31 张核心表**：新增 `ai_assistant_session`、`ai_assistant_message`（归属 `dms-assistant`）与 `agt_oauth_client`、`agt_oauth_grant`（归属 `dms-agent`），并在 `tnt_user` 增加 `token_version` 列；`docs/generated/db-schema.md` 由 `make generate-db-schema` 自动重生成并经 Schema 门禁校验无漂移。
- 以 MyBatis-Plus Mapper 实现基础库 4 个 Store SPI，覆盖并停用基础库默认 `JdbcClient` / 内存存储：
  - `AssistantSessionStore` → `ai_assistant_session`（`deleted_at` + `delete_token = id` 软删除）
  - `AssistantMessageStore` → `ai_assistant_message`
  - `OAuthClientStore` → `agt_oauth_client`（允许 `tenant_id = NULL` 的全局客户端，纳入平台表白名单）
  - `OAuthGrantStore` → `agt_oauth_grant`（强制 `tenant_id` 条件，参数化 SQL）
- 继续落实多租户与持久层红线：`TenantLineInnerInterceptor` Fail-Closed，所有查询/更新显式携带 `tenant_id`；`agt_oauth_client` 与 `agt_oauth_grant` 是 `dms-agent` 唯一允许写入的表；`dms-app` 的 `@MapperScan` 显式纳入 `com.ld.dms.assistant.store` 与 `com.ld.dms.agent.store`。

### 3.4 OAuth 2.1 + 5 域裁剪 + `token_version` 秒级熔断

- **OAuth 2.1 / PKCE 与受控 DCR**：精确开放 `/.well-known/oauth-protected-resource`、`/.well-known/oauth-authorization-server`、`/oauth/authorize`、`/oauth/authorize/decision`、`/oauth/token`、`/oauth/register`、`/oauth/revoke` 及 `/mcp`；授权码流程使用 PKCE（S256），动态客户端注册（DCR）默认开启并受分钟级限流、回调主机白名单（`localhost`/`127.0.0.1` 始终允许，其余通过 `DMS_AGENT_ALLOWED_REDIRECT_HOSTS` 配置）与 HTTP/HTTPS 回调校验约束；支持授权撤销与刷新令牌哈希存储。
- **秒级熔断鉴权**：宿主扩展 `DmsAgentJwtTokenCodec` 在签发 Access Token 时写入 `tnt_user.token_version`（`tv` claim）；`DmsAgentTokenAuthenticator` 在每次 `/mcp` 或 `/api/agent/tools` 调用时实时校验：JWT 验签/过期/`act`/`dms:l1:read`/`aud=TENANT` → 租户状态 `ACTIVE` → 用户状态 `ACTIVE` 且 `token_version == tv` → 授权记录 `ACTIVE`、未撤销、未过期 → 实时注入用户当前 RBAC 权限与授权业务域子集。修改密码、用户停用/删除、强制踢下线或租户停用会使 `token_version` 自增或状态失效，既有未过期 Access Token 在下一次调用立即失效；权限调整因每次调用实时注入当前 RBAC 权限而立即按新权限裁剪。
- **审计、脱敏与生产强校验**：`DmsAiAuditSink` 将工具调用与 `AGENT_GRANT_REVOKED` 桥接到 `cmn_audit_log`（`channel='agent'`），`detail` 经 `PiiSanitizer` 脱敏并截断，不含明文 PII、Token 或密钥；`ProductionSecurityValidator` 在 `prod` profile 下除既有密钥外，启用 OAuth 时要求注入非占位且至少 32 字节的 JWT 密钥与公开 Issuer，否则启动 Fail-Fast；`DMS_AI_API_KEY` 允许留空走离线降级。
- 前端与协议端点解耦：3 个内部授权接口 `/api/agent/oauth/consent-context`、`/api/agent/grants`、`/api/agent/grants/{id}/revoke` 的 DTO 对齐基础库 `resourceScopes` 模型，接口路径与用户可见语义保持不变。

### 3.5 阶段 1 本地联调与 BuildKit 容器内分发

- **阶段 1 本地联调（免远程发包）**：Java 依赖读取本机 `~/.m2` 中基础库安装的 `com.cxl.ai:*` 快照；`frontend-admin/package.json` 通过本地 `file:` 引用基础库 `packages/ai-assistant-core` 与 `packages/ai-assistant-vue`；生成的知识包目录 `dms-app/src/main/resources/knowledge-bundle/` 与 JAR/npm 产物均被 `.gitignore` 忽略，不提交仓库。
- **BuildKit 上下文 `cxl_kit`**：`deploy/docker/backend.Dockerfile` 与 `deploy/docker/web.Dockerfile` 启用 `# syntax=docker/dockerfile:1`，通过 `additional_contexts` 的 `cxl_kit` 引入基础库源码目录（本地 `deploy/local/docker-compose.yml` 默认 `../../../cxl-ai-copilot-kit`，生产 `deploy/prod/single-node/docker-compose.yml` 默认 `../../../../cxl-ai-copilot-kit`，可用 `CXL_AI_COPILOT_KIT_DIR` 覆盖）；`Makefile docker-build` 显式透传 `--build-context cxl_kit="$(CXL_AI_COPILOT_KIT_DIR)"`。
  - 后端镜像：`kb-builder` 阶段在容器内调用知识包编译脚本产出知识包到 classpath `/knowledge-bundle/`；`builder` 阶段先在容器本地 Maven 仓库安装基础库 Java 模块，再打包 DMS 10 模块可执行 JAR。
  - 前端镜像：`kit-builder` 阶段在容器内构建基础库前端包，再安装依赖并构建 `frontend-admin` 产出 `dist/`。
  - 不在仓库或镜像层提交预编译二进制缓存，保证镜像可重复构建。
- **后续演进**：基础库发布私服后可把依赖解析从“构建上下文内编译安装”切换为私服坐标，宿主薄适配层与现有边界不变。

### 3.6 2026-12-31 基础库 0.1.0 更新适配

- 新增 `ai-runtime-autoconfigure` 模块集中注册公共运行时 Bean（`ObjectMapper`、`PiiSanitizer`、`AiRateLimiter`、`EphemeralStateStore`、`IdGenerator`、`PrincipalResolver`、`AiToolRegistry`、`AiAuditSink`）；根 POM 增加该模块版本管理，DMS 自定义 Bean 仍通过 `@ConditionalOnMissingBean` 覆盖默认实现。
- OAuth 2.1 控制器增加同源校验（`/oauth/authorize/decision`、`/api/agent/grants/{id}/revoke`）；宿主 Nginx 代理改用 `Host $http_host` 保留端口，Vite 开发代理对 `/api`、`/oauth/authorize` 保持 `changeOrigin: false`，避免代理改写 Host 导致同源校验误拒绝。
- `DmsAgentJwtTokenCodec` 继承 kit 的 issuer 与时钟偏移配置，签发 token 写入 `iss` 并在验签时校验；保留 `tnt_user.token_version` 秒级熔断扩展。
- `DmsAssistantChatService` 改用虚拟线程执行器与动态 SSE 超时，并继承 kit 的 `close()` 关闭线程池；知识包默认 fail-fast 与 sha256 校验。
- kit 新增配置项（`cxl.ai.oauth.trust-forwarded-headers`、`consent-origin-check-enabled`、`jwt-clock-skew-seconds`、`jwt-expected-audience`、`cxl.ai.runtime.node-id`、`cxl.ai.assistant.fail-fast` 等）按安全默认值生效；宿主 `DmsIdGenerator` 继续使用 MyBatis-Plus 雪花 ID。

## 4. 备选方案与取舍

| 方案 | 优点 | 放弃原因 |
| --- | --- | --- |
| 保持全自研应用内助手与外部 Agent 网关，不接入通用基础库 | 零迁移成本，现有实现稳定 | 知识包编译、SSE/Tools、MCP 与 OAuth 逻辑跨项目重复维护，能力升级需逐仓库同步 |
| 仅接入部分能力块（如只接应用内帮助助手） | 单次改动更小 | 两套运行时与协议契约长期并存，外部智能体侧仍需维护重复实现；全量接入边界更清晰 |
| 启用基础库默认 `JdbcClient` 存储与标准 DDL | 宿主 Store 代码最少 | 与既有 `V1` 基线 `BIGINT` 租户/用户模型、软删除约定与 MyBatis-Plus 持久层边界冲突（[002](002-saas-shared-db-tenant-isolation.md)），会产生双套表结构或被迫改基线 |
| 将共用 SPI 放入 `dms-common` | 看似更通用 | 会让所有业务模块被迫传递 AI 基础库依赖，违反 `dms-common` 与业务模块零 AI 依赖原则；SPI 使用方仅限 AI 适配模块 |
| 把本地编译的 JAR/npm 包或知识包提交仓库或打入镜像缓存 | 构建无需额外上下文 | 二进制缓存污染仓库且难以审计；改用 BuildKit `cxl_kit` 容器内编译更干净、可重复 |
| 阶段 1 先发布私服再接入 | 依赖管理规范 | 阻塞本地联调与验证节奏；先用本机 Maven 仓库与本地包、容器内编译，后续切私服成本很低 |

## 5. 影响与验证方式

- **对现有架构的影响**：
  - 后端 8 模块扩展为 **10 模块**，新增两个薄适配模块；`dms-common`、6 个业务模块与既有跨模块依赖方向不变；
  - `V1__init_schema.sql` 压平为 **31 张表**，新增 4 张 AI 相关表与 `tnt_user.token_version`，`docs/generated/db-schema.md` 同步更新；
  - `frontend-admin` 新增基础库本地包依赖、应用内帮助助手右侧抽屉、`/oauth/consent` 授权确认页、`/tenant/profile/agent-grants` 页与操作日志 `agent` 通道筛选；
  - `deploy/docker/backend.Dockerfile`、`deploy/docker/web.Dockerfile`、两份 Docker Compose、根与单机 `.env.example` 与 `deploy/docker/nginx/default.conf.template` 增加 AI 环境变量透传、BuildKit `cxl_kit` 上下文与精确协议路由；
  - `ARCHITECTURE.md`、`GLOSSARY.md`、`docs/SECURITY.md`、`docs/FRONTEND.md`、`docs/RELIABILITY.md`、`AGENTS.md` 与 `docs/design-docs/index.md` 同步反映以上事实。
- **验证方式**：
  - **知识包与语言门禁**：`make build-knowledge` 确定性编译并通过 zh-CN 严格语言门禁，`--check` 校验生成物一致；
  - **Schema 与持久层**：`make generate-db-schema` 后 Schema 门禁确认 31 表无漂移，`@MapperScan` 与 4 个 Store SPI 均走既有 MyBatis-Plus 表且默认 `JdbcClient` 存储未启用；
  - **架构守卫**：`SourceArchitectureGuardTest` 通过，确认 `dms-common` 与 6 个业务模块零 `com.cxl.ai` 引用、两个薄适配模块依赖方向与 SQL 守卫生效；
  - **安全与协议回归**：双通道助手隔离/拒分销商/忽略 `X-Tenant-Id`/离线降级/限流、OAuth 2.1 + PKCE + 受控 DCR + `/mcp` 与 `/api/agent/tools` 主链路、`token_version` 秒级熔断、PII 脱敏与 `cmn_audit_log`（`channel='agent'`）审计均有自动化回归测试；
  - **前端与运维静态校验**：`frontend-admin` 类型检查、Vitest（帮助抽屉、授权确认页、已授权应用页、操作日志筛选等）与双端构建；`docker compose config`、Dockerfile BuildKit 校验、`nginx -t` 及 `/oauth/consent` 未被反代劫持的路由核对；
  - **统一门禁与实测留痕**：最终以 `make verify` 退出码为准，实测命令与结果登记在 [QUALITY_SCORE.md](../QUALITY_SCORE.md)，未实测项如实标注 `Not measured`。
