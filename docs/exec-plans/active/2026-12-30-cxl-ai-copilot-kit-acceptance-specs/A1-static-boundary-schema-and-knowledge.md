# A1：静态合规、10 模块边界、Schema/知识包与文档审计

## 任务元数据

- **任务编号**：A1（阶段 1 并行，优先级 P0）
- **关联 Issue / PR**：Issue #24 / Draft PR #25
- **预估完成时长**：4 分钟
- **难度评分**：2 / 4
- **委派智能体**：`codex`
- **工作树**：主工作树（只读，不开新工作树）
- **目标实例**：只读源码与文档（不访问运行服务，不碰容器）
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-acceptance.md](../2026-12-30-cxl-ai-copilot-kit-acceptance.md)

## 环境与防冲突禁令

- **只验不改源码、不提交 Git commit**；仅允许回写本 Spec 文件底部「已完成记录」。
- **严禁执行** `docker`、`kill`/`pkill`、启停服务进程或修改数据库/Redis。

## 大范围验收清单

1. **10 模块隔离与零传递依赖**：
   - 检查 `dms-common` 与 6 个业务模块（`dms-tenant-iam`、`dms-distributor`、`dms-order`、`dms-commission`、`dms-settlement`、`dms-integration`）的 `pom.xml` 与 `src/main` 零 `com.cxl.ai` 引用且不反向依赖 `dms-assistant` / `dms-agent`；
   - 检查 `dms-assistant` 零业务域（分销商/订单/分润/结算/集成）与 `dms-agent` 依赖，且 `assistant-tools` 默认为空；
   - 检查 `dms-agent` 零引用其他业务模块 `infrastructure` / `*Mapper`，且 13 个 `AiTool` 全部为 `L1_READ`、0 写操作、物理级无 `pii:decrypt` 工具。
2. **持久层与 Schema 门禁**：
   - 扫描 10 模块 `src/main` 确认 0 处 `${...}` 非参数化 SQL 插值、0 处原生 SQL 拼接；
   - 核验 `V1__init_schema.sql` 31 张表（4 张新表 + `tnt_user.token_version`）全部遵循 `BIGINT` 主键/租户模型、0 物理外键、0 自增、`extra_json` 与中文注释，并与 `docs/generated/db-schema.md` SHA-256 零漂移；
   - 核验 `MyBatisPlusConfig.PLATFORM_TABLES` 包含 `agt_oauth_client`，且 kit 默认 `JdbcClient` 存储未启用。
3. **帮助知识包与中文净化门禁**：
   - 核查 `docs/help/tenant/*.md`（5 篇）与 `docs/help/platform/*.md`（2 篇）0 数据库表名、0 `/api/` 路径、0 真实密钥；
   - 复核 `scripts/build-knowledge-bundle.mjs` 生成的 `manifest.json` 门禁指标（`unsupported=0`、`guards=0`）与双端 23 条路由白名单完整。
4. **权威文档与配置合规**：
   - 核查 ADR `015`、`GLOSSARY.md`（4 条新术语）、`ARCHITECTURE.md`、`SECURITY.md`、`FRONTEND.md`、`RELIABILITY.md`、`AGENTS.md` 一致性，无硬编码密钥/Token；
   - 核查 `deploy/docker/nginx/default.conf.template` 中 8 条精确 `location =` 透传且无 `location /oauth/` 前缀劫持。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新检查，将已完成断言、命令输出、发现缺陷与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Pending
- 断言统计（PASS / FAIL）：
- 已完成检查与证据：
- 发现缺陷与观察项（含定级）：
- 剩余未完成项：
