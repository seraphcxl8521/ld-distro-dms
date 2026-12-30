# T11：`dms-assistant` 共用 SPI 与多通道身份适配

## 任务元数据

- **任务编号**：T11（DAG 依赖展开层，优先级 P1）
- **前置依赖**：T02、T03
- **关联 Issue**：Issue #24
- **预估完成时长**：6 分钟
- **难度评分**：3 / 4
- **委派智能体**：`claude`
- **工作树**：新开独立工作树 `../ld-distro-dms-ai-t11`
- **分支**：`ai/t11-assistant-spi`（基于主分支最新 `HEAD` 切出）
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-integration.md](../2026-12-30-cxl-ai-copilot-kit-integration.md)

## 目标与参考

实现归属 `dms-assistant` 的宿主共用 SPI（供 `dms-assistant` 与 `dms-agent` 共同复用）：双通道 `PrincipalResolver`（精确识别 `TENANT` 与 `PLATFORM`、拒绝 `DISTRIBUTOR`、绝不信任 `X-Tenant-Id`）、Redisson 限流器与短态存储、雪花 `IdGenerator`、DMS 专属提示词与推荐问题配置。

参考：`../cxl-ai-copilot-kit/java/ai-runtime-satoken/`、`../ld-car-dealership-erp/backend/erp-assistant/src/main/java/com/ld/cardealer/assistant/spi/`。

## 精准改动清单

1. 在 `dms-assistant/src/main/java/com/ld/dms/assistant/spi/` 新增：
   - `DmsPrincipalResolver implements PrincipalResolver`：
     - 优先检查 `IamStpKit.TENANT.isLogin()`：从 Token-Session 读取 `tenantId`（绝不读取请求头 `X-Tenant-Id`），调用 `TenantQueryFacade` 实时校验租户与用户 `ACTIVE`，加载当前 RBAC `permissionCodes`，返回 `PrincipalContext(tenantId, userId, "TENANT", permissions, Map.of(), false, HUMAN)`；
     - 其次检查 `IamStpKit.PLATFORM.isLogin()`：返回 `PrincipalContext("0", adminId, "PLATFORM", Set.of("PLATFORM_ADMIN"), Map.of(), true, HUMAN)`；
     - `IamStpKit.DISTRIBUTOR` 或未登录一律返回 `Optional.empty()`（拒绝访问）；
   - `DmsIdGenerator implements IdGenerator`（复用 DMS 雪花 ID 生成器）；
   - `DmsAiRateLimiter` / `DmsEphemeralStateStore`（基于 `ai-runtime-satoken` 的 `RedissonRateLimiter` / `RedissonEphemeralStateStore`，在无 `RedissonClient` 的单测环境优雅回退内存实现）。
2. 在 `dms-assistant/src/main/java/com/ld/dms/assistant/prompt/` 与 `config/` 新增：
   - `DmsPromptTemplateProvider`（注入 DMS 领域术语规范与安全边界提示）与 `DmsSuggestionProvider`（按 `TENANT`/`PLATFORM` 与当前路由提供高频业务推荐问题）；
   - `DmsAssistantConfig`（装配上述 Bean，确认异步流式执行期正确恢复并清理 `TenantContext`，锁定 L0 边界）。
3. 补充基础单元测试验证：租户通道、平台通道、分销商被拒、租户停用被拒、伪造 `X-Tenant-Id` 无效。

## 禁止改动范围

- 严禁修改 `dms-assistant/.../store/**`、`dms-agent/**` 或任何业务模块。

## 基础范围自检与交付标准

