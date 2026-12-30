# B3：`frontend-admin` `agentOAuth` ID 精度双保险、域标签统一与表格列宽优化

## 任务元数据

- **任务编号**：B3（并行修复层，优先级 P0）
- **前置依赖**：无
- **对应缺陷**：High D-A9-01（前端双保险）+ Low-1（业务域文案不一致）+ Low-2（1440×900 表格溢出）
- **关联 Issue / PR**：Issue #24 / Draft PR #25
- **预估完成时长**：5 分钟
- **难度评分**：3 / 4
- **委派智能体**：`claude`
- **工作树**：新开独立工作树 `../ld-distro-dms-bug-b3`
- **分支**：`fix/ai-b3-web-grants-fix`（基于 `seraphcxl8521/接入AI-copilot` `4397ae1` 切出）
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-acceptance-bugfix.md](../2026-12-30-cxl-ai-copilot-kit-acceptance-bugfix.md)

## 目标与根因

1. **High D-A9-01（前端双保险）**：`@cxl-ai/ai-assistant-core` 的 `createAgentOAuthClient` 内部走原生 `JSON.parse`，若响应体含超过 `Number.MAX_SAFE_INTEGER` 的整数字面量 ID 会丢失精度导致撤销发往错误路径。前端应在 `fetchImpl` 包装中复用 `src/utils/json.ts` 的 `parseJsonPreservingIds`，与后端 `B2` 形成双保险。
2. **Low-1（A9 观察）**：`frontend-admin/src/api/agentOAuth.ts` 的 `AGENT_DOMAIN_LABELS` 为 `分销商/订单/分润/结算/系统`，而后端 `DmsAgentDomains` 返回 `分销商/订单与售后/分润/结算与提现/系统与集成`，且 `OAuthConsentView.vue` 硬编码覆盖了后端 `option.label`。
3. **Low-2（A9 观察）**：`AgentGrantsView.vue` 表格在 1440×900 视口下总宽（1370px）超出内容区（1145px），「状态」列默认被右侧固定「操作」列遮挡，需横向滚动才可见。

参考：`frontend-admin/src/api/agentOAuth.ts`、`frontend-admin/src/utils/json.ts`、`frontend-admin/src/views/oauth/OAuthConsentView.vue`、`frontend-admin/src/views/tenant/profile/AgentGrantsView.vue`、`dms-agent/src/main/java/com/ld/dms/agent/scope/DmsAgentDomains.java`。

## 精准改动清单

1. 修改 `frontend-admin/src/api/agentOAuth.ts`：
   - 对齐 `AGENT_DOMAIN_LABELS` 为后端全称：`distributor: '分销商'`、`order: '订单与售后'`、`commission: '分润'`、`settlement: '结算与提现'`、`system: '系统与集成'`。
   - 包装传入 `createAgentOAuthClient` 的 `fetchImpl`：当响应 `Content-Type` 含 `application/json` 且响应体存在时，复用 `parseJsonPreservingIds` 安全保留非安全整数 ID 为字符串并重构 `Response` 返回（保持 HTTP 状态码与响应头不变）。
2. 修改 `frontend-admin/src/views/oauth/OAuthConsentView.vue`：
   - `domainLabel(value, fallback)` 改为优先返回后端下发的 `fallback`（即 `option.label` 非空且不等于原始 key 时优先），再回退 `AGENT_DOMAIN_LABELS[value] ?? value`。
3. 修改 `frontend-admin/src/views/tenant/profile/AgentGrantsView.vue`：
   - 调优各列 `width` / `min-width`，使含管理员「所属账号」列的总宽控制在 ≤ 1145px（1440×900 视口下无需横向滚动即可直接展示「状态」与「操作」列），保留 `show-overflow-tooltip` 与 `tabular-nums`。
4. 补充/更新 `frontend-admin` 对应 Vitest 单测：
   - 覆盖 19 位 JSON number（如 `{"code":0,"message":"ok","data":[{"id":2138183355545260034,...}]}`）与 JSON string `grant.id` 解析后均精确保持 `"2138183355545260034"` 并发起正确 `/api/agent/grants/2138183355545260034/revoke` 请求；
   - 覆盖统一后的 5 个业务域中文标签与 `OAuthConsentView` 优先展示后端 `option.label`。

## 禁止改动范围

- 严禁修改 `cxl-ai-copilot-kit` 源码、后端 Java 代码、`src/router/**`、`AdminLayout.vue` 或 `docs/`。
- 不改动 `grantOwnerLabel` 回退 `-` 的既有行为（不改 kit `GrantView` 契约）。

## 基础范围自检与交付标准

- 在 `frontend-admin/` 运行 `pnpm type-check && pnpm test` 全部通过。
- 在分支 `fix/ai-b3-web-grants-fix` 提交改动并填写下方「已完成记录」。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新改动，提交已完成文件并将已完成清单与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Completed
- 已完成改动：
  - `frontend-admin/src/api/agentOAuth.ts`：`AGENT_DOMAIN_LABELS` 对齐后端 `DmsAgentDomains` 全称（分销商 / 订单与售后 / 分润 / 结算与提现 / 系统与集成）；`fetchImpl` 包装为 `fetchPreservingIds`，对 `application/json` 响应复用 `parseJsonPreservingIds` 解析并重建 `Response`（保留状态码、状态文本与响应头；空体、非 JSON、解析失败均原样/原文透传）。
  - `frontend-admin/src/views/oauth/useOAuthConsent.ts`：新增导出 `domainOptionLabel(value, backendLabel)`，优先返回后端 `option.label`（非空且不等于原始 key 时），否则回退 `agentDomainLabel`。
  - `frontend-admin/src/views/oauth/OAuthConsentView.vue`：`domainLabel` 改为委托 `domainOptionLabel`，优先展示后端下发标签；移除未再使用的 `AGENT_DOMAIN_LABELS` 导入。
  - `frontend-admin/src/views/tenant/profile/AgentGrantsView.vue`：列宽调优为所属账号 90 / 应用名称 100 / 客户端 ID 130 / 已授权业务域 125 / 三个时间列各 155 / 状态 90 / 操作 100，含管理员列总宽 1100px（≤ 1145px），保留 `show-overflow-tooltip` 与 `tabular-nums`。
  - 单测更新：`src/api/__tests__/agentOAuth.spec.ts`（新 5 域标签、19 位 JSON number ID 与 JSON string ID 精确保持并撤销到正确路径、错误响应状态码保留）、`src/views/oauth/__tests__/oauthConsent.spec.ts`（`domainOptionLabel` 优先后端 label 与 5 域回退标签）、`src/views/tenant/profile/__tests__/agentGrants.spec.ts`（业务域标签期望更新）。
- 验证命令与结果：
  - `cd frontend-admin && pnpm type-check` → exit 0，无输出错误。
  - `cd frontend-admin && pnpm test` → exit 0，Test Files 20 passed (20)，Tests 109 passed (109)。
- 剩余未完成项：无。1440×900 真实视口渲染为布局计算/静态宽度核对，未做浏览器截图验证。
