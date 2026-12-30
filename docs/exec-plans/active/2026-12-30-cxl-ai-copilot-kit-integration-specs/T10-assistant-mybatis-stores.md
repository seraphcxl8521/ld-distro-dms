# T10：`dms-assistant` MyBatis-Plus 会话/消息存储 SPI

## 任务元数据

- **任务编号**：T10（DAG 依赖展开层，优先级 P1）
- **前置依赖**：T01、T02
- **关联 Issue**：Issue #24
- **预估完成时长**：5 分钟
- **难度评分**：3 / 4
- **委派智能体**：`claude`
- **工作树**：新开独立工作树 `../ld-distro-dms-ai-t10`
- **分支**：`ai/t10-assistant-store`（基于主分支最新 `HEAD` 切出）
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-integration.md](../2026-12-30-cxl-ai-copilot-kit-integration.md)

## 目标与参考

在 `dms-assistant` 模块中基于 MyBatis-Plus 实现 `cxl-ai-copilot-kit` 的 `AssistantSessionStore` 与 `AssistantMessageStore`（覆盖停用 kit 默认 `JdbcClient` 存储），适配 DMS `BIGINT` 租户/用户主键、`deleted_at` + `delete_token` 软删除与 `(tenant_id, user_id, audience)` 强隔离。

参考：`../ld-car-dealership-erp/backend/erp-assistant/src/main/java/com/ld/cardealer/assistant/store/`、`../cxl-ai-copilot-kit/java/ai-assistant-spring-boot-starter/.../store/`。

## 精准改动清单

1. 在 `dms-assistant/src/main/java/com/ld/dms/assistant/store/` 新增：
   - `AssistantSessionEntity`（对应 `ai_assistant_session`）与 `AssistantSessionMapper`（100% 参数化，严禁 `${...}`）；
   - `AssistantMessageEntity`（对应 `ai_assistant_message`）与 `AssistantMessageMapper`；
   - `DmsAssistantSessionStore implements AssistantSessionStore`：实现创建、按 `(tenantId, userId, audience)` 列表/详情、更新计数、软删除（`deleted_at` + `delete_token = id`）与过期清理；
   - `DmsAssistantMessageStore implements AssistantMessageStore`：实现消息追加、按会话查询、更新 👍/👎 反馈与 `references_json`/`routes_json` 序列化。
2. `String` ↔ `Long`（`tenantId`、`userId`、`sessionId`、`messageId`）安全转换，非法数字参数直接拒绝（Fail-Closed）。
3. 补充基础单元测试验证本人与受众隔离、软删除与反馈更新逻辑。

## 禁止改动范围

- 严禁修改 `dms-assistant/.../spi/**`、`config/**`、`prompt/**`、`dms-agent/**` 或 `V1__init_schema.sql`。

## 基础范围自检与交付标准

- 运行 `mvn -B -ntp -pl dms-assistant test` 全部通过。
- 确认 Store Bean 类型满足 kit `@ConditionalOnMissingBean` 覆盖默认 `JdbcClient` 存储的要求。
- 在分支 `ai/t10-assistant-store` 提交改动并填写下方「已完成记录」。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新改动，提交已完成文件并将已完成清单与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Pending
- 已完成改动：
- 验证命令与结果：
- 剩余未完成项：
