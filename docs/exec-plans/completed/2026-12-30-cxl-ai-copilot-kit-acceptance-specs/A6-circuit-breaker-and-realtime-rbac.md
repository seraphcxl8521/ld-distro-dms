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

- 状态：Completed
- 断言统计（PASS / FAIL）：19 PASS / 1 FAIL（20 项有效黑盒断言）
- 已完成检查与证据：
  - **熔断 1 — 单应用撤销（5/5 PASS）**：使用临时租户管理员 `acc_ai_a6_admin` 与两个 `acc-a6-*` DCR 客户端（`dcr_2138181279658381313`、`dcr_2138181279683547137`）签发两个有效 Access Token（均 `act=AGENT`、`tv=1`、剩余有效期 `3599s`）。撤销前主 Token `POST /mcp` `tools/list` → HTTP `200`、`tools=13` 含 `dms_search_orders`；`POST /api/agent/grants/2138181823189848065/revoke` → HTTP `200`、`data.status=REVOKED`，真库 `agt_oauth_grant.id=2138181823189848065` 为 `REVOKED`、`revoked_at=2026-12-30 15:54:06.844`、`expires_at > NOW(3)`；`cmn_audit_log.id=2138181823374397441` 为 `channel=agent`、`operator_id=9100201`、`action=AGENT_GRANT_REVOKED`、`target_type=OAUTH_GRANT`、`target_id=2138181823189848065`、`result=SUCCESS`、`detail` 含 `clientId=dcr_2138181279658381313` 与 `grantId=2138181823189848065`；同一未过期 Token 下一次 `/mcp` `tools/list` → HTTP `401`、`error=invalid_token`（`exp+3599s`）；另一应用 Token 仍 HTTP `200`（`tools=7`），确认单应用撤销边界。对照 grant 已撤销清理。
  - **熔断 2 — 改密自增 `token_version`（3/3 PASS）**：`acc_ai_a6_pwd`（`user_id=9100202`，grant `2138182007089106946`）改密前 Access Token `/mcp` `tools/list` → HTTP `200`、`tools=4`、`exp+3599s`；调用 `POST /api/tenant/v1/auth/change-password` → HTTP `200`、`code=0`，真库 `tnt_user.token_version` `1→2`、`status=ACTIVE`；原未过期 Access Token 下一次 `/mcp` → HTTP `401`、`error=invalid_token`（`exp+3599s`）。已恢复原密码并用原密码登录验证 HTTP `200`（最终 `token_version=3`），对应 grant 已 `REVOKED`。
  - **熔断 3 — 停用账号（3/3 PASS）**：`acc_ai_a6_disable`（`user_id=9100203`，grant `2138182116153593857`）停用前 Access Token `/mcp` `tools/list` → HTTP `200`、`tools=4`、`exp+3599s`；管理员 `PATCH /api/tenant/v1/users/9100203/status` 传 `DISABLED` → HTTP `200`、`code=0`，真库 `status=DISABLED`、`token_version 1→2`；原未过期 Token 下一次 `/mcp` → HTTP `401`、`error=invalid_token`（`exp+3599s`）。已恢复 `ACTIVE`（`token_version=2`）、原密码登录 HTTP `200`，grant 已 `REVOKED`。
  - **熔断 4 — 角色权限实时回收（4/4 PASS）**：按真库 `role_code=T6_TEMP_RBAC` 解析实际 `tnt_role.id=9100102`（见下方环境观察项），初始权限 `["order:read","distributor:read"]`。`acc_ai_a6_rbac`（`user_id=9100204`，grant `2138182677825425410`）的 Access Token 初始 `/mcp` `tools/list` → HTTP `200`、`tools=7`，含 `dms_search_orders` 与 `dms_search_distributors`；管理员 `PUT /api/tenant/v1/roles/9100102` 移除 `order:read` → HTTP `200`、`code=0`，真库权限变为 `["distributor:read"]`；**不重签同一 Token** 立即再查 `tools/list` → HTTP `200`、`tools=4`，`dms_search_orders` 消失、`dms_search_distributors` 保留；直接 `tools/call dms_search_orders` → HTTP `200` JSON-RPC `result.isError=true`、文本 `Agent tool is not permitted: dms_search_orders`（0 业务数据）。已恢复角色原权限 `["order:read","distributor:read"]` 并撤销 grant。
  - **熔断 5 — 停用租户实时拦截（4 PASS / 1 FAIL）**：停用前 `acc_ai_a6_admin` Access Token（grant `2138182894532530177`，`tv=1`、`exp+3600s`）`/mcp` `tools/list` → HTTP `200`、`tools=13`；同租户登录态 `GET /api/assistant/suggestions?currentPath=/tenant/orders` → HTTP `200`、`code=0`、`data.mode=offline`。平台超管 `PATCH /api/platform/v1/tenants/910/status` 传 `SUSPENDED` → HTTP `200`、`data.status=SUSPENDED`，真库 `tnt_tenant.status=SUSPENDED`，4 个 A6 账号 `token_version` 均 `+1`。随后原未过期 Agent Access Token `/mcp` → HTTP `401`、`error=invalid_token`（`exp+3599s`），PASS；但原租户登录态 `/api/assistant/suggestions` 返回 **HTTP `500`、`{"code":50000,"message":"服务内部错误","traceId":"f0b8e64a142f443d931ceab5a01c4a2c"}`**，未返回预期 `403 / 40302`，此断言 FAIL。`/private/tmp/dms-aiacc/logs/main.log` 对应 trace 显示 `AiException: Unauthenticated principal`（`AssistantController.requirePrincipal`）被宿主 `GlobalExceptionHandler.handleException` 兜底，与 A2/A3/A4/A5/A7 已报 D1 同根因；响应无建议/业务数据，属 fail-closed。随后已通过平台超管恢复 `ACTIVE`，清理最后 grant，4 个 A6 账号原密码登录均 HTTP `200`。
  - **清理与隔离核验**：仅操作 `ACC_AI_TMP_T6`（`tenant_id=910`）与 `acc_ai_a6_*` 账号，未修改演示租户、演示账号或基线数据。最终真库：`tnt_tenant.status=ACTIVE`；4 个 A6 账号均 `status=ACTIVE`（`token_version`：admin `2`、pwd `4`、disable `3`、rbac `2`，来自改密恢复、停用恢复及租户停用累计）；`T6_TEMP_RBAC` 恢复 `["order:read","distributor:read"]`；`agt_oauth_grant` 共 9 行全部 `REVOKED`、0 行 `ACTIVE`；`ai_assistant_session` 0 行；`cmn_audit_log` 有 9 行 `channel=agent` 的 `AGENT_GRANT_REVOKED`。另保留 2 个本任务 `acc-a6-*` DCR 客户端行（接口无删除 API，见观察项）。
