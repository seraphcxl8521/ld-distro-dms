# B1：宿主 `GlobalExceptionHandler` 显式映射 `AiException` 与 `AgentRateLimitException`

## 任务元数据

- **任务编号**：B1（并行修复层，优先级 P0）
- **前置依赖**：无
- **对应缺陷**：High D1（A2/A3/A4/A5/A6/A7/A9 同根因，19 条 FAIL）
- **关联 Issue / PR**：Issue #24 / Draft PR #25
- **预估完成时长**：5 分钟
- **难度评分**：3 / 4
- **委派智能体**：`claude`
- **工作树**：新开独立工作树 `../ld-distro-dms-bug-b1`
- **分支**：`fix/ai-b1-exception-handler`（基于 `seraphcxl8521/接入AI-copilot` `4397ae1` 切出）
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-acceptance-bugfix.md](../2026-12-30-cxl-ai-copilot-kit-acceptance-bugfix.md)

## 目标与根因

宿主 `dms-app/src/main/java/com/ld/dms/app/web/GlobalExceptionHandler.java` 与 `cxl-ai-copilot-kit` 的 `AssistantExceptionHandler`、`AgentGatewayExceptionHandler` 均无 `@Order`，宿主 `GlobalExceptionHandler` 抢先注册并由 `@ExceptionHandler(Exception.class)` 吞掉 `AiException` 与 `AgentRateLimitException`，统一返回 HTTP `500 / 50000`。同时 `POST /api/assistant/chat/stream` 声明了 `produces = text/event-stream`，异常进入 Advice 时未清除 `HandlerMapping.PRODUCIBLE_MEDIA_TYPES_ATTRIBUTE`，导致在 `Accept: text/event-stream` 下返回空体或 `406`。

参考：`dms-app/src/main/java/com/ld/dms/app/web/GlobalExceptionHandler.java`、`../cxl-ai-copilot-kit/java/ai-assistant-spring-boot-starter/src/main/java/com/cxl/ai/copilot/assistant/api/AssistantExceptionHandler.java`、`../cxl-ai-copilot-kit/java/agent-mcp-spring-boot-starter/src/main/java/com/cxl/ai/copilot/mcp/gateway/AgentGatewayExceptionHandler.java`。

## 精准改动清单

1. 修改 `dms-app/src/main/java/com/ld/dms/app/web/GlobalExceptionHandler.java`：
   - 新增 `@ExceptionHandler(AgentRateLimitException.class)`：返回 HTTP `429`、`Retry-After` 头（`String.valueOf(ex.getRetryAfterSeconds())`）、`MediaType.APPLICATION_JSON` 及 `ApiResponse.failure(ErrorCode.TOO_MANY_REQUESTS.code(), ex.getMessage(), traceId())`（业务码 `42900`）。
   - 新增 `@ExceptionHandler(AiException.class)`：按 `ex.getCode()` 在 `400..599` 范围内映射语义 HTTP 状态码与业务码（越界回退 `500`），仅 5xx 记录 `log.error`，4xx 不记 ERROR 堆栈；返回 `MediaType.APPLICATION_JSON`。
   - **关键防坑**：在上述两个处理方法返回 JSON 前，从 `HttpServletRequest` 中移除 `HandlerMapping.PRODUCIBLE_MEDIA_TYPES_ATTRIBUTE`，并显式设置响应 `Content-Type` 为 `MediaType.APPLICATION_JSON`，彻底避免 `POST /api/assistant/chat/stream` 在 `Accept: text/event-stream` 下异常返回空响应体/406。
2. 修改 `dms-app/src/test/java/com/ld/dms/app/web/GlobalExceptionHandlerTest.java`：
   - 补充 `AiException`（400/401/403/404/500 及越界码）映射断言；
   - 补充 `AgentRateLimitException` 返回 `429`、`Retry-After`、`code=42900` 断言；
   - 补充模拟 `produces = text/event-stream` 且请求头 `Accept: text/event-stream` 时抛出 `AiException` / `AgentRateLimitException` 仍返回非空 `application/json` 响应体的断言。

## 禁止改动范围

- 严禁修改 `cxl-ai-copilot-kit` 源码、`dms-agent/`、`dms-assistant/`、`dms-distributor/`、`frontend-admin/`、`docs/` 或其他无关控制器。

## 基础范围自检与交付标准

- 运行 `mvn -B -ntp -pl dms-app -Dtest=GlobalExceptionHandlerTest test` 全部通过。
- 在分支 `fix/ai-b1-exception-handler` 提交改动并填写下方「已完成记录」。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新改动，提交已完成文件并将已完成清单与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Done
- 已完成改动：
  1. `dms-app/src/main/java/com/ld/dms/app/web/GlobalExceptionHandler.java`：新增 `@ExceptionHandler(AgentRateLimitException.class)`（HTTP 429 + `Retry-After` + `application/json` + 业务码 `42900`）与 `@ExceptionHandler(AiException.class)`（`400..599` 映射 HTTP 状态码 `status` 与业务码 `status * 100`，越界回退 `500 / 50000`，仅 5xx 记 `log.error`，4xx 记 debug）；两个处理方法返回 JSON 前移除 `HandlerMapping.PRODUCIBLE_MEDIA_TYPES_ATTRIBUTE` 并显式设置 `MediaType.APPLICATION_JSON`。
  2. `dms-app/src/test/java/com/ld/dms/app/web/GlobalExceptionHandlerTest.java`：补充 AiException 400/401/403/404/429/500 与越界码（0/399/600）映射断言、AgentRateLimitException 429 + Retry-After + code=42900 断言，以及 `produces = text/event-stream` 且 `Accept: text/event-stream` 下两类异常均返回非空 `application/json` 响应体的 MockMvc 断言。
- 验证命令与结果：`mvn -B -ntp -pl dms-app -Dtest=GlobalExceptionHandlerTest test` → `Tests run: 15, Failures: 0, Errors: 0, Skipped: 0`，`BUILD SUCCESS`。
- 剩余未完成项：无（B6 合流与双 Advice 共存回归、B7 全量门禁由后续任务负责）。
