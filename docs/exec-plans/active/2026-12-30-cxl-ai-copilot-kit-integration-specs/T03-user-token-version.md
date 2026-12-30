# T03：`tnt_user.token_version` 领域模型与自增联动

## 任务元数据

- **任务编号**：T03（DAG 零依赖基础层，优先级 P0）
- **前置依赖**：无
- **关联 Issue**：Issue #24
- **预估完成时长**：6 分钟
- **难度评分**：3 / 4
- **委派智能体**：`claude`
- **工作树**：新开独立工作树 `../ld-distro-dms-ai-t03`
- **分支**：`ai/t03-token-version`（基于主分支最新 `HEAD` 切出）
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-integration.md](../2026-12-30-cxl-ai-copilot-kit-integration.md)

## 目标与参考

在 `dms-tenant-iam` 为 `UserEntity` 补齐 `tokenVersion` 字段、在关键账号安全动作中自增 `token_version`，并通过 `TenantQueryFacade` 暴露租户摘要与租户运营账号实时安全快照（活跃性、`tokenVersion`、RBAC 权限集合），为外部 Agent JWT 秒级熔断与双通道身份解析提供数据源。

## 精准改动清单

1. 修改 `dms-tenant-iam/.../domain/UserEntity.java`：新增 `private Integer tokenVersion;`（创建默认 `1`），核对对应 Mapper/XML 读写字段。
2. 在以下安全动作中自增 `token_version`（100% 参数化 SQL，严禁 `${...}`）：
   - `TenantAuthService`：修改密码时自增当前用户 `token_version`；
   - `TenantUserService`：停用账号、重置密码、软删除/强制下线时自增目标用户 `token_version`；
   - `PlatformTenantService`：重置租户管理员密码、停用租户、强制踢出全员时自增对应租户运营账号 `token_version`。
3. 扩展 `dms-tenant-iam/.../api/TenantQueryFacade.java` 及其实现：
   - `Optional<TenantSummaryView> findTenantSummary(long tenantId)`（`tenantId`、`tenantCode`、`tenantName`、`active`）；
   - `Optional<TenantUserSecuritySnapshot> findTenantUserSecurity(long tenantId, long userId)`（`userId`、`username`、`active`、`tokenVersion`、`Set<String> permissionCodes`）。
4. 补充基础单元测试验证上述动作自增 `token_version` 与只读快照返回准确。

## 禁止改动范围

- 严禁修改 `V1__init_schema.sql`、根 `pom.xml`、`dms-app/`（避免与 T01/T02 冲突）或 `docs/`。

## 基础范围自检与交付标准

- 运行 `mvn -B -ntp -pl dms-tenant-iam test` 全部通过。
- 确认 `dms-tenant-iam` 零 `com.cxl.ai` 依赖、0 `${...}` 插值。
- 在分支 `ai/t03-token-version` 提交改动并填写下方「已完成记录」。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新改动，提交已完成文件并将已完成清单与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Pending
- 已完成改动：
- 验证命令与结果：
- 剩余未完成项：
