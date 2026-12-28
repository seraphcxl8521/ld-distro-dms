你是阶段 1 子任务 T2 的执行智能体（`dms-common` 查询与 CSV 导出基础库）。

## 任务目标
按照 `docs/design-docs/013-document-query-time-fields-and-controlled-export.md` 第 3–4 节与 `docs/SECURITY.md` 第 5 节，在 `dms-common` 模块构建全仓复用的排序/时间窗校验、安全 CSV 流式写入器与导出审计模型，并配齐单元测试。

## 允许修改的文件范围（严禁修改 `dms-common` 之外的文件）
- `dms-common/src/main/java/com/ld/dms/common/**`
- `dms-common/src/test/java/com/ld/dms/common/**`

## 具体变更要求
1. **错误码**：在 `ErrorCode.java` 新增 `EXPORT_ROW_LIMIT_EXCEEDED(42219, 422, "导出数据量超出单次上限，请缩小筛选范围")`。
2. **排序与时间范围校验工具**（建议放在 `com.ld.dms.common.page` 或 `com.ld.dms.common.query`）：
   - `SortDir` 枚举：`ASC`、`DESC`，提供 `parse(String raw)`（空/空白默认 `DESC`，大小写不敏感，非法值抛 `BusinessException(ErrorCode.BAD_REQUEST, ...)`）。
   - `TimeRangeValidator` / `ExportTimeWindow`：
     - 列表查询时间范围校验：`validateOptionalRange(LocalDateTime from, LocalDateTime to)`（若两者皆非空则校验 `from.isBefore(to)`，否则抛 `400`）。
     - 导出时间窗校验：`validateExportWindow(LocalDateTime from, LocalDateTime to, int maxDays)`（要求 `from != null && to != null && from.isBefore(to)`，且 `to` 不超过 `from.plusDays(maxDays)`，默认 `maxDays = 93`，违反抛 `BusinessException(ErrorCode.BAD_REQUEST, ...)`）。
3. **安全 CSV 格式化与流式写入器**（建议放在 `com.ld.dms.common.export`）：
   - `ExportChannel` 枚举（`TENANT`、`DISTRIBUTOR`），内置默认常量：
     - `TENANT`：最大行数 `10_000`，限流窗口 `10` 秒
     - `DISTRIBUTOR`：最大行数 `2_000`，限流窗口 `60` 秒
   - `ExportFormatters`：
     - `formatYuan(Long cents)`：整型分转元（保留 2 位小数，如 `12345 -> "123.45"`，`-500 -> "-5.00"`，`null -> ""`）
     - `formatPercent(Integer rateBps)`：万分比转百分比（保留 2 位小数，如 `1250 -> "12.50%"`，`null -> ""`）
     - `formatDateTime(LocalDateTime time)`：`yyyy-MM-dd HH:mm:ss`，`null -> ""`
   - `SafeCsvWriter`（实现 `AutoCloseable`，基于 `OutputStream`）：
     - 构造或首次写表头时写入 UTF-8 BOM（`0xEF, 0xBB, 0xBF`）。
     - `writeHeader(List<String> headers)` 与 `writeRow(List<CsvCell> cells)`（或区分文本单元格与数值单元格的方法）。
     - 严格 RFC-4180 转义：含 `,`、`"`、`\r`、`\n` 时双引号包裹，内部 `"` 转义为 `""`，行尾 `\r\n`。
     - **防 Excel 公式注入**：对文本单元格，若以 `=`、`+`、`-`、`@`、`\t`、`\r` 开头则自动加前置单引号 `'`；对明确标记为数值（如负数金额 `"-5.00"`）的单元格不做 `-` 前置单引号破坏，同时纯数字长 ID/单号保持原始文本不改写。
     - 支持 `flush()` 以便分批流式刷新。
4. **导出审计辅助**：在 `com.ld.dms.common.audit` 复用或扩展结构化审计支持（如 `ExportAuditEvent` / 复用 `SecurityAuditLogger`），支持记录 `tenantId`、`channel`、`operatorId`、`documentType`、`filterSummary`（无明文 PII）、`rowCount`、`durationMs`、`outcome`。
5. **单元测试**：覆盖 `SortDir`、时间窗边界（恰好 93 天、93 天 + 1 秒、`from == to`、`from > to`、缺参）、`ExportFormatters`（正数/负数/0/null）、`SafeCsvWriter`（BOM、逗号/引号/换行 RFC-4180、6 类公式前缀注入防护、负数金额不被误加单引号、长雪花 ID 原样保留）等，运行 `mvn -pl dms-common test` 全绿。
6. 使用中文 commit message 在当前子分支提交全部改动（不 push）。

## 交付与汇报
完成后汇报：新增/修改文件清单、核心类签名摘要（供后续 `T3`/业务模块调用）、`mvn -pl dms-common test` 输出摘要、commit hash。
Placement: this machine (local), the user named it.
