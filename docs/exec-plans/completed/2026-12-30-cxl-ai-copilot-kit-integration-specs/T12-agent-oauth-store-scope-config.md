# T12：`dms-agent` OAuth 存储 SPI、5 域目录与配置

## 任务元数据

- **任务编号**：T12（DAG 依赖展开层，优先级 P1）
- **前置依赖**：T01、T02
- **关联 Issue**：Issue #24
- **预估完成时长**：6 分钟
- **难度评分**：3 / 4
- **委派智能体**：`claude`
- **工作树**：新开独立工作树 `../ld-distro-dms-ai-t12`
- **分支**：`ai/t12-agent-oauth-store`（基于主分支最新 `HEAD` 切出）
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-integration.md](../2026-12-30-cxl-ai-copilot-kit-integration.md)

## 目标与参考

在 `dms-agent` 中基于 MyBatis-Plus 实现 `OAuthClientStore` 与 `OAuthGrantStore`（覆盖停用默认 `JdbcClient` 存储），实现 5 个只读业务域的 `ResourceScopeCatalogProvider` 与 `WorkspaceMetaProvider`，并强制限制 OAuth 授权与管理仅面向 `TENANT` 通道租户运营账号。

参考：`../cxl-ai-copilot-kit/java/agent-oauth-spring-boot-starter/`、`../ld-car-dealership-erp/docs/design-docs/016-cxl-ai-copilot-kit-integration.md`。

## 精准改动清单

1. 在 `dms-agent/src/main/java/com/ld/dms/agent/store/` 新增：
   - `OAuthClientEntity` / `OAuthClientMapper` / `DmsOAuthClientStore implements OAuthClientStore`（对应 `agt_oauth_client`，显式校验 `tenant_id IS NULL OR tenant_id = #{tenantId}`，100% 参数化 SQL）；
   - `OAuthGrantEntity` / `OAuthGrantMapper` / `DmsOAuthGrantStore implements OAuthGrantStore`（对应 `agt_oauth_grant`，支持本人查询/撤销、租户管理员按租户查询/撤销、`touchLastUsed`、按 `refresh_token_hash` 检索）。
2. 在 `dms-agent/src/main/java/com/ld/dms/agent/scope/` 新增：
   - `DmsAgentDomains` 常量与权限映射：5 个只读域 `distributor`、`order`、`commission`、`settlement`、`system`；
   - `DmsResourceScopeCatalogProvider implements ResourceScopeCatalogProvider`：按当前租户运营账号实际拥有的 `TenantPermission` 动态返回可勾选域列表；拒绝非 `TENANT` 通道；
   - `DmsWorkspaceMetaProvider implements WorkspaceMetaProvider`：通过 `TenantQueryFacade` 返回真实租户名称。
3. 在 `dms-agent/src/main/java/com/ld/dms/agent/config/` 新增 `DmsAgentOAuthConfig`（注册 Store/Scope/Meta Bean，并确保 `AgentGrantController` / `OAuthAuthorizationController` 拒绝 `PLATFORM`/`DISTRIBUTOR` 通道，管理员权限码对齐 `iam:user:write` / `iam:user:read`）。
4. 补充基础单元测试验证 5 域按权限裁剪、OAuth Store 读写与跨租户/非租户通道拦截。

## 禁止改动范围

- 严禁修改 `dms-agent/.../security/**`、`audit/**`、`api/**`、`tool/**`、`dms-assistant/**` 或业务模块。

## 基础范围自检与交付标准

