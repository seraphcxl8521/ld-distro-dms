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

- 状态：Done
- 已完成改动：
  1. 在当前分支以 `--no-ff` 依次合流 `fix/ai-b1-exception-handler`（`11b433d`）、`fix/ai-b2-grant-id-json`（`f67238c`）、`fix/ai-b3-web-grants-fix`（`d0e263b`）、`fix/ai-b4-platform-audience`（`9d31f95`）、`fix/ai-b5-facade-pagination`（`8b937cd`），无冲突；已移除 `../ld-distro-dms-bug-b1`～`b5` 五个临时工作树并删除对应分支，`git worktree list` 仅剩主仓与当前主工作树。
  2. `dms-app/src/test/java/com/ld/dms/app/ai/AssistantSecurityAndOfflineTest.java`：MockMvc 同时注册宿主 `GlobalExceptionHandler`（先注册，复现真实运行期宿主 Advice 抢占）与 kit `AssistantExceptionHandler`；新增 `exceptionAdviceReturnsSemanticStatusesAndJsonBodyOnEventStreamEndpoint` 覆盖匿名/分销商 401、不存在会话 404、空问题与畸形 JSON 400，以及 `POST /api/assistant/chat/stream` 在 `Accept: text/event-stream` 下抛 `AiException` 仍返回非空 `application/json` 错误体（`code=40000`）；既有 AiException 断言同步为宿主业务码 `40100`/`40400`（控制器直接返回的限流 `429` 保持原值）；新增 `platformTokenAskingTenantQuestionGetsNoTenantRoutesOrTenantChunks` 做 D2 回归（平台端问租户问题：0 个 `/tenant/*` 路由、0 个 `TENANT` 受众文档块）。
  3. `dms-app/src/test/java/com/ld/dms/app/ai/AgentMcpOAuthSecurityTest.java`：MockMvc 同时注册宿主 `GlobalExceptionHandler`（先注册）与 kit `AgentGatewayExceptionHandler`；测试 `ObjectMapper` 经 `DmsAgentOAuthConfig.grantViewIdStringCustomizer()` 装配 `GrantViewIdStringMixin`；新增 `agentRateLimitReturns429WithRetryAfterInsteadOf500`（REST 与 MCP 均返回 429 + `Retry-After` + `code=42900`）、`errorAdviceMapsForbiddenBadRequestAndNotFoundToSemanticStatuses`（403/400/404 非 500）、`grantViewIdSerializesAsJsonStringToPreserve19DigitSnowflakePrecision`（19 位雪花 id > `Number.MAX_SAFE_INTEGER`，响应 JSON 为字符串字面量 `"id":"<19位>"`）；既有 `$.code` 断言同步为宿主业务码 `40100`/`40300`/`40400`，`$.data[0].id` 改为字符串断言。
- 验证命令与结果：
  - `mvn -B -ntp -pl dms-agent,dms-assistant,dms-app -am install -DskipTests` → `BUILD SUCCESS`（将合流后的模块安装到本地仓库）。
  - `export JAVA_HOME=/opt/homebrew/opt/openjdk@21 PATH="/opt/homebrew/opt/openjdk@21/bin:$PATH" && mvn -B -ntp -pl dms-app -Dtest=AssistantSecurityAndOfflineTest,AgentMcpOAuthSecurityTest,GlobalExceptionHandlerTest test` → `Tests run: 31, Failures: 0, Errors: 0, Skipped: 0`，`BUILD SUCCESS`（`AssistantSecurityAndOfflineTest` 7、`AgentMcpOAuthSecurityTest` 9、`GlobalExceptionHandlerTest` 15）。
- 剩余未完成项：无（全量门禁与 `docs/QUALITY_SCORE.md` 登记由 B7 负责）。
