# B6：合流 `B1`–`B5`、清理临时工作树与核心回归单测

## 任务元数据

- **任务编号**：B6（主工作树串行收口层）
- **前置依赖**：B1、B2、B3、B4、B5 全部完成
- **关联 Issue / PR**：Issue #24 / Draft PR #25
- **预估完成时长**：6 分钟
- **难度评分**：3 / 4
- **委派智能体**：`claude`
- **工作树**：不开新工作树（主工作树 `/Volumes/Data_Mac/Workspace/orca/workspaces/ld-distro-dms/接入AI-copilot`）
- **分支**：`seraphcxl8521/接入AI-copilot`
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-acceptance-bugfix.md](../2026-12-30-cxl-ai-copilot-kit-acceptance-bugfix.md)

## 目标与根因

验收阶段 `AssistantSecurityAndOfflineTest` 与 `AgentMcpOAuthSecurityTest` 仅在 standalone MockMvc 中单独注册了 kit 的 `AssistantExceptionHandler` / `AgentGatewayExceptionHandler`，未能复现真实运行期与宿主 `GlobalExceptionHandler` 双 Advice 共存时的 **D1** 缺陷。本任务合流 `B1`–`B5` 后补齐双 Advice 共存回归、**D2** 平台受众隔离与 **GrantView** 19 位字符串 ID 断言。

参考：`dms-app/src/test/java/com/ld/dms/app/ai/AssistantSecurityAndOfflineTest.java`、`dms-app/src/test/java/com/ld/dms/app/ai/AgentMcpOAuthSecurityTest.java`。

## 精准改动清单

1. 在主工作树依次 `--no-ff` 合流 `fix/ai-b1-exception-handler`、`fix/ai-b2-grant-id-json`、`fix/ai-b3-web-grants-fix`、`fix/ai-b4-platform-audience`、`fix/ai-b5-facade-pagination`，核验无冲突并删除 5 个临时工作树（`../ld-distro-dms-bug-b1`～`b5`）与对应临时分支，确认 `git worktree list` 仅保留主仓与主工作树。
2. 修改 `dms-app/src/test/java/com/ld/dms/app/ai/AssistantSecurityAndOfflineTest.java`：
   - 将 `GlobalExceptionHandler` 与 kit `AssistantExceptionHandler` **共同注册**进 MockMvc（复现真实运行期双 Advice 竞争）；
   - 补充/强化断言：匿名/分销商 Token/不存在会话/非法参数返回 400/401/403/404（非 500），且 `POST /api/assistant/chat/stream` 在 `Accept: text/event-stream` 下抛 `AiException` 仍返回非空 `application/json` 错误体；
   - 补充 **D2** 回归断言：平台端提问租户问题时，0 `/tenant/*` 路由、0 `TENANT` 受众文档块。
3. 修改 `dms-app/src/test/java/com/ld/dms/app/ai/AgentMcpOAuthSecurityTest.java`：
   - 将 `GlobalExceptionHandler` 与 kit `AgentGatewayExceptionHandler` **共同注册**进 MockMvc；
   - 补充/强化断言：Agent 限流返回 `429` + `Retry-After`（非 500）、越权/参数错误/错误 `grantId` 返回 403/400/404（非 500）；
   - 补充 **GrantView** 19 位雪花 `id`（`> Number.MAX_SAFE_INTEGER`）在响应 JSON 中为字符串而非数字字面量的断言（按 `B2` 注册的 `Jackson2ObjectMapperBuilderCustomizer` / `GrantViewIdStringMixin` 验证）。

## 禁止改动范围

- 严禁修改 `docs/QUALITY_SCORE.md` 或移动计划文件（由 `B7` 负责）。
- 仅在发现真实接线问题时做最小必要修复并记录原因。

## 基础范围自检与交付标准

- 运行 `mvn -B -ntp -pl dms-app -Dtest=AssistantSecurityAndOfflineTest,AgentMcpOAuthSecurityTest,GlobalExceptionHandlerTest test` 全部通过。
- 在主分支提交并填写下方「已完成记录」。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新改动，提交已完成文件并将已完成清单与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Pending
- 已完成改动：
- 验证命令与结果：
- 剩余未完成项：
