# 008 IAM 多通道身份认证、RBAC 权限模型与 Fail-Closed 租户上下文

- **状态**：Accepted
- **最近更新**：2026-12-27
- **关联文档**：[ARCHITECTURE.md](../../ARCHITECTURE.md)、[GLOSSARY.md](../../GLOSSARY.md)、[SECURITY.md](../SECURITY.md)、[002-saas-shared-db-tenant-isolation.md](002-saas-shared-db-tenant-isolation.md)、[006-api-contract-and-auth.md](006-api-contract-and-auth.md)

## 背景与问题

`dms-tenant-iam` 作为支撑层模块，承载 SaaS 租户生命周期、租户业务规则配置以及平台、租户、分销商三套人机通道的身份认证与授权。在进入编码前，需要一次性锁定以下难以逆转的结构性权衡：
1. **模块依赖方向**：分销商账号与状态归属 `dms-distributor`（`dst_distributor`），而多通道认证基础设施归属 `dms-tenant-iam`，若分销商登录逻辑直接放进 `dms-tenant-iam` 会引发循环依赖。
2. **多租户默认拒绝（Fail-Closed）**：若 `TenantContext` 未绑定时由拦截器静默兜底 `tenant_id = 0`，任何遗漏上下文恢复的异步任务或定时任务都会静默污染平台账号分区。
3. **实时风控与撤销**：账号禁用、改密、角色权限变更、分销商冻结/清退、租户停用均要求毫秒级生效，不能受限于无状态 JWT 过期窗口。
4. **权限模型演进与安全闭环**：需要兼顾自定义角色、防锁死保护、PII 加密/盲索引复用与安全审计留痕，同时避免一期引入过重的动态菜单树和独立审计表。

## 约束

- 严格遵守 [001-modular-monolith-and-module-boundaries.md](001-modular-monolith-and-module-boundaries.md) 的单向依赖与禁止跨模块访问表红线。
- 严格遵守 [SECURITY.md](../SECURITY.md) 的默认拒绝、四通道隔离、AEAD 加密、盲索引、生产 Fail-Fast 与日志脱敏要求。
- 保持 [V1__init_schema.sql](../../dms-app/src/main/resources/db/migration/V1__init_schema.sql) 既有 25 张核心表结构稳定，一期不新增独立权限表或审计日志表。

## 决策

### 1. 三套独立 Sa-Token 有状态会话体系与模块边界

- **纯 Redis 有状态随机 Token**：使用 `sa-token-redis-jackson` 维护三套完全隔离的 `StpLogic`（`StpPlatform`、`StpTenant`、`StpDistributor`），不采用无状态 JWT 承载权限或状态，确保踢下线、改权限与冻结即时生效。
- **会话有效期与并发策略**：
  - `platform` / `tenant`（PC 管理端）：`timeout = 24h`、`activeTimeout = 2h`（活跃自动续期）。
  - `distributor`（移动端）：`timeout = 7d`、`activeTimeout = 3d`。
  - 统一启用 `isConcurrent = true`、`isShare = false`（同账号允许多端独立 Token 并发登录），在禁用、改密、重置密码、冻结/清退时调用 `kickout(loginId)` 一次性清退全部设备。
- **分销商认证单向依赖边界**：
  - `dms-tenant-iam` 暴露 `DistributorAuthSessionFacade`（签发强绑定 `tenantId` 的分销商 Token、按 `distributorId` 立即踢下线）并负责 `/api/distributor/**` 的路由鉴权与 `TenantContext` 绑定。
  - 分销商凭证校验与登录接口归属 `dms-distributor`（由 `dms-app` 暴露），校验通过后调用 `DistributorAuthSessionFacade` 签发会话；冻结/清退时调用踢下线能力。全程保持 `dms-distributor -> dms-tenant-iam` 单向依赖。

### 2. Fail-Closed `TenantContext` 与受控作用域

- `MyBatisPlusConfig` 中的 `TenantLineHandler` 改为 **Fail-Closed**：访问非平台元表时，若 `TenantContext` 未绑定且未处于显式跳过作用域，直接抛出异常，严禁静默回退 `0L`。
- `TenantContext` 提供三类受控作用域（均在 `finally` 中严格恢复/清理原上下文）：
  - `runInTenant(long tenantId, ...)`：用于平台跨租户运维、Outbox 异步消费与定时任务恢复租户上下文；
  - `runAsPlatform(...)`：显式绑定 `tenant_id = 0`，用于平台超管登录与 `tnt_user(PLATFORM)` 管理；
  - `runIgnoreTenant(...)`：仅限平台超管跨租户查询白名单。
- HTTP 入口拦截器在鉴权通过后从 Token Session 写入 `TenantContext`（绝不信任请求头 `X-Tenant-Id`），并在请求结束的 `finally` 中清理。

### 3. 租户生命周期、原子开通与停用实时门禁

