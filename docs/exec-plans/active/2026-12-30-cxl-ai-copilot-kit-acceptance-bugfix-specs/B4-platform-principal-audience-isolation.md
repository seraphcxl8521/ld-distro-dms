# B4：修复平台端 `superScope=true` 绕过 `audience` 过滤

## 任务元数据

- **任务编号**：B4（并行修复层，优先级 P1）
- **前置依赖**：无
- **对应缺陷**：Medium D2 / D-A8-01（平台端回答混入 `TENANT` 受众文档与 `/tenant/*` 路由）
- **关联 Issue / PR**：Issue #24 / Draft PR #25
- **预估完成时长**：4 分钟
- **难度评分**：2 / 4
- **委派智能体**：`pi`
- **工作树**：新开独立工作树 `../ld-distro-dms-bug-b4`
- **分支**：`fix/ai-b4-platform-audience`（基于 `seraphcxl8521/接入AI-copilot` `4397ae1` 切出）
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-acceptance-bugfix.md](../2026-12-30-cxl-ai-copilot-kit-acceptance-bugfix.md)

## 目标与根因

`DmsPrincipalResolver.resolvePlatform()` 将平台超管 `PrincipalContext.superScope` 设为 `true`，导致 kit `KnowledgeSearchService.chunkVisible` / `routeVisible` 直接跳过 `audience` 过滤，向平台端返回 `TENANT` 受众文档以及 `/tenant/settlement/accounts`、`/tenant/system/users` 等租户路由卡片（点击跳 `/tenant/login`）。核查编译后知识包确认所有平台路由均已显式声明 `audience=["PLATFORM"]` + `authorities=["PLATFORM_ADMIN"]`，且 `DmsAssistantChatService.applyTenantContext` 已按 `AUDIENCE_PLATFORM` 绑定 `tenant_id = 0`，因此无需 `superScope=true`。

参考：`dms-assistant/src/main/java/com/ld/dms/assistant/spi/DmsPrincipalResolver.java`、`dms-assistant/src/test/java/com/ld/dms/assistant/spi/DmsPrincipalResolverTest.java`、`../cxl-ai-copilot-kit/java/ai-assistant-spring-boot-starter/src/main/java/com/cxl/ai/copilot/assistant/knowledge/KnowledgeSearchService.java`。

## 精准改动清单

1. 修改 `dms-assistant/src/main/java/com/ld/dms/assistant/spi/DmsPrincipalResolver.java`：
   - `resolvePlatform()` 返回的 `PrincipalContext` 中将 `superScope` 从 `true` 改为 `false`（保留 `tenantId="0"`、`audience="PLATFORM"`、`authorities=Set.of("PLATFORM_ADMIN")`）。
2. 修改 `dms-assistant/src/test/java/com/ld/dms/assistant/spi/DmsPrincipalResolverTest.java`：
   - 将平台端 `principal.superScope()` 断言更新为 `isFalse()`。
3. 在 `dms-assistant/src/test/` 核对并同步更新可能引用 `superScope=true` 的平台端测试夹具（如 `DmsPromptAndSuggestionTest`、`DmsAssistantChatServiceTest`），并补充 `KnowledgeSearchService` 双通道过滤单测：
   - 验证平台端 `PrincipalContext`（`superScope=false`, `audience="PLATFORM"`, `authorities=["PLATFORM_ADMIN"]`）调用 `permittedRoutes` 仅返回 `/platform/*`（0 `/tenant/*`）；
   - 验证以租户问题（如「清退分销商前需要满足哪些前置条件？」）检索知识包时，0 命中 `TENANT` 受众文档块。

## 禁止改动范围

- 严禁修改 `cxl-ai-copilot-kit` 源码、`dms-app/`、`dms-agent/`、`dms-distributor/`、`frontend-admin/` 或 `docs/`。

## 基础范围自检与交付标准

- 运行 `mvn -B -ntp -pl dms-assistant test` 全部通过。
- 在分支 `fix/ai-b4-platform-audience` 提交改动并填写下方「已完成记录」。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新改动，提交已完成文件并将已完成清单与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Pending
- 已完成改动：
- 验证命令与结果：
- 剩余未完成项：
