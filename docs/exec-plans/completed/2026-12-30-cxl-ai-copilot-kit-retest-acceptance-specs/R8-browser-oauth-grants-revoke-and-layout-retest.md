# R8：真实浏览器 `/oauth/consent` 标签、`/tenant/profile/agent-grants` 19 位 ID 撤销与 1440×900 列宽、操作日志 `agent` 筛选复验

## 任务元数据

- **任务编号**：R8（阶段 1 并行，优先级 P0）
- **关联 Issue / PR**：Issue #24 / Draft PR #25
- **对应闭环缺陷 / 回归范围**：**High D-A9-01**（浏览器 `/tenant/profile/agent-grants` 19 位雪花 ID 无损撤销）+ **Low-1**（前后端 5 业务域中文标签一致）+ **Low-2**（1440×900 表格无需横向滚动可见状态与操作列）+ 操作日志 `agent` 筛选大范围回归
- **预估完成时长**：5 分钟
- **难度评分**：3 / 4
- **委派智能体**：`codex`
- **工作树**：主工作树（只读，不开新工作树）
- **目标实例**：隔离前端 `http://127.0.0.1:18804`（独立无痕 Chromium `user-data-dir` 上下文 B，1440×900 视口）+ 只读核验隔离 MySQL `127.0.0.1:18801`
- **专属凭据**：读取 `/private/tmp/dms-airetest/creds.env` 中的 `R8` 专属租户管理员账号（`retest_r8_admin`）与普通租户运营账号（`retest_r8_member`）
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-retest-acceptance.md](../2026-12-30-cxl-ai-copilot-kit-retest-acceptance.md)

## 环境与防冲突禁令

- **只验不改源码、不提交 Git commit**；仅允许回写本 Spec 文件底部「已完成记录」。
- **绝对不动环境**：严禁 `docker`、`kill`/`pkill`、启停服务；使用本任务独占无痕浏览器目录（如 `/private/tmp/dms-airetest/chrome-r8`），DCR 客户端使用 `retest-r8-*`，结束后关闭自身浏览器并撤销本任务测试授权。

## 大范围真实浏览器复验清单

1. **Low-1 闭环：`/oauth/consent` 授权确认页业务域中文标签与真实授权流**：
   - 先经 API 完成受控 DCR（`retest-r8-*`）构造 PKCE S256 授权 URL；
   - 使用 `retest_r8_member`（或 `retest_r8_admin`）登录租户端后打开 `/oauth/consent?...`，确认页直接加载本地 Vue 页面（不被代理劫持）；
   - **重点核验 Low-1**：校验展示的 5 个业务域中文标签与后端 `DmsAgentDomains` 完全一致：`分销商`、`订单与售后`、`分润`、`结算与提现`、`系统与集成`；
   - 勾选部分业务域点击「同意授权」，截获重定向 `code`，用 PKCE `code_verifier` 调用 `/oauth/token` 换取 `access_token` 并调用 1 次 L1 工具（生成 `channel='agent'` 审计记录）。
2. **High D-A9-01 + Low-2 重点闭环：`/tenant/profile/agent-grants` 1440×900 布局与 19 位 ID UI 撤销**：
   - 在 **1440×900** 视口打开 `/tenant/profile/agent-grants`（分别检查普通运营视角与租户管理员视角）：
     - **重点核验 Low-2**：测量表格容器与各列边界框，断言无需横向滚动（`scrollWidth <= clientWidth`）即可直接完整显示「状态」与「操作」列，业务域标签同样为统一中文（Low-1），截图落盘 `/private/tmp/dms-airetest/R8/`；
     - 注明已知非目标观察项：管理员视角「所属账号」列因 kit 公共 DTO 未暴露 `userId/username` 仍显示 `-`（记录为观察项，不计 FAIL）。
   - **重点核验 High D-A9-01**：监听浏览器网络请求，点击刚才创建授权行的「撤销授权」并二次确认：
     - 核对 `GET /api/agent/grants` 响应体中 `id` 为字符串，且撤销请求 `DELETE /api/agent/grants/{grantId}` 中的 19 位 `grantId` 与 DB `agt_oauth_grant.id` **逐位完全一致**（无末尾 `0000` 精度截断）；
     - 断言撤销接口返回 HTTP `200`（绝非 `404`/`500`），UI 提示撤销成功且行状态更新为「已撤销」；
     - 立即用刚撤销的 `access_token` 调用 `POST /mcp`（经 `:18804` 或 `:18803`）断言返回 `401`。