- 运行 `mvn -B -ntp -pl dms-agent test` 全部通过。
- 确认 0 `${...}` 插值、默认 `JdbcClient` 存储被宿主 Store Bean 覆盖。
- 在分支 `ai/t12-agent-oauth-store` 提交改动并填写下方「已完成记录」。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新改动，提交已完成文件并将已完成清单与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Completed
- 已完成改动：
  - `dms-agent/src/main/java/com/ld/dms/agent/store/`：新增 `OAuthClientEntity`、`OAuthClientMapper`、`DmsOAuthClientStore`（对应 `agt_oauth_client`，MyBatis-Plus `@Select` 显式校验 `tenant_id IS NULL OR tenant_id = #{tenantId}`，无租户上下文时仅匹配全局客户端）；新增 `OAuthGrantEntity`、`OAuthGrantMapper`、`DmsOAuthGrantStore`（对应 `agt_oauth_grant`，全部 SQL 100% `#{}` 参数化；支持本人 `listByOwner`/`revokeByOwner`、租户管理员 `listByTenant`/`revokeByTenant`、`findById`/`rotateRefreshToken`/`markRevoked`/`touchLastUsed`/`findByRefreshTokenHash`，并按租户上下文 `runInTenant`/`runIgnoreTenant` 执行）。
  - `dms-agent/src/main/java/com/ld/dms/agent/scope/`：新增 `DmsAgentDomains`（5 个只读域 `distributor`/`order`/`commission`/`settlement`/`system` 与 `TenantPermission` 权限映射、中文标签与管理权限码 `iam:user:write`/`iam:user:read`）、`DmsResourceScopeCatalogProvider`（按当前租户运营账号权限动态裁剪可勾选域，拒绝非 `TENANT` 通道）、`DmsWorkspaceMetaProvider`（经 `TenantQueryFacade` 返回真实租户名称）。
  - `dms-agent/src/main/java/com/ld/dms/agent/config/`：新增 `DmsAgentOAuthConfig`（注册宿主 Store/Scope/Meta Bean 覆盖 kit 默认 `JdbcClient`/`InMemory` 存储，并将 `cxl.ai.oauth.admin-authority` 对齐为 `iam:user:write`），以及覆盖 kit 控制器的 `DmsAgentGrantController`（仅 `TENANT` 通道；本人或具备 `iam:user:read`/`iam:user:write` 的租户管理员查询/撤销本租户授权）、`DmsOAuthAuthorizationController`（`consent-context` 与 `authorize/decision` 拒绝 `PLATFORM`/`DISTRIBUTOR` 通道）。
  - `dms-agent/src/test/java/com/ld/dms/agent/`：新增 9 个测试类（域权限裁剪、非租户通道拒绝、租户名称、OAuth Client/Grant Store 读写与跨租户隔离、Mapper SQL 参数化守卫、授权控制器管理员视角与通道拦截、Spring 上下文覆盖 kit 默认 Store/Controller）。
- 验证命令与结果：
  - `mvn -B -ntp -DskipTests install -pl dms-common,dms-tenant-iam,dms-distributor,dms-order,dms-commission,dms-settlement,dms-integration,dms-assistant -am` → BUILD SUCCESS（将兄弟模块快照安装到本机 `~/.m2`，使 `-pl dms-agent` 可独立解析）。
  - `mvn -B -ntp -pl dms-agent test` → `Tests run: 36, Failures: 0, Errors: 0, Skipped: 0`，BUILD SUCCESS。
  - `rg -n '\$\{' dms-agent/src` → 主代码仅注释提及 `JdbcClient`，测试仅 SQL 守卫断言字符串；Mapper 注解 0 `${...}` 插值（由 `OAuthMapperSqlGuardTest` 反射断言）。
  - `DmsAgentOAuthStoreOverrideTest` 在 Spring 上下文（含 `AgentOAuthAutoConfiguration` + 模拟 `JdbcClient`）中断言 `OAuthClientStore`/`OAuthGrantStore`/`ResourceScopeCatalogProvider`/`WorkspaceMetaProvider`/`AgentGrantController`/`OAuthAuthorizationController` 均解析为宿主 Bean。
- 剩余未完成项：真实 MySQL 集成测试未在本任务运行（Mapper 持久化由 T21/T22 门禁覆盖）；`dms-app` 的 `@MapperScan` 覆盖 `com.ld.dms.agent.store` 留待 T19 装配；未修改 `dms-agent/.../security/**`、`audit/**`、`api/**`、`tool/**`、`dms-assistant/**` 或业务模块。
