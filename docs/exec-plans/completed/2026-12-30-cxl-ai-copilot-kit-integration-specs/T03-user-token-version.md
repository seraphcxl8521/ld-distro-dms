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

- 状态：Completed
- 已完成改动：
  - `UserEntity` 新增 `tokenVersion`（对应 `tnt_user.token_version`），创建租户账号与租户初始管理员时显式置 `1`；`TenantEntitiesMappingTest` 同步列映射断言。
  - `UserMapper` 新增参数化 `@Update`：`incrementTokenVersion(tenantId, id)` 与 `incrementTenantTokenVersions(tenantId)`（仅 `account_type='TENANT'` 且未软删）。
  - `TenantAuthService.changePassword` 自增当前用户 `token_version`；`TenantUserService` 在停用账号（`DISABLED`）、重置密码、软删除时自增目标用户 `token_version`（启用不自增）；`PlatformTenantService` 在重置租户管理员密码、停用租户（`SUSPENDED`）、强制踢出全员时自增对应租户运营账号 `token_version`。
  - `TenantQueryFacade` 新增 `findTenantSummary(long)` 与 `findTenantUserSecurity(long, long)`，新增 `TenantSummaryView` 与 `TenantUserSecuritySnapshot`（权限集合复用 `StpInterfaceImpl` 实时 RBAC 计算结果）；保留单参构造以兼容 `dms-app` 既有回归测试装配。
  - 补充/更新单元测试：`TenantQueryFacadeImplTest`、`TenantAuthServiceTest`、`TenantUserServiceTest`、`PlatformTenantServiceTest`、`TenantEntitiesMappingTest`。
- 验证命令与结果：
  - `mvn -B -ntp -pl dms-tenant-iam test` → BUILD SUCCESS，Tests run: 152, Failures: 0, Errors: 0, Skipped: 0（首次执行因本地 `~/.m2` 中 `dms-common-0.1.0-SNAPSHOT.jar` 为 22 字节空包失败，执行 `mvn -B -ntp -pl dms-common install -DskipTests` 修复本地仓库后通过）。
  - `mvn -B -ntp -pl dms-app -am test-compile -DskipTests` → BUILD SUCCESS（全部 8 模块编译通过，未改动 `dms-app/`）。
  - 静态自检：`grep -rn "com\.cxl" dms-tenant-iam` 无命中（零 `com.cxl.ai` 依赖）；`grep -rn '\${' dms-tenant-iam --include='*.java' --include='*.xml'` 仅命中既有 `PlatformBootstrapRunner` 的 Spring `@Value` 配置占位符，SQL 无 `${...}` 插值。
- 剩余未完成项：无（`V1__init_schema.sql` 的 `token_version` 列由 T01 负责；本次未修改 `V1__init_schema.sql`、根 `pom.xml`、`dms-app/` 与其他 `docs/` 文档）。
