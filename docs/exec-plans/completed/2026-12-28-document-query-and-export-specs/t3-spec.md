你是阶段 1 子任务 T3 的执行智能体（`dms-app` 导出横切基础设施）。

## 任务目标
按照 `docs/design-docs/013-document-query-time-fields-and-controlled-export.md` 第 4 节，基于 T2 已合入 `dms-common` 的导出基础库，在 `dms-app` 构建全仓复用的导出频次限流器、预检+流式 CSV 导出执行器与 `429 + Retry-After` 异常处理，供阶段 2 订单/分润/结算三条泳道的导出 Controller 统一调用。

## 允许修改的文件范围
- `dms-app/src/main/java/com/ld/dms/app/export/**`（新建包）
- `dms-app/src/main/java/com/ld/dms/app/web/GlobalExceptionHandler.java`
- `dms-app/src/test/java/com/ld/dms/app/export/**`（新建测试）
- `dms-app/src/test/java/com/ld/dms/app/web/**`（若需补充 `GlobalExceptionHandler` 单测）

## 具体变更要求
1. **限流异常与 `Retry-After` 响应头**：
   - 新增 `ExportRateLimitException`（继承 `BusinessException`，错误码 `ErrorCode.TOO_MANY_REQUESTS`，携带 `long retryAfterSeconds`）。
   - 在 `GlobalExceptionHandler` 中处理 `ExportRateLimitException`：返回 HTTP `429 Too Many Requests`，响应头增加 `Retry-After: <retryAfterSeconds>`，响应体为标准 `ApiResponse.error(ErrorCode.TOO_MANY_REQUESTS, ...)`。
2. **基于 Redis 的导出频次限流器（`ExportRateLimiter`）**：
   - 使用 `StringRedisTemplate`（若项目中使用其他 Redis 客户端请按 `dms-app` 现有依赖选择，优先 `StringRedisTemplate` 的 `setIfAbsent` + TTL 原子操作）：
     - 租户端（`ExportChannel.TENANT`）：key `dms:export:rl:tenant:{tenantId}:{operatorId}`，冷却窗口 `10` 秒（可通过配置 `dms.export.rate-limit.tenant-seconds` 覆盖，默认 10）。
     - 分销商端（`ExportChannel.DISTRIBUTOR`）：key `dms:export:rl:distributor:{tenantId}:{distributorId}`，冷却窗口 `60` 秒（可通过配置 `dms.export.rate-limit.distributor-seconds` 覆盖，默认 60）。
   - 若冷却键已存在，读取剩余 TTL（至少 1 秒），抛出 `ExportRateLimitException(retryAfterSeconds)`；同时支持在 `ExportRateLimiter` 中提供无状态/内存降级或易于单测 Mock 的接口设计（不破坏现有 MockMvc 单测）。
3. **受控流式导出执行器（`CsvExportExecutor`）**：
   - 提供统一方法，例如：
     ```java
     public <T> void export(
         ExportRequestContext ctx, // tenantId, channel, operatorId, documentType, fileNamePrefix, filterSummary (无明文PII), from, to
         LongSupplier countSupplier,
         BiFunction<Integer, Integer, List<T>> batchFetcher, // (pageNo, pageSize) -> batch rows
         List<String> headers,
         Function<T, List<CsvCell>> rowMapper,
         HttpServletResponse response
     )
     ```
   - 严格执行顺序（保障出错时不写出残缺 CSV）：
     1. 校验时间窗：`TimeRangeValidator.validateExportWindow(ctx.from(), ctx.to())`（强制 93 天内且 `from < to`，否则抛 `400`）。
     2. 频次限流校验：`exportRateLimiter.acquire(ctx.channel(), ctx.tenantId(), ctx.operatorId())`（超频抛 `ExportRateLimitException` 返回 `429 + Retry-After`，并记录 `ExportOutcome.RATE_LIMITED` 审计日志）。
     3. 数量预检：`long total = countSupplier.getAsLong()`；若 `total > maxRows`（租户默认 `10_000`，分销商默认 `2_000`，支持配置覆盖），记录 `ExportOutcome.REJECTED_LIMIT` 审计日志并抛出 `BusinessException(ErrorCode.EXPORT_ROW_LIMIT_EXCEEDED, ...)`（`422`），此时尚未触碰 `response.getOutputStream()`，保证返回标准 JSON 错误。
     4. 设置响应头：`Content-Type: text/csv; charset=UTF-8`，`Content-Disposition: attachment; filename="<sanitized-filename>.csv"`，`Cache-Control: no-store`。
     5. 使用 `SafeCsvWriter` 写表头，按 `batchSize = 1000` 分批拉取数据（`pageNo = 1, 2, ...` 直到返回空或累计达到 `maxRows`），逐批 `writeRow` 并 `flush()`。
     6. 记录结构化 JSON 审计日志（`ExportAuditLogger.log(...)`，含 `traceId`、`tenantId`、`channel`、`operatorId`、`documentType`、`filterSummary`、`rowCount`、`durationMs`、`outcome = SUCCESS` / `ERROR`）。
4. **单元测试**：
   - 测试 `ExportRateLimiter`（首次通过、冷却内抛出 `ExportRateLimitException` 且携带 `retryAfterSeconds`、租户 10s / 分销商 60s 隔离）。
   - 测试 `CsvExportExecutor`（缺时间窗/超 93 天抛 `400`；超限抛 `422` 且 `response.getOutputStream()` 未被写入；触发限流抛 `429`；正常分批导出写出 UTF-8 BOM + 表头 + 完整行并记录 `SUCCESS` 审计日志）。
   - 测试 `GlobalExceptionHandler` 对 `ExportRateLimitException` 返回 HTTP `429` 和 `Retry-After` 头。
5. **编译与测试验证**：运行 `mvn -pl dms-common,dms-app -Dtest=ExportRateLimiterTest,CsvExportExecutorTest,GlobalExceptionHandlerTest test`（以及确认 `dms-app` 现有测试不被破坏），全部通过。
6. 使用中文 commit message 在当前主分支提交全部改动（不 push）。

## 交付与汇报
完成后汇报：新增/修改文件清单、`CsvExportExecutor` / `ExportRequestContext` / `ExportRateLimiter` 的准确包名与方法签名（供阶段 2 三条业务泳道直接使用）、测试命令与通过结果、commit hash。
Placement: this machine (local), the user named it.