- 发现缺陷与观察项（含定级）：
  - **High｜D1（真实产品缺陷，跨切面，A2/A3/A4/A5/A7 已同根因报告，A6 复现）**：kit `AiException` 未被宿主 `dms-app/src/main/java/com/ld/dms/app/web/GlobalExceptionHandler.java` 映射，落入 `@ExceptionHandler(Exception.class)` 转为 HTTP `500 / code=50000` 并记录 ERROR 堆栈。A6 复现路径：租户 `SUSPENDED` 后原租户登录态 `GET /api/assistant/suggestions?currentPath=/tenant/orders` → HTTP `500`（预期 `403/40302`），traceId `f0b8e64a142f443d931ceab5a01c4a2c`；同根因在错用舍入/不存在的 grantId 调 `POST /api/agent/grants/{id}/revoke` 时也表现为 `500`（正常精确 ID 路径返回 `200`）。影响：鉴权失败仍 fail-closed、无数据/堆栈泄露，但客户端错误语义退化为服务端错误并产生 ERROR 日志；A6 的 F5-5 因此 FAIL，需修复 D1 后复测。
  - **Observation｜E-ENV（环境配置问题，非产品缺陷）**：`/private/tmp/dms-aiacc/creds.env` 中 `A6_TEMP_ROLE_ID=910102`（6 位）与真库不一致；真实 `T6_TEMP_RBAC` 角色为 `tnt_role.id=9100102`（7 位），`tnt_user_role` 绑定 `acc_ai_a6_rbac(9100204) → 9100102`。首次按 env ID 调 `PUT /api/tenant/v1/roles/910102` 返回 HTTP `404 / code=40400`；按 `role_code=T6_TEMP_RBAC` 只读解析真库 ID 后，熔断 4 全部 PASS。建议 A0 修正凭据变量，避免后续复跑踩空。
  - **Observation｜O-A6-01（Low，非产品缺陷）**：DCR 只提供注册/授权撤销接口，无客户端删除或停用 API，任务创建的 `acc-a6-revoke-primary`（`dcr_2138181279658381313`）与 `acc-a6-revoke-control`（`dcr_2138181279683547137`）仍为 `agt_oauth_client.status=ACTIVE`、`dcr_registered=1`（关联 grant 已全部 `REVOKED`）；需 A10 销毁隔离库或后续补客户端管理能力。
  - **Observation｜O-A6-02（执行说明，非产品缺陷）**：首次脚本使用 JS `Number` 解析 19 位 grantId 时发生精度舍入，导致请求了不存在的 grant 并触发上述 D1 500；改用保留 JSON 原始数字文本的解析方式后，F1 正常路径 `5/5 PASS`。最终断言统计不含该中间脚本偏差。
- 剩余未完成项：
  - A6 清单无其他未执行项；待 D1 修复后定向复测 F5-5（`SUSPENDED` 租户的 `/api/assistant/suggestions` 应返回 `403/40302` 而非 `500`），并待 A10 统一清理无法经 API 删除的 2 个 `acc-a6-*` DCR 客户端行。
