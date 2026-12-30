# R5：五类秒级熔断（租户停用 suggestions 403、撤销、改密、停用、RBAC 实时回收）复验

## 任务元数据

- **任务编号**：R5（阶段 1 并行，优先级 P0）
- **关联 Issue / PR**：Issue #24 / Draft PR #25
- **对应闭环缺陷 / 回归范围**：**High D1**（租户停用后 `/api/assistant/suggestions` 返回 `403` 而非 `500`）+ 5 类秒级熔断与权限实时回收完整复验
- **预估完成时长**：5 分钟
- **难度评分**：3 / 4
- **委派智能体**：`codex`
- **工作树**：主工作树（只读，不开新工作树）
- **目标实例**：主后端 `http://127.0.0.1:18803`（Redis DB 0）
- **专属凭据**：读取 `/private/tmp/dms-airetest/creds.env` 中的 `R5` **独占临时租户** `ACC_AI_RETEST_T5`（含专属租户管理员、普通测试运营账号与 SQL 实查的专属临时角色 ID）及平台超管账号
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-retest-acceptance.md](../2026-12-30-cxl-ai-copilot-kit-retest-acceptance.md)

## 环境与防冲突禁令

- **只验不改源码、不提交 Git commit**；仅允许回写本 Spec 文件底部「已完成记录」。
- **绝对不动环境**：严禁 `docker`、`kill`/`pkill`、启停服务或操作 `DEMO_TENANT` / `DEMO_TENANT_B`；**所有停用租户、停用账号、改密、修改角色权限动作严格限定在专属临时租户 `ACC_AI_RETEST_T5` 与其下属专属账号内**，互不影响并行任务 `R2`–`R8`。

## 大范围黑盒复验清单

1. **熔断 1：单应用撤销立即失效**：
   - 为 `ACC_AI_RETEST_T5` 下专属账号签发 Agent Token，确认调 `/mcp` 或 `/api/agent/tools` 返回 `200`；
   - 使用字符串 `grant.id` 撤销该授权 → 同一 Agent Token 再次调用立即返回 `401`（非 `500`）。
2. **熔断 2：改密递增 `token_version` 秒级熔断**：
   - 重新签发 Agent Token 后通过业务改密 API 修改该专属账号密码 → 原未过期 Agent Token 再次调用立即返回 `401`（无需等待 JWT 过期）。
3. **熔断 3：账号停用秒级熔断**：
   - 租户管理员停用该专属测试运营账号 → 其已签发 Agent Token 立即返回 `401`/`403`（非 `500`），恢复启用后可重新签发使用。
4. **熔断 4（含 High D1 闭环）：租户停用秒级熔断与 `403` 语义状态码**：
   - 平台超管停用临时租户 `ACC_AI_RETEST_T5`；
   - 立即验证：该租户 Agent Token 调 `/mcp` & `/api/agent/tools` 返回 `403`（非 `500`）；
   - **重点闭环 D1**：使用该租户管理员会话 Token 调 `GET /api/assistant/suggestions` 与 `POST /api/assistant/chat/stream` → **必须返回 HTTP `403`（非空 JSON，绝非首轮的 `500`）**；
   - 恢复启用 `ACC_AI_RETEST_T5` 后验证恢复可用。
5. **熔断 5：临时角色 RBAC 权限实时回收**：
   - 使用 `R0` 实查写入 `creds.env` 的临时角色 ID，先赋予某读权限（如订单读）签发 Agent Token 确认对应工具 `200`；
   - 移出该权限后不重新登录、不重新授权，立即用原 Agent Token 再次调用该工具 → 立即被拒返回 `403`（非 `500`），且工具列表自动裁剪该工具。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新用例，先将 `ACC_AI_RETEST_T5` 恢复启用态并将已完成断言、证据与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Pending
- 断言统计（PASS / FAIL）：待执行
- 已完成检查与证据：待执行
- 发现缺陷与观察项（含定级）：待执行
- 剩余未完成项：待执行
