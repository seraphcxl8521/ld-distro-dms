# T19：`dms-app` 最终装配与架构守卫扩展

## 任务元数据

- **任务编号**：T19（主工作树串行收口层）
- **前置依赖**：T01–T18 全部合入主分支
- **关联 Issue**：Issue #24
- **预估完成时长**：5 分钟
- **难度评分**：3 / 4
- **委派智能体**：`claude`
- **工作树**：不开新工作树（主工作树 `/Volumes/Data_Mac/Workspace/orca/workspaces/ld-distro-dms/接入AI-copilot`）
- **分支**：`seraphcxl8521/接入AI-copilot`
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-integration.md](../2026-12-30-cxl-ai-copilot-kit-integration.md)

## 目标与参考

在 `T01`–`T18` 全部合流并清理所有临时工作树后，完成 `dms-app` 的最终装配（包扫描、Mapper 扫描、操作日志查询接口放行 `channel = agent` 筛选、清理过期助手会话定时任务如有），并扩展 `SourceArchitectureGuardTest` 固化 10 模块新边界红线。

参考：`dms-app/src/main/java/com/ld/dms/app/DmsApplication.java`、`dms-app/src/test/java/com/ld/dms/app/arch/SourceArchitectureGuardTest.java`。

## 精准改动清单

1. 核验 `git worktree list` 仅保留主工作树与主仓、所有 `ai/*` 临时分支已删除。
2. 检查并补齐 `dms-app` 装配：
   - 确认 `@MapperScan` / 组件扫描覆盖 `com.ld.dms.assistant` 与 `com.ld.dms.agent`；
   - 确认 `AuditLogQueryService` / `TenantAuditLogController` 允许按 `channel = "agent"` 筛选查询；
   - 确认 `IamWebMvcConfig` 不误拦截 `/api/assistant/**`、`/api/agent/**`、`/oauth/**`、`/.well-known/**`、`/mcp`（由 kit 控制器与宿主 `PrincipalResolver`/`AgentTokenAuthenticator` 各自执行严格鉴权），且 CORS 白名单策略不破坏生产安全基线；
   - 若知识包产物尚未生成，运行 `make build-knowledge` 验证知识包可正常编译加载。
3. 扩展 `SourceArchitectureGuardTest.java`：
   - 断言 `dms-common` 与 6 个业务模块零 `com.cxl.ai` import 且不反向依赖 `com.ld.dms.assistant` / `com.ld.dms.agent`；
   - 断言 `dms-assistant` 不引用业务域（`distributor`/`order`/`commission`/`settlement`/`integration`）与 `dms-agent`；
   - 断言 `dms-agent` 不引用业务模块 `infrastructure` 或 `*Mapper`；
   - 将 `dms-assistant`、`dms-agent` 纳入 `${...}` 非参数化 SQL 与 `@Scheduled` 集中声明静态守卫扫描范围。

## 禁止改动范围

- 严禁修改 `docs/QUALITY_SCORE.md` 或归档计划文件（留给 `T23`）。

## 基础范围自检与交付标准

- 运行 `mvn -B -ntp -pl dms-app -Dtest=SourceArchitectureGuardTest,SchemaGateTest test` 全部通过。
- 在主分支提交并填写下方「已完成记录」。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新改动，提交已完成文件并将已完成清单与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Done
- 已完成改动：
  - `dms-app/src/main/java/com/ld/dms/app/DmsApplication.java`：`@MapperScan` 补齐 `com.ld.dms.assistant.store`、`com.ld.dms.agent.store`（与既有 `com.ld.dms.*.infrastructure.mapper` 并行），组件扫描 `scanBasePackages = "com.ld.dms"` 已覆盖两个适配模块。
  - 核验确认（无需改动）：`AuditLogQueryService` / `TenantAuditLogController` 对 `channel` 仅做非空 `eq` 过滤，无白名单限制，`channel = "agent"` 可正常筛选；`IamWebMvcConfig` 的 `CHANNEL_PATTERNS` 仅匹配 `/api/platform/**`、`/api/tenant/**`、`/api/distributor/**`，不拦截 `/api/assistant/**`、`/api/agent/**`、`/oauth/**`、`/.well-known/**`、`/mcp`；CORS 仍为 `CorsProperties` 显式白名单（生产缺省为空则拒绝全部来源，默认仅本地开发来源，不允许携带凭证）且映射仅 `/api/**`；过期助手会话清理由 Kit `AiAssistantAutoConfiguration` 的 `@Scheduled` 承担，宿主无重复定时任务。
  - 工作树/分支核验：`git worktree list` 仅主仓 `main` 与当前工作树；`git branch -a` 无 `ai/*` 临时分支（仅当前分支与远端同名分支）。
  - `dms-app/src/test/java/com/ld/dms/app/arch/SourceArchitectureGuardTest.java`：
    - 扫描范围新增 `dms-assistant`、`dms-agent`（纳入 `${...}` 非参数化 SQL、原生 SQL 拼接与 `@Scheduled` 集中声明守卫）；
    - 新增 `commonAndBusinessModulesDoNotReferenceAiKitOrAdapterModules`：`dms-common` 与 6 个业务模块零 `com.cxl.ai` import 且不依赖 `com.ld.dms.assistant` / `com.ld.dms.agent`；
    - 新增 `assistantModuleDoesNotReferenceBusinessDomainsOrAgent`：`dms-assistant` 不引用 `distributor`/`order`/`commission`/`settlement`/`integration` 业务域及 `dms-agent`；
    - 新增 `agentModuleDoesNotReferenceBusinessInfrastructureOrMappers`：`dms-agent` 不引用业务模块 `infrastructure` 或 `*Mapper`。
- 验证命令与结果：
  - `mvn -B -ntp -pl dms-app -Dtest=SourceArchitectureGuardTest,SchemaGateTest test` → `BUILD SUCCESS`；`Tests run: 17, Failures: 0, Errors: 0, Skipped: 0`（`SourceArchitectureGuardTest` 7 + `SchemaGateTest` 10）。
  - `mvn -B -ntp -pl dms-app -Dtest=AuditLogQueryServiceTest,IamWebMvcConfigTest test` → `BUILD SUCCESS`；`Tests run: 10, Failures: 0, Errors: 0, Skipped: 0`。
  - `make build-knowledge` → 成功：`chunks=98 helpDocs=7 specDocs=1 routes=23 glossary=33 unsupported=0 guards=0`，产物与仓库内一致无差异（`git status` 仅显示本次两个源码/测试文件改动）。
  - `git worktree list` → 仅 `/.../ld-distro-dms`（`main`）与当前 `接入AI-copilot` 工作树；`git branch -a` → 无 `ai/*` 分支。
- 剩余未完成项：无。
