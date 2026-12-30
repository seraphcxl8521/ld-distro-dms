# A6：秒级熔断与权限实时回收黑盒验收

## 任务元数据

- **任务编号**：A6（阶段 1 并行，优先级 P1）
- **关联 Issue / PR**：Issue #24 / Draft PR #25
- **预估完成时长**：5 分钟
- **难度评分**：3 / 4
- **委派智能体**：`codex`
- **工作树**：主工作树（只读，不开新工作树）
- **目标实例**：主后端 `http://127.0.0.1:18803`（Redis DB 0）+ 只读核验隔离 MySQL `127.0.0.1:18801`
- **专属凭据**：读取 `/private/tmp/dms-aiacc/creds.env` 中的平台超管账号、专属临时租户 `ACC_AI_TMP_T6` 及其管理员/临时角色与临时运营账号（`acc_ai_a6_*`）
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-acceptance.md](../2026-12-30-cxl-ai-copilot-kit-acceptance.md)

## 环境与防冲突禁令

- **只验不改源码、不提交 Git commit**；仅允许回写本 Spec 文件底部「已完成记录」。
- **绝对不动环境与演示基线**：**严禁停用 `DEMO_TENANT` 或 `DEMO_TENANT_B`，严禁修改核心演示账号密码/状态**；所有停用/改密/权限回收仅作用于专属临时租户 `ACC_AI_TMP_T6` 与 `acc_ai_a6_*` 临时账号！

## 大范围黑盒验收清单

对处于有效期内（未过期）的外部 Agent Access Token 逐项验证 **5 类秒级熔断** 与权限实时生效：
1. **熔断 1 — 单应用撤销（`POST /api/agent/grants/{id}/revoke`）**：
   - 先验证 Access Token 调 `/mcp` `tools/list` 成功（200）；
   - 通过 `POST /api/agent/grants/{id}/revoke` 撤销该授权，验证 `cmn_audit_log` 记入 `AGENT_GRANT_REVOKED`，且**同一未过期 Access Token 下一次调用 `/mcp` 立即返回 `401`**。
2. **熔断 2 — 修改密码自增 `tnt_user.token_version`**：
   - 使用临时账号 `acc_ai_a6_pwd` 签发有效 Access Token 并验证 `/mcp` 200；
   - 该账号调用租户改密接口，核验真库 `tnt_user.token_version` 自增 +1，且**原未过期 Access Token 下一次调用 `/mcp` 立即返回 `401`**。
3. **熔断 3 — 停用运营账号**：
   - 使用临时账号 `acc_ai_a6_disable` 签发有效 Access Token 并验证 `/mcp` 200；
   - `ACC_AI_TMP_T6` 管理员停用该账号，核验 `token_version` 自增且**原未过期 Access Token 下一次调用 `/mcp` 立即被拒（`401`）**。
4. **熔断 4 — 角色权限实时回收**：
   - 为临时账号 `acc_ai_a6_rbac` 绑定专属临时角色（含 `order:read` + `distributor:read`），签发有效 Access Token，确认 `tools/list` 含 `dms_search_orders`；
   - 在角色中移除 `order:read` 后，**不重新签发 Token**，立刻再调 `tools/list` 确认 `dms_search_orders` 消失，直接 `tools/call` 调用 `dms_search_orders` 立即被拒。
5. **熔断 5 — 停用租户实时拦截**：
   - 使用 `ACC_AI_TMP_T6` 管理员有效 Access Token 确认 `/mcp` 200；
   - 平台超管停用 `ACC_AI_TMP_T6`（`SUSPENDED`），立刻验证原 Access Token 调 `/mcp` 与 `/api/assistant/suggestions` 均立即被拒，并在验证结束后清理/保持不影响其他租户。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新用例，将已完成断言、证据、发现缺陷与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Pending
- 断言统计（PASS / FAIL）：
- 已完成检查与证据：
- 发现缺陷与观察项（含定级）：
- 剩余未完成项：