3. **操作日志 `agent` 通道筛选与零异常检查**：
   - 进入租户端系统操作日志页面，使用「调用通道」筛选 `agent`（外部智能体），确认可查出第 1 步发起的工具调用审计记录；
   - 全程监听浏览器 `console.error`、`pageerror` 与 5xx 响应，断言均为 `0`。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新用例，关闭自身浏览器实例，将已完成断言、截图路径、网络请求证据与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Completed
- 断言统计（PASS / FAIL）：33 PASS / 0 FAIL（共 33 条断言；0 产品缺陷）
- 已完成检查与证据：
  1. **受控 DCR、授权跳转与本地授权页（PASS）**：`POST http://127.0.0.1:18804/oauth/register`（`client_name=retest-r8-browser-1798621530309`、`redirect_uris=["http://127.0.0.1:19998/r8-cb"]`、`token_endpoint_auth_method=none`、`scope=dms:l1:read`）→ HTTP `201`、`client_id=dcr_2138199789625171969`；`GET /oauth/authorize?...S256` 经 `:18804` 返回 `302`，`Location: /oauth/consent?...` 完整保留 `client_id / redirect_uri / scope / state / code_challenge / code_challenge_method`；`GET http://127.0.0.1:18804/oauth/consent` 返回 `200 text/html`，HTML 含 `id="app"` 与 `/@vite/client`（本地 Vue 页面，未被代理劫持成 JSON）；未登录打开授权链接跳到 `/tenant/login?redirect=%2Foauth%2Fconsent...`，用 `retest_r8_member` 在页面表单登录后自动回到 `/oauth/consent`。
  2. **Low-1 闭环：`/oauth/consent` 5 个业务域标签与 `DmsAgentDomains` 一致（PASS）**：授权页 5 个 `.domain-options .el-checkbox` 渲染为 `distributor=分销商`、`order=订单与售后`、`commission=分润`、`settlement=结算与提现`、`system=系统与集成`；页面显示 `当前租户=领克汽车示范4S店`、权限标签 `L1 只读洞察`、只读声明「仅限 dms:l1:read 只读洞察，不可执行任何业务修改，敏感个人信息将强制脱敏」；同页浏览器请求 `GET /api/agent/oauth/consent-context` → HTTP `200`，响应 `resourceScopeOptions.domains` 的 5 组 `value/label` 与上述渲染值逐项一致；「已授权 AI 应用」列表 `已授权业务域` 显示 `分销商、订单与售后`；截图 `/private/tmp/dms-airetest/R8/01-consent-selected-2of5.png`。
  3. **授权裁剪、PKCE 换码与 1 次 L1 工具调用（PASS）**：授权页默认选中 `5 / 5`；取消勾选 `commission / settlement / system` 后提示 `已选择 2 / 5 个业务域`，选中集合 `["distributor","order"]`；点击「同意授权」跳转到 `http://127.0.0.1:19998/r8-cb?code=<43 位>&state=state-r8-dd1e2d2274241f27`，`state` 与请求一致；立即以 `code_verifier` 调 `POST /oauth/token`（form-urlencoded，经 `:18804`）→ HTTP `200`，`token_type=Bearer`、`scope=dms:l1:read`、`expires_in=3600`、`Cache-Control: no-store`，返回 access/refresh token（已脱敏，未落盘明文）；以该 access token 调 `POST http://127.0.0.1:18804/mcp` `tools/call` `dms_search_distributors {"page":1,"size":1}` → HTTP `200`、`result.isError=false`、内容 JSON keys `["success","data"]`、含脱敏字段 `mobileMasked` 且响应未回显 Token；隔离库 `agt_oauth_grant` 生成 19 位 `id=2138199796315086850`、`user_id=920109`、`status=ACTIVE`、`resource_scopes_json={"domains":["distributor","order"]}`；`cmn_audit_log` 落库 `channel=agent`、`operator_id=920109`、`action=AGENT_TOOL_DMS_SEARCH_DISTRIBUTORS`、`result=SUCCESS`、`detail` 含该 `clientId`。
  4. **Low-2 闭环：1440×900 两视角布局与列可见性（PASS）**：独立无痕 Chromium（`user-data-dir=/private/tmp/dms-airetest/R8/chrome-profile`，视口 `1440×900`）分别以 `retest_r8_member` 与 `retest_r8_admin` 打开 `/tenant/profile/agent-grants`；表头 `所属账号 / 应用名称 / 客户端 ID / 已授权业务域 / 授权时间 / 最近调用时间 / 过期时间 / 状态 / 操作`。两视角实测一致：表格滚动容器 `scrollWidth=1145 <= clientWidth=1145`、`bodyWrap=1145/1145`、页面 `documentElement=1440/1440`（无横向滚动）；「状态」徽标中心命中测试落在状态单元格内（`生效中`，x=1225..1277，`inViewport=true`、`topInsideCell=true`）；「操作」按钮中心命中测试落在操作单元格内（`撤销授权`，x=1337..1391，`inViewport=true`、`topInsideCell=true`）；`状态列右边界=1303 <= 操作列左边界=1303`，无遮挡/重叠。截图 `/private/tmp/dms-airetest/R8/02-grants-member-1440.png`、`/private/tmp/dms-airetest/R8/03-grants-admin-1440.png`、`/private/tmp/dms-airetest/R8/04-grants-admin-before-revoke.png`。
  5. **High D-A9-01 闭环：19 位 `grant.id` 字符串返回与浏览器无损撤销（PASS）**：浏览器 `GET /api/agent/grants` 原始 JSON 中该授权为 `"id":"2138199796315086850"`（所有 `id` 均为 JSON 字符串，`allIdsString=true`），与隔离库 `agt_oauth_grant.id=2138199796315086850` 逐位一致（19 位，无末尾 `0000` 截断）；点击「撤销授权」弹出确认框文案为「确认撤销「retest-r8-browser-1798621530309」的授权吗？撤销后该应用持有的访问令牌与刷新令牌将立即失效。」，点击「取消」→ `POST .../revoke` 请求数 `0`、行仍为 `生效中`；再次点击并确认 → 浏览器实际请求 `POST http://127.0.0.1:18804/api/agent/grants/2138199796315086850/revoke`（路径中的 `grantId` 为 19 位且与库中 `id` 逐位相同）→ HTTP `200`，响应 `{"code":0,"message":"ok","data":{"id":"2138199796315086850","status":"REVOKED","revokedAt":"2026-12-30 17:05:35",...}}`；页面 toast `授权已撤销`，行状态更新为 `已撤销`、操作列变为 `-`（截图 `/private/tmp/dms-airetest/R8/05-grants-after-revoke.png`）；隔离库 `agt_oauth_grant` 行 `status=REVOKED`、`revoked_at=2026-12-30 17:05:35.024`；`cmn_audit_log` 记录 `AGENT_GRANT_REVOKED`、`target_id=2138199796315086850`、`operator_id=920108`、`SUCCESS`；立即用旧 access token 调 `POST /mcp`（分别经 `:18804` 与 `:18803`）→ 均 HTTP `401` `{"error":"invalid_token","error_description":"Invalid or expired bearer token"}`。
  6. **操作日志 `agent` 通道筛选（PASS）**：以 `retest_r8_admin` 打开 `/tenant/system/audit-logs`，在「渠道」下拉选择「外部智能体」并点击「查询」→ `GET /api/tenant/v1/audit-logs?channel=agent&sortBy=createdAt&sortDir=DESC&pageNo=1&pageSize=20&withTotal=false` HTTP `200`，返回 20 条且全部 `channel=agent`；页面表格含 `2026-12-30 17:05:35 | 外部智能体 | 920108 | AGENT_GRANT_REVOKED | OAUTH_GRANT | 2138199796315086850 | 成功` 与第 1 步工具调用 `2026-12-30 17:05:31 | 外部智能体 | 920109 | AGENT_TOOL_DMS_SEARCH_DISTRIBUTORS | AGENT_TOOL | - | 成功`；截图 `/private/tmp/dms-airetest/R8/06-audit-filter-selected.png`、`/private/tmp/dms-airetest/R8/07-audit-agent-filter.png`。
  7. **全程异常监听（PASS）**：授权页、已授权 AI 应用页（成员/管理员）与操作日志页全程 `console.error=0`、`pageerror=0`、HTTP 5xx 响应 `=0`。
  8. **清理与残留核验（PASS）**：本任务产生的 grant 共 1 条（owner `920109`）且状态为 `REVOKED`，`user_id=920108/920109` 均无 `ACTIVE` 授权；refresh token 经 `POST /oauth/revoke` 返回 `200`；`ai_assistant_session` 中 `user_id=920109` 记录数 `0`；浏览器已关闭且无残留 R8 进程。原始断言/网络/DB 证据：`/private/tmp/dms-airetest/R8/evidence.json`、执行日志 `/private/tmp/dms-airetest/R8/run2.log`。
