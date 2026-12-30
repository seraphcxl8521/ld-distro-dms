# T21：基础范围核心安全与协议集成单测

## 任务元数据

- **任务编号**：T21（主工作树串行收口层）
- **前置依赖**：T19
- **关联 Issue**：Issue #24
- **预估完成时长**：6 分钟
- **难度评分**：3 / 4
- **委派智能体**：`claude`
- **工作树**：不开新工作树（主工作树 `/Volumes/Data_Mac/Workspace/orca/workspaces/ld-distro-dms/接入AI-copilot`）
- **分支**：`seraphcxl8521/接入AI-copilot`
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-integration.md](../2026-12-30-cxl-ai-copilot-kit-integration.md)

## 目标与参考

在 `dms-app/src/test/` 补齐覆盖核心安全与协议主链路的基础范围回归测试（MockMvc / 测试配置，**覆盖基础范围、不要求穷举全覆盖**），确保应用内助手与外部 Agent 网关的关键安全红线全部受自动化测试保护。

参考：Issue #24 第九节、`dms-app/src/test/java/com/ld/dms/app/` 现有测试风格。

## 精准改动清单

在 `dms-app/src/test/java/com/ld/dms/app/ai/` 新增 2 组精炼回归测试：
1. `AssistantSecurityAndOfflineTest`：
   - 租户端 Token 与平台端 Token 分别请求 `/api/assistant/suggestions` 与 `/api/assistant/chat/stream`，确认各自获得对应 `audience` 回答且未授权站内链接被过滤；
   - 分销商 Token 与匿名请求被拒绝（`401`/`403`）；伪造 `X-Tenant-Id` 无法跨租户读写会话；
   - 未配置 `DMS_AI_API_KEY` 时自动走 `OFFLINE_SEARCH` 离线降级返回命中文段；超频触发 `429` + `Retry-After`；
   - 确认 `assistant-tools` 为空，保持 L0 只读边界。
2. `AgentMcpOAuthSecurityTest`：
   - 主链路验证：`/.well-known/*` 发现 → 受控 DCR（校验白名单与非法回调拒绝）→ `/oauth/authorize` + `/oauth/authorize/decision`（勾选部分业务域）→ PKCE S256 `/oauth/token` → `/mcp`（`initialize` / `tools/list` / `tools/call`）与 `/api/agent/tools`；
   - 跨租户隔离（租户 A Token 绝无法读取租户 B 数据）与平台超管/分销商禁止进入 OAuth 端点；
   - 秒级熔断验证：单应用撤销、用户改密（`token_version` 变更）、账号停用、租户停用后，既有未过期 Access Token 下一次调用 `/mcp` 立即被拒；
   - PII 脱敏与 `cmn_audit_log`（`channel='agent'`）记录断言。

## 禁止改动范围

- 严禁修改生产业务语义（仅在发现真实接线缺陷时做最小必要修复并记录）。
- 不对 13 个工具做全参数排列穷举，不发起外网真实 LLM 请求。

## 基础范围自检与交付标准

- 运行 `mvn -B -ntp -pl dms-app -Dtest=AssistantSecurityAndOfflineTest,AgentMcpOAuthSecurityTest test` 全部通过。
- 在主分支提交并填写下方「已完成记录」。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新改动，提交已完成文件并将已完成清单与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Done
- 已完成改动：
  - 新增 `dms-app/src/test/java/com/ld/dms/app/ai/AssistantSecurityAndOfflineTest.java`（5 个用例）：通过真实 `DmsAssistantConfig` / `DmsPrincipalResolver` / `DmsAssistantChatService` / `KnowledgeSearchService` / SSE 异步链路验证 TENANT 与 PLATFORM 双通道 suggestions 与 chat/stream 的 audience 区分、未授权业务路由链接过滤（`/tenant/settlement/accounts` 不生成链接与 routes 项）、分销商与匿名请求 401、伪造 `X-Tenant-Id` 无法创建/读取/删除跨租户会话、未配置 API Key 走 `OFFLINE_SEARCH` 命中知识包章节、限流触发 `429 + Retry-After`，以及装配后 `assistant-tools` 强制为空、L1 工具不进入助手 `toolSpecsFor`（L0 只读边界）。
  - 新增 `dms-app/src/test/java/com/ld/dms/app/ai/AgentMcpOAuthSecurityTest.java`（6 个用例）：使用真实 DMS 适配组件 + 内存 Mapper 桩打通 `/.well-known/*` 发现、受控 DCR（loopback 与白名单 `https://agent.example.com` 通过、非法回调 `https://evil.example.com` / 非 loopback `http` 拒绝）、`/oauth/authorize` 与 `/oauth/authorize/decision` 部分业务域（`order`/`settlement`）授权、PKCE S256 `/oauth/token`、`/mcp`（initialize / tools/list / tools/call）与 `/api/agent/tools`；覆盖跨租户工具上下文隔离与跨租户伪造 grantToken 拒绝、租户 B 无法撤销租户 A 授权、平台超管 403 与分销商 401 禁止进入 consent/decision/grants 端点；覆盖单应用撤销（另一客户端 Token 仍有效）、`token_version` 改密、账号停用、租户停用的秒级熔断；覆盖工具参数/输出/审计 detail 的 PII 脱敏与 `cmn_audit_log`（`channel='agent'`，含 `AGENT_TOOL_*` 与 `AGENT_GRANT_REVOKED`）记录断言。
  - 说明：工具调用审计走 kit `AgentToolExecutionService` 提供的 metadata（clientId / result / 脱敏 args），其中不含 grantId；授权撤销审计由 `DmsAgentGrantController` 传入 grantId 并落为 `targetId`。未修改生产业务语义。
- 验证命令与结果：
  - `mvn -B -ntp -pl dms-app -Dtest=AssistantSecurityAndOfflineTest,AgentMcpOAuthSecurityTest test` → `BUILD SUCCESS`；`Tests run: 11, Failures: 0, Errors: 0, Skipped: 0`（`AssistantSecurityAndOfflineTest` 5 + `AgentMcpOAuthSecurityTest` 6）。
- 剩余未完成项：无。