- **原子开通**：平台创建租户时在同一本地事务内原子初始化：`tnt_tenant`、`tnt_tenant_setting` 默认配置、预置角色（`TENANT_ADMIN` 及模板角色）以及首个租户管理员账号（`tnt_user` + `tnt_user_role`）。
- **不可变与生命周期**：`tenant_code` 创建后不可修改；一期平台端不提供租户删除 API，仅支持 `ACTIVE <-> SUSPENDED` 启停。
- **停用实时门禁**：鉴权与开放回调链路在解析 `tenant_id` 后校验租户状态（走 Redis 短缓存，状态变更时主动失效缓存）。租户为 `SUSPENDED` 时立即拒绝 `/api/tenant/**`、`/api/distributor/**` 与 `/api/open/**`（返回 `403`）并禁止新登录，恢复 `ACTIVE` 后可平滑恢复；同时为平台超管提供「强制踢出指定租户全员」运维接口。
- **首个平台超管引导**：通过幂等启动引导器 `PlatformBootstrapRunner` 在检测到不存在任何 `PLATFORM` 账号且配置了环境变量（`DMS_BOOTSTRAP_ADMIN_USERNAME` / `DMS_BOOTSTRAP_ADMIN_PASSWORD`）时创建一次，不将默认超管凭据写死在 Flyway 迁移中。
- **租户配置校验红线与 Facade**：`settlement_window_days` 校验范围 `[1, 90]`（默认 7）、`max_commission_depth` 限制 `[1, 3]`（默认 2）、`withdraw_min_amount >= 0`、`withdraw_fee_rate_bps` 限制 `[0, 5000]`、`withdraw_auto_approve_limit >= 0`。扩展 `TenantQueryFacade` 提供带短缓存的 `TenantSettingSnapshot` 与 `findByCode`。

### 4. 租户 RBAC 权限模型与防锁死约束

- **强类型权限点枚举**：后端在 `dms-tenant-iam` 的 `api` 包维护唯一权威的 `TenantPermission` 枚举（覆盖租户设置、账号角色、分销商治理、分润规则、订单、提现审批、明文 PII 查看 `pii:decrypt`、受控导出 `export:execute` 等），对外提供只读权限目录接口；`tnt_role.permission_codes_json` 仅允许写入该枚举集合内的权限码。
- **内置角色与自定义角色**：每个租户预置不可删除、不可降权的 `TENANT_ADMIN` 角色（以及 `OPERATOR`、`FINANCE` 模板角色），支持租户管理员创建/编辑/软删自定义角色并分配给 `tnt_user`；角色权限变更后立即失效对应用户的权限缓存。
- **防锁死保护与软删语义**：禁止操作人禁用或删除自己；禁止禁用、删除或降权最后一个启用态 `PLATFORM` 账号与租户内最后一个启用态 `TENANT_ADMIN` 账号。软删除 `tnt_user` / `tnt_role` 时置 `delete_token = id` 与 `deleted_at = now()` 并立即踢出受影响账号。

### 5. 通用安全基础设施下沉 `dms-common` 与结构化审计

- **密码与防爆破**：使用轻量 `spring-security-crypto` 的 `BCrypt`（不引入 Spring Security Web 过滤器链）；基于 Redis 实现同账号连续登录失败 5 次锁定 15 分钟；禁用账号、修改密码、重置密码时立即踢下线。
- **PII 加密与盲索引下沉 `dms-common`**：统一提供 `PiiCryptoService`（AES-256-GCM 加解密 + 带盐 HMAC-SHA256 盲索引）与 `DataMasker`，供 IAM 及后续分销商、结算、集成模块复用。
- **结构化安全审计日志**：一期在 `dms-common` 提供 `SecurityAuditLogger`（独立 `SECURITY_AUDIT` JSON Logger，固定字段 `traceId, channel, tenantId, operatorId, action, targetType, targetId, result, clientIp`，严禁打印明文 PII），覆盖登录、租户启停、角色/权限变更、密码重置与明文 PII 查看。

## 备选方案

- **在 `dms-tenant-iam` 中直接实现分销商登录**：会导致 `dms-tenant-iam` 访问 `dst_distributor` 或反向依赖 `dms-distributor`，破坏模块化单体单向依赖边界，故放弃。
- **采用无状态 JWT 存储角色与权限**：在账号禁用、分销商冻结、权限回收与租户停用场景下存在生效延迟或需要额外黑名单，复杂度高于纯 Redis 有状态 Token，故放弃。
- **一期新增 `tnt_permission` 与 `tnt_audit_log` 两张表**：当前权限点与代码接口强绑定、后台尚未规划在线审计检索界面，强行建表会增加同步与维护成本，故一期采用强类型枚举与结构化审计日志。

## 影响

- **正向影响**：确立了全系统统一的鉴权、租户隔离、PII 加密、分页与全局异常处理范式，后续 5 个业务模块可直接复用。
- **代价**：`MyBatisPlusConfig` 改为 Fail-Closed 后，所有集成测试与定时任务必须显式绑定或声明 `TenantContext`；`V1__init_schema.sql` 中 `tnt_tenant_setting.settlement_window_days` 注释需同步更新并重跑 Schema 门禁。

## 验证方式

- 单元测试覆盖：`PiiCryptoService` 加解密与盲索引一致性、`TenantContext` Fail-Closed 与嵌套作用域恢复、防锁死规则（禁删自己与最后管理员）、登录失败 5 次锁定与解锁、配置边界校验。
- 集成测试覆盖：
  1. 租户 A Token 携带伪造 `X-Tenant-Id: B` 无法读写租户 B 的用户、角色或配置；
  2. 三通道严格隔离（`tenant` / `distributor` Token 访问 `/api/platform/**` 返回 `403`）；
  3. 租户置为 `SUSPENDED` 后已登录的租户与分销商 Token 立即返回 `403`，恢复 `ACTIVE` 后恢复访问；
  4. 租户账号被禁用、改密或重置密码后旧 Token 立即返回 `401`；
  5. `SourceArchitectureGuardTest` 与 `make verify` 全绿。