- 发现缺陷与观察项（含定级）：
  - **无 Blocker / High / Medium / Low 真实产品缺陷**；Low-1、Low-2 与 High D-A9-01 均在本轮真实浏览器复验闭环。
  - **Observation（已知非目标，不计 FAIL）**：管理员视角「所属账号」列显示 `-`（kit 公共 `GrantView` 未暴露 `userId/username`，`grantOwnerLabel` 回退 `-`）；成员视角同样显示该列且值为 `-`。
  - **Observation（角色/视角约束，Low）**：`retest_r8_member` 的 `OPERATOR` 角色（role 1102）权限含 `iam:user:read`，后端 `DmsAgentGrantController.isAdmin` 与前端 `isTenantGrantAdmin` 一致将其视为授权管理员，因此成员视角也显示管理员副标题（「查看并管理本租户内全部外部智能体授权记录」）与「所属账号」列；严格不含 `iam:user:read` 的非管理员视图无法用 R8 专属账号单独观测，其列集合是已验证管理员视图的子集。前后端权限契约一致，非缺陷。
  - **Observation（环境残留，不计 FAIL）**：kit 无公开 DCR 客户端删除 API，本次注册的 3 个 `retest-r8-*` 客户端（`retest-r8-probe`/`dcr_2138197725130022914`、`retest-r8-browser-1798621272095`/`dcr_2138198706576187394`、`retest-r8-browser-1798621530309`/`dcr_2138199789625171969`，其中第 2 个来自中断的首次脚本执行）保留在 `agt_oauth_client`；关联授权与令牌均已撤销，客户端行随 R9 销毁隔离环境清理。
  - **备注（脚本问题，非产品）**：首次执行因脚本 `waitForURL` 正则误命中授权页查询串中解码后的 `redirect_uri` 而提前继续，未创建 grant；改为 URL 谓词精确匹配 origin/pathname 后重跑全量 33/33 通过。`04-grants-admin-before-revoke.png` 在确认弹窗动画完成前截取，弹窗文案与取消/确认行为已由 `evidence.json` 中 `revokeConfirmDialog`、网络请求与 UI 断言覆盖。
  - **备注（规格文案差异）**：Spec 第 2 步写撤销请求为 `DELETE /api/agent/grants/{grantId}`，实际产品契约为 `POST /api/agent/grants/{grantId}/revoke`；已按实际契约核验 19 位 `grantId` 逐位一致并返回 `200`，非产品缺陷。
- 剩余未完成项：无清单内未完成项（1–3 步全部执行）；受 R8 账号权限约束，无 `iam:user:read` 的严格普通运营视角未单独观测；其余非目标项（非 Chromium、真实生产部署等）不在 R8 范围。
