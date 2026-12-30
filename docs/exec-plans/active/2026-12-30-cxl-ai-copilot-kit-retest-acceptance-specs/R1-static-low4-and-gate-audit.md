# R1：静态红线、`DistributorReadFacadeImpl` 标准分页、双 Advice 回归与门禁基线审计

## 任务元数据

- **任务编号**：R1（阶段 1 并行，优先级 P0）
- **关联 Issue / PR**：Issue #24 / Draft PR #25
- **对应闭环缺陷 / 回归范围**：Low-4（`DistributorReadFacadeImpl` 移除 `.last("LIMIT ...")`）+ B1–B6 静态合规与架构边界回归
- **预估完成时长**：4 分钟
- **难度评分**：2 / 4
- **委派智能体**：`codex`
- **工作树**：主工作树（只读，不开新工作树）
- **目标实例**：只读源码与本地仓库检查（不连接运行时服务）
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-retest-acceptance.md](../2026-12-30-cxl-ai-copilot-kit-retest-acceptance.md)

## 环境与防冲突禁令

- **只验不改源码、不提交 Git commit**；仅允许回写本 Spec 文件底部「已完成记录」。
- **绝对不动环境**：严禁 `docker`、`kill`/`pkill`、启停任何服务或修改隔离测试库/目录。

## 大范围验收清单

1. **零侵入 kit 边界校验**：
   - 核对 `../cxl-ai-copilot-kit` 工作区无因本次修复产生的脏改动；
   - 核对 `git diff 4397ae1..7dfbc24 --stat` 全部修改严格限定在本仓 `dms-app`、`dms-agent`、`dms-assistant`、`dms-distributor`、`frontend-admin` 与文档。
2. **Low-4 闭环验证（SQL 拼接零回归）**：
   - 检查 `dms-distributor/src/main/java/com/ld/dms/distributor/facade/DistributorReadFacadeImpl.java` 全文 `0` 处 `.last(`，改用 MyBatis-Plus `Page<DistributorEntity>` + `selectPage` 标准分页；
   - 扫描 `dms-assistant/`、`dms-agent/`、`dms-app/src/main/java/com/ld/dms/app/web/GlobalExceptionHandler.java` 确认 `0` 处 `${...}` SQL 拼接、`0` 处跨模块 Mapper 直接注入、`0` 处敏感明文/密钥硬编码。
3. **B1–B5 代码级防回归静态核对**：
   - `GlobalExceptionHandler`：确认同时显式捕获 `AgentRateLimitException`（`429` + `Retry-After` + `application/json`）与 `AiException`（400..599 语义映射，仅 5xx 记 `log.error`），且返回 JSON 前清除 `HandlerMapping.PRODUCIBLE_MEDIA_TYPES_ATTRIBUTE`；
   - `GrantViewIdStringMixin` + `DmsAgentOAuthConfig`：确认仅针对 `OAuthModels.GrantView.id()` 配置 `ToStringSerializer`，未改变全局 Long 序列化行为；
   - `DmsPrincipalResolver.resolvePlatform()`：确认 `superScope = false`，且 `audience` 为 `PLATFORM`；
   - `frontend-admin/src/api/agentOAuth.ts`：确认 `fetchImpl` 接入 `parseJsonPreservingIds`，5 个 `AGENT_DOMAIN_LABELS` 与后端 `DmsAgentDomains` 完全一致。
4. **门禁与双 Advice 回归单测复核**：
   - 只读复核 `docs/generated/db-schema.md`（31 表）、`dms-assistant/src/main/resources/knowledge/knowledge-bundle.json.gz`（`chunks=98`）及 B6 新增的双 Advice 回归用例覆盖 `AssistantSecurityAndOfflineTest`、`AgentMcpOAuthSecurityTest`、`GlobalExceptionHandlerTest`（只读运行上述定向单测或静态核验，确保不与并行任务冲突）。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新检查，将已完成断言、实测证据、发现缺陷与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Pending
- 断言统计（PASS / FAIL）：待执行
- 已完成检查与证据：待执行
- 发现缺陷与观察项（含定级）：待执行
- 剩余未完成项：待执行
