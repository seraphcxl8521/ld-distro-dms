# T07：后端环境变量、Spring 配置与生产 Fail-Fast 强校验

## 任务元数据

- **任务编号**：T07（DAG 零依赖基础层，优先级 P2）
- **前置依赖**：无
- **关联 Issue**：Issue #24
- **预估完成时长**：5 分钟
- **难度评分**：2 / 4
- **委派智能体**：`pi`
- **工作树**：新开独立工作树 `../ld-distro-dms-ai-t07`
- **分支**：`ai/t07-env-prod-validator`（基于主分支最新 `HEAD` 切出）
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-integration.md](../2026-12-30-cxl-ai-copilot-kit-integration.md)

## 目标与参考

补齐 `.env.example` 与 `dms-app` 的 `application.yml` / `application-prod.yml` 对 `DMS_AI_*` 与 `DMS_AGENT_*` 的配置映射，并在 `ProductionSecurityValidator` 增加生产环境 OAuth 密钥与 Issuer Fail-Fast 强校验。

参考：`dms-app/src/main/resources/application.yml`、`dms-app/src/main/java/com/ld/dms/app/config/ProductionSecurityValidator.java`、Issue #24 第七节。

## 精准改动清单

1. 修改根目录 `.env.example`：增补 `CXL_AI_COPILOT_KIT_DIR`、`DMS_AI_*`（开关、Base URL、API Key 留空、模型、超时、限流、知识目录）与 `DMS_AGENT_*`（MCP 开关/限流、OAuth 开关/Issuer/JWT Secret 占位/DCR 开关/回调主机白名单），严禁写真实密钥。
2. 修改 `dms-app/src/main/resources/application.yml` 与 `application-prod.yml`：
   - 映射 `cxl.ai.assistant.*` ← `DMS_AI_*`（含 `assistant-tools: []`、`base-path: /api/assistant`、`app-name: 分销管理系统 DMS`）；
   - 映射 `cxl.ai.mcp.*` 与 `cxl.ai.oauth.*` ← `DMS_AGENT_*`（含 `allowed-scopes: [dms:l1:read]`、`required-scope: dms:l1:read`、`consent-path: /oauth/consent`、`mcp-path: /mcp`）。
3. 修改 `dms-app/src/main/java/com/ld/dms/app/config/ProductionSecurityValidator.java` 与对应单测：
   - 生产 profile 下当 `cxl.ai.oauth.enabled=true` 时，强制校验 `cxl.ai.oauth.jwt-secret` 非空、非开发占位且长度 ≥ 32 字节，且 `cxl.ai.oauth.issuer` 非空，否则 Fail-Fast 抛异常拒绝启动；
   - 未配 `DMS_AI_API_KEY` 允许启动（自动降级离线检索）。

## 禁止改动范围

- 严禁修改 `deploy/**`、`V1__init_schema.sql`、根 `pom.xml`、`dms-assistant/`、`dms-agent/` 或 `frontend-*`。

## 基础范围自检与交付标准

- 运行 `mvn -B -ntp -pl dms-app -Dtest=ProductionSecurityValidatorTest test` 全部通过。
- 扫描 `.env.example` 与 `application*.yml` 确认 0 真实密钥。
- 在分支 `ai/t07-env-prod-validator` 提交改动并填写下方「已完成记录」。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新改动，提交已完成文件并将已完成清单与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Completed
- 已完成改动：
  - `.env.example`：增补 `CXL_AI_COPILOT_KIT_DIR`、`DMS_AI_*`（开关、Base URL、空 API Key、模型、超时、限流、知识目录、保留天数、清理 cron、最大 token）与 `DMS_AGENT_*`（MCP/OAuth 共用开关、限流、Issuer、JWT Secret 占位、DCR 开关/限流、回调主机白名单），均无真实密钥。
  - `dms-app/src/main/resources/application.yml`：新增 `cxl.ai.assistant.*`（含 `assistant-tools: []`、`base-path: /api/assistant`、`app-name: 分销管理系统 DMS`）与 `cxl.ai.mcp.*` / `cxl.ai.oauth.*`（含 `allowed-scopes: [dms:l1:read]`、`required-scope: dms:l1:read`、`consent-path: /oauth/consent`、`mcp-path: /mcp`，开发默认 JWT Secret 为明显占位值）。
  - `dms-app/src/main/resources/application-prod.yml`：OAuth `issuer` 与 `jwt-secret` 改为无开发默认值（空默认），由生产校验器统一 Fail-Fast；`DMS_AI_API_KEY` 允许留空以离线降级。
  - `dms-app/src/main/java/com/ld/dms/app/config/ProductionSecurityValidator.java`：新增生产 profile 下 `cxl.ai.oauth.enabled=true`（缺省按启用处理）时的 Fail-Fast 校验——`cxl.ai.oauth.jwt-secret` 非空、非开发占位且 UTF-8 字节长度 ≥ 32，`cxl.ai.oauth.issuer` 非空；关闭时跳过。
  - `dms-app/src/test/java/com/ld/dms/app/config/ProductionSecurityValidatorTest.java`：补充 OAuth 密钥缺失、开发占位/过短、Issuer 缺失、关闭跳过四类用例，并更新有效环境夹具。
- 验证命令与结果：
  - `mvn -B -ntp -pl dms-app -Dtest=ProductionSecurityValidatorTest test` → `Tests run: 11, Failures: 0, Errors: 0, Skipped: 0`，`BUILD SUCCESS`（先执行 `mvn -B -ntp -DskipTests install -pl dms-app -am` 安装兄弟模块快照以解析 `dms-agent`）。
  - `.env.example` 与 `application*.yml` 扫描：`DMS_AI_*` / `DMS_AGENT_*` 映射与 `.env.example` 双向无缺失；secret-like 字面量 0 命中；两份 YAML 解析通过。
- 剩余未完成项：无（未改动 `deploy/**`、`V1__init_schema.sql`、根 `pom.xml`、`dms-assistant/`、`dms-agent/` 或 `frontend-*`）。
