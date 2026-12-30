# T13：`dms-agent` 秒级熔断认证、审计落库与薄 REST

## 任务元数据

- **任务编号**：T13（DAG 依赖展开层，优先级 P1）
- **前置依赖**：T02、T03
- **关联 Issue**：Issue #24
- **预估完成时长**：6 分钟
- **难度评分**：3 / 4
- **委派智能体**：`claude`
- **工作树**：新开独立工作树 `../ld-distro-dms-ai-t13`
- **分支**：`ai/t13-agent-auth-audit`（基于主分支最新 `HEAD` 切出）
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-integration.md](../2026-12-30-cxl-ai-copilot-kit-integration.md)

## 目标与参考

实现 `dms-agent` 核心安全闭环：自定义秒级熔断 `AgentTokenAuthenticator`（实时校验租户/用户状态、`token_version`、授权记录与最新 RBAC 权限并绑定 `TenantContext`）、桥接 `cmn_audit_log` 的 `AiAuditSink`（`channel='agent'`），以及复用同一执行引擎的薄 REST 工具入口 `/api/agent/tools`。

参考：`../cxl-ai-copilot-kit/java/agent-oauth-spring-boot-starter/.../DefaultAgentTokenAuthenticator.java`、`../ld-car-dealership-erp/backend/erp-agent/src/main/java/com/ld/cardealer/agent/gateway/`。

## 精准改动清单

1. 在 `dms-agent/src/main/java/com/ld/dms/agent/security/` 新增 `DmsAgentTokenAuthenticator implements AgentTokenAuthenticator`：
   - 校验 JWT 签名、过期、`act="AGENT"`、`dms:l1:read` Scope；
   - 校验 `OAuthGrantStore` 中对应授权 `ACTIVE`、未撤销、未过期；
   - 调用 `TenantQueryFacade` 实时校验租户 `ACTIVE`、用户 `ACTIVE` 且 `user.tokenVersion == claims.tv`（若 JWT 缺失或版本不一致立即拒绝）；
   - 实时加载用户当前 RBAC 权限注入 `PrincipalContext`（带 `resourceScopes.domains`、`actorType=AGENT`）。
   - 同时配合工具执行拦截或封装，确保每次工具执行都在 `TenantContext.runInTenant(tenantId, ...)` 内运行且无条件清理。
2. 在 `dms-agent/src/main/java/com/ld/dms/agent/audit/` 新增 `DmsAiAuditSink implements AiAuditSink`：
   - 通过 `SecurityAuditLogger.log(...)` 写入 `cmn_audit_log`：`channel = "agent"`、`tenantId`、`operatorId`、`action`（如 `AGENT_TOOL_<NAME>` / `AGENT_GRANT_REVOKED`）、`result`（`SUCCESS`/`FAIL`）、脱敏 `detail`（严禁含 PII/Token/密钥）并在元数据中保留 `clientId`/`grantId`/`latencyMs`。
3. 在 `dms-agent/src/main/java/com/ld/dms/agent/api/` 新增 `DmsAgentToolRestController`：
   - `GET /api/agent/tools`（返回当前认证 Agent 可见工具列表）；
   - `POST /api/agent/tools/{name}`（经 `DmsAgentTokenAuthenticator` + `AgentToolExecutionService` 执行并返回脱敏结果）。
4. 补充基础单元测试覆盖：正常鉴权、租户停用熔断、改密/停用 `token_version` 不匹配熔断、撤权熔断、权限实时裁剪与审计落库。

## 禁止改动范围

- 严禁修改 `dms-agent/.../store/**`、`scope/**`、`tool/**`、`dms-assistant/**` 或业务模块。

## 基础范围自检与交付标准

- 运行 `mvn -B -ntp -pl dms-agent test` 全部通过。
- 在分支 `ai/t13-agent-auth-audit` 提交改动并填写下方「已完成记录」。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新改动，提交已完成文件并将已完成清单与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Completed
- 已完成改动：
  - `dms-agent/.../security/DmsAgentTokenAuthenticator.java`：实现 `AgentTokenAuthenticator`，依次校验 JWT 签名/过期/`act="AGENT"`/`dms:l1:read` Scope/`aud=TENANT`、授权 ACTIVE 且未撤销未过期、租户 `ACTIVE`、用户 `ACTIVE` 且 `tokenVersion == claims.tv`（JWT 缺失 `tv` 立即拒绝），实时注入用户当前 RBAC 权限与 `resourceScopes.domains`（`actorType=AGENT`），校验查询全程在 `TenantContext.runInTenant` 内并自动清理。
  - `dms-agent/.../security/DmsAgentJwtTokenCodec.java`：扩展 kit `AgentJwtTokenCodec` 签发时附带 `tv=tnt_user.token_version`，并提供已验签载荷的 `tv` 读取（供秒级熔断比对）。
  - `dms-agent/.../security/DmsAgentToolExecutionService.java`：覆写 kit 执行服务，`listVisibleTools`/`invoke` 统一包裹在 `TenantContext.runInTenant(tenantId, ...)` 内、无条件恢复/清理，并将 `BusinessException` 转为 `AiException`。
  - `dms-agent/.../audit/DmsAiAuditSink.java`：实现 `AiAuditSink`，经 `SecurityAuditLogger.log(...)` 写入 `channel="agent"` 审计事件（`tenantId`/`operatorId`/`action`/`result`），`detail` 仅保留脱敏后的 `clientId`/`grantId`/`latencyMs`/`args`。
  - `dms-agent/.../api/DmsAgentToolRestController.java`：新增 `GET /api/agent/tools` 与 `POST /api/agent/tools/{name}`，复用 `AgentTokenAuthenticator` 与 `AgentToolExecutionService`，未认证返回 401 + `WWW-Authenticate` 资源元数据。
  - 单元测试 4 个（18 用例）：`DmsAgentTokenAuthenticatorTest`（正常鉴权、租户停用、用户停用、`token_version` 不一致、缺失 `tv`、撤权、缺 Scope、非租户通道、权限实时裁剪、TenantContext 清理）、`DmsAiAuditSinkTest`（审计落库字段与 PII 脱敏）、`DmsAgentToolExecutionServiceTest`（执行期租户绑定与异常清理）、`DmsAgentToolRestControllerTest`（列表/调用/401）。
- 验证命令与结果：
  - `mvn -B -ntp -pl dms-agent test` → BUILD SUCCESS，Tests run: 18, Failures: 0, Errors: 0, Skipped: 0。
  - `grep -rn '\${' dms-agent/src` → 0 命中。
  - `grep -rn '{{' dms-agent/src` → 0 命中。
- 剩余未完成项：无（未修改 `store/**`、`scope/**`、`tool/**`、`dms-assistant/**` 或业务模块；`DmsAgentJwtTokenCodec` 的 Spring Bean 覆盖与 `dms-app` 装配留给 T12/T19 验证）。
