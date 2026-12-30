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

- 状态：Pending
- 已完成改动：
- 验证命令与结果：
- 剩余未完成项：