- 运行 `mvn -B -ntp -pl dms-assistant test` 全部通过。
- 在分支 `ai/t11-assistant-spi` 提交改动并填写下方「已完成记录」。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新改动，提交已完成文件并将已完成清单与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Completed
- 已完成改动：
  - `dms-assistant/src/main/java/com/ld/dms/assistant/spi/`：
    - `DmsPrincipalResolver implements PrincipalResolver`：优先 `IamStpKit.TENANT.isLogin()`，从 Token-Session 读 `tenantId`（不读取请求头 `X-Tenant-Id`），经 `TenantQueryFacade.isTenantActive` 与 `findTenantUserSecurity` 实时校验租户及账号 `ACTIVE` 并加载 RBAC `permissionCodes`，返回 `PrincipalContext(tenantId, userId, "TENANT", permissions, Map.of(), false, HUMAN)`；其次 `IamStpKit.PLATFORM.isLogin()` 返回 `PrincipalContext("0", adminId, "PLATFORM", Set.of("PLATFORM_ADMIN"), Map.of(), true, HUMAN)`；`DISTRIBUTOR` 与未登录一律 `Optional.empty()`。
    - `DmsIdGenerator implements IdGenerator`（复用 MyBatis-Plus `IdWorker.getId()` 雪花主键）。
    - `DmsAiRateLimiter` / `DmsEphemeralStateStore`：有 `RedissonClient` 时委托 `ai-runtime-satoken` 的 `RedissonRateLimiter` / `RedissonEphemeralStateStore`，无 `RedissonClient`（单测/离线）时回退 `InMemoryRateLimiter` / `InMemoryEphemeralStateStore`。
  - `dms-assistant/src/main/java/com/ld/dms/assistant/prompt/`：`DmsPromptTemplateProvider`（DMS 领域标准术语、禁用字段/表名/SQL/API 路径、L0 只读与 TENANT/PLATFORM 身份隔离提示）与 `DmsSuggestionProvider`（按 TENANT/PLATFORM 受众与当前路由返回高频业务推荐问题，最多 5 条）。
  - `dms-assistant/src/main/java/com/ld/dms/assistant/config/`：`DmsAssistantConfig`（以 `@ConditionalOnMissingBean` 装配上述 SPI、提示词与推荐问题 Bean，配置 `assistantChatService` 时强制 `assistant-tools: []` 锁定 L0 边界）；`DmsAssistantChatService`（继承 kit `AssistantChatService`，在 SSE 异步工作线程按 `PrincipalContext` 绑定 `TenantContext`（PLATFORM 为 `0`，TENANT 为正租户 ID）并在 `finally` 无条件清理）。
  - `dms-assistant/pom.xml`：新增 `org.redisson:redisson`（`${redisson.version}`）编译依赖以引用 `RedissonClient`（`ai-runtime-satoken` 将其声明为 optional）。
  - 单元测试（`dms-assistant/src/test/java/com/ld/dms/assistant/`）：`DmsPrincipalResolverTest`（租户通道、平台通道、分销商被拒、匿名被拒、租户停用被拒、停用账号被拒、伪造 `X-Tenant-Id` 无效）、`DmsAiRateLimiterAndStateStoreTest`、`DmsIdGeneratorTest`、`DmsPromptAndSuggestionTest`、`DmsAssistantConfigTest`（SPI 类型装配与 L0 工具锁）、`DmsAssistantChatServiceTest`（TENANT/PLATFORM 异步流式工作线程 TenantContext 绑定）。
- 验证命令与结果：
  - `mvn -B -ntp -pl dms-assistant test` → `Tests run: 16, Failures: 0, Errors: 0, Skipped: 0`，`BUILD SUCCESS`（6 个测试类全部通过）。
  - `mvn -B -ntp -pl dms-app -am test-compile -DskipTests` → `BUILD SUCCESS`（11/11 模块编译通过）。
  - `mvn -B -ntp -pl dms-assistant dependency:tree` → 内部模块仅 `dms-common`、`dms-tenant-iam`，无业务域模块与 `dms-agent`；`rg '\$\{' dms-assistant/src` 无命中；无 `@Scheduled`。
- 剩余未完成项：无（未修改 `dms-assistant/.../store/**`、`dms-agent/**` 与任何业务模块；`DmsAssistantConfig` 仅声明共用 SPI/提示词/聊天服务 Bean，Store Bean 由 T10 负责并在 `dms-app` 统一装配）。
