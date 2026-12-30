# T01：`V1` 数据库基线扩展与多租户白名单

## 任务元数据

- **任务编号**：T01（DAG 零依赖基础层，优先级 P0）
- **前置依赖**：无
- **关联 Issue**：Issue #24
- **预估完成时长**：5 分钟
- **难度评分**：2 / 4
- **委派智能体**：`pi`
- **工作树**：新开独立工作树 `../ld-distro-dms-ai-t01`
- **分支**：`ai/t01-schema-v1`（基于主分支最新 `HEAD` 切出）
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-integration.md](../2026-12-30-cxl-ai-copilot-kit-integration.md)

## 目标与参考

在系统尚未上线窗口内，将 `cxl-ai-copilot-kit` 所需 4 张核心表与 `tnt_user.token_version` 压平并入单一 `V1__init_schema.sql`（27 → 31 表），严格对齐 DMS `BIGINT` 主键/租户模型与中文注释规范，并更新多租户忽略表白名单与生成的 Schema 快照。

参考：`../cxl-ai-copilot-kit/specs/ddl/mysql-8.sql`、`dms-app/src/main/resources/db/migration/V1__init_schema.sql`。

## 精准改动清单

1. 修改 `dms-app/src/main/resources/db/migration/V1__init_schema.sql`：
   - 在 `tnt_user` 表新增 `token_version INT NOT NULL DEFAULT 1 COMMENT '令牌版本号（改密、停用或踢下线时自增，用于外部 Agent JWT 秒级失效）'`。
   - 新增 4 张表（MySQL 8.0 / InnoDB / `utf8mb4_0900_ai_ci`、0 物理外键、0 自增、`BIGINT` 主键与 `tenant_id`/`user_id`、`DATETIME(3)` 时间戳、`extra_json`、完整中文表/列注释）：
     - `ai_assistant_session`（含 `deleted_at` + `delete_token BIGINT NOT NULL DEFAULT 0` 与 `idx_ai_session_owner (tenant_id, user_id, audience, delete_token, updated_at)`）
     - `ai_assistant_message`（含 `idx_ai_msg_session (tenant_id, session_id, id)`）
     - `agt_oauth_client`（`tenant_id BIGINT NULL` 支持全局客户端、`UNIQUE KEY uk_agt_oauth_client_id (client_id)`）
     - `agt_oauth_grant`（`UNIQUE KEY uk_agt_grant_refresh_hash (refresh_token_hash)`、`KEY idx_agt_grant_owner (tenant_id, user_id, status)`）
2. 修改 `dms-app/src/main/java/com/ld/dms/app/config/MyBatisPlusConfig.java`：
   - 在 `PLATFORM_TABLES` 加入 `"agt_oauth_client"`（因支持 `tenant_id IS NULL` 全局客户端，由 Store SQL 显式校验租户范围）。
3. 运行 `node scripts/generate-db-schema.mjs` 重生成 `docs/generated/db-schema.md`，同步检查 `dms-app/src/test/java/com/ld/dms/app/arch/SchemaGateTest.java` 表数量或规则断言。

## 禁止改动范围

- 严禁修改根 `pom.xml`、`dms-tenant-iam/`、`docs/help/`、`scripts/build-knowledge-bundle.mjs`、`Makefile`、`deploy/` 或 `frontend-*`。

## 基础范围自检与交付标准

- 执行 `node scripts/generate-db-schema.mjs` 后 `docs/generated/db-schema.md` 正确展示 31 张表。
- 运行 `mvn -B -ntp -pl dms-app -Dtest=SchemaGateTest test` 通过。
- 在分支 `ai/t01-schema-v1` 提交改动并填写下方「已完成记录」。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新改动，提交已完成文件并将已完成清单与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Pending
- 已完成改动：
- 验证命令与结果：
- 剩余未完成项：
