# A9：真实浏览器 OAuth 授权页、已授权应用与操作日志筛选

## 任务元数据

- **任务编号**：A9（阶段 1 并行，优先级 P1）
- **关联 Issue / PR**：Issue #24 / Draft PR #25
- **预估完成时长**：6 分钟
- **难度评分**：3 / 4
- **委派智能体**：`codex`
- **工作树**：主工作树（只读，不开新工作树）
- **目标实例**：隔离前端 `http://127.0.0.1:18804`（代理至 `:18803`）
- **专属凭据**：读取 `/private/tmp/dms-aiacc/creds.env` 中的 `acc_ai_a9`（归属 `DEMO_TENANT`）与平台超管账号
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-acceptance.md](../2026-12-30-cxl-ai-copilot-kit-acceptance.md)

## 环境与防冲突禁令

- **只验不改源码、不提交 Git commit**；仅允许回写本 Spec 文件底部「已完成记录」。
- **绝对不动环境**：严禁启停后端/前端/容器；**必须使用独立无痕 Chromium `user-data-dir`**（如 `/private/tmp/dms-aiacc/A9/chrome-profile`）；DCR 客户端带 `acc-a9-` 前缀。

## 大范围真实浏览器验收清单

1. **前置注册 1 个临时 localhost 客户端**：
   - 先通过 `POST http://127.0.0.1:18804/oauth/register` 注册客户端 `acc-a9-browser-client`（`redirect_uri: http://127.0.0.1:19998/cb`），构造带 PKCE S256 的 `/oauth/authorize` 授权链接。
2. **未登录回跳与仅平台登录拦截**：
   - 未登录状态打开授权链接（后端 302 到 `/oauth/consent?...`），验证前端正确渲染并引导至 `/tenant/login?redirect=...`；
   - 测试仅登录平台端（不登录租户端）直接打开 `/oauth/consent?...`，验证页面明确提示需使用租户运营账号登录，绝不错误透传平台 Token。
3. **`/oauth/consent` 业务域裁剪与授权提交**：
   - 登录 `acc_ai_a9` 回跳至 `/oauth/consent?...`，校验页面展示应用名称、当前租户名、只读权限声明（`dms:l1:read`）及 5 个中文业务域多选框（Apple HIG 浅色卡片）；
   - 取消勾选部分域（如仅留 `分销商管理` + `订单与售后`），点击「同意授权」，截获重定向 URL 中的 `code` 与 `state`，用 PKCE 换取 Access Token 并触发 1 次 `/mcp` `tools/call` 产生审计记录。
4. **`/tenant/profile/agent-grants` 已授权 AI 应用管理**：
   - 从顶栏账号下拉菜单点击「已授权 AI 应用」（确认左侧主菜单不冗余展示，且平台端下拉菜单无此项）；
   - 验证列表展示 `acc-a9-browser-client`、对应业务域中文标签、状态 `ACTIVE` 与最近使用时间（同时如实记录已知观察项：管理员视角 `owner` 列当前显示情况）；
   - 点击「撤销」→ 弹出二次确认框 → 取消不发请求 → 再次确认后撤销成功、状态立即更新为 `REVOKED`。
5. **操作日志 `agent` 通道筛选**：
   - 打开 `/tenant/system/audit-logs`，通道下拉选择「外部智能体（`agent`）」筛选，确认展示上述工具调用与授权撤销审计记录，全程 0 `pageerror`。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新用例，将已完成断言、截图/网络证据、发现缺陷与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Completed
- 断言统计（PASS / FAIL）：21 PASS / 1 FAIL（共 22 条断言；唯一 FAIL 为步骤 4「再次确认后撤销成功、状态立即更新为 REVOKED」）
- 已完成检查与证据：
  1. **临时客户端注册与授权链接（PASS）**：`POST http://127.0.0.1:18804/oauth/register` → HTTP 201，`client_name=acc-a9-browser-client`、`client_id=dcr_2138182308852502529`、`redirect_uris=["http://127.0.0.1:19998/cb"]`、`token_endpoint_auth_method=none`；`GET /oauth/authorize?...code_challenge_method=S256` → HTTP 302，`Location: /oauth/consent?...` 完整保留授权参数。
  2. **未登录回跳（PASS）**：独立无痕 Chromium（`user-data-dir=/private/tmp/dms-aiacc/A9/chrome-profile`）打开授权链接，最终 URL 为 `/tenant/login?redirect=%2Foauth%2Fconsent%3F...`，标题「租户运营后台」，登录表单可见；截图 `/private/tmp/dms-aiacc/A9/artifacts/01-unauth-redirect-login.png`。
  3. **仅平台登录拦截（PASS）**：平台管理员登录后直接打开 `/oauth/consent?...`，标题「请使用租户运营账号登录」，正文含「当前仅检测到平台端登录，外部智能体授权仅面向租户运营账号，不会使用平台 Token。」；`localStorage` 仅 `dms_platform_token`；期间 0 次 `/api/agent/oauth/consent-context` 或 `/api/agent/grants` 请求；平台端账号下拉为 `["修改密码","退出登录"]`，无「已授权 AI 应用」；截图 `/private/tmp/dms-aiacc/A9/artifacts/03-platform-only-consent-blocked.png`、`/private/tmp/dms-aiacc/A9/artifacts/02-platform-dropdown.png`。
  4. **租户登录回跳与授权页渲染（PASS）**：`acc_ai_a9`（`DEMO_TENANT`）登录后回跳 `/oauth/consent?...` 成功；页面显示请求应用 `acc-a9-browser-client（dcr_2138182308852502529）`、当前租户 `领克汽车示范4S店`、权限标签 `L1 只读洞察`、只读声明「仅限 dms:l1:read 只读洞察，不可执行任何业务修改，敏感个人信息将强制脱敏」及 5 个中文业务域多选框（分销商 distributor / 订单 order / 分润 commission / 结算 settlement / 系统 system，默认 5/5 选中）；卡片计算样式背景 `rgb(255,255,255)`、圆角 `14px`、边框 `1px solid rgb(229,229,234)`、页面背景 `rgb(245,245,247)`（Apple HIG 浅色卡片）；截图 `/private/tmp/dms-aiacc/A9/artifacts/04-consent-page.png`、`/private/tmp/dms-aiacc/A9/artifacts/19-consent-scope-tag.png`。
  5. **业务域裁剪、授权提交与 PKCE 换取 Token（PASS）**：取消勾选 `分润/结算/系统` 后提示「已选择 2 / 5 个业务域」，仅留 `分销商 distributor` 与 `订单 order`；点击「同意授权」截获回调 `http://127.0.0.1:19998/cb?code=...&state=state-a9-4eeb...`，`state` 与请求一致；随后以 PKCE `S256` 调 `POST /oauth/token` → HTTP 200、`Cache-Control: no-store`、`token_type=Bearer`、`scope=dms:l1:read`、`expires_in=3600`，返回 Access Token（`已脱敏，不记录明文`）与 Refresh Token；截图 `/private/tmp/dms-aiacc/A9/artifacts/10-consent-selected-2of5.png`。注：首次脚本从同意到换码间隔 66s，超过后端 `AUTH_CODE_TTL=60s` 返回 400 `invalid_grant`（脚本时序问题，非产品缺陷），重试在 159ms 内完成即 200。
  6. **`/mcp` `tools/call` 与审计落库（PASS）**：携带 Access Token 调 `POST /mcp` `tools/call` `dms_search_distributors` `{"page":1,"size":1}` → HTTP 200，`isError=false`，返回真实脱敏数据（`total=20`，首条 `mobileMasked=138****0020`），响应未回显 Token；`cmn_audit_log` 产生 `channel=agent`、`operator_id=900107`、`action=AGENT_TOOL_DMS_SEARCH_DISTRIBUTORS`、`target_type=AGENT_TOOL`、`result=SUCCESS`、`detail=clientId=dcr_2138182308852502529 ... args={"page":1,"size":1}`。
  7. **「已授权 AI 应用」入口、列表与观察项（PASS）**：租户端顶栏账号下拉含 `["修改密码","已授权 AI 应用","退出登录"]`，点击后进入 `/tenant/profile/agent-grants`；左侧主菜单文本不含「已授权 AI 应用」；列表行展示 `所属账号=-`、`应用名称=acc-a9-browser-client`、`客户端 ID=dcr_2138182308852502529`、`已授权业务域=分销商、订单`、`授权时间=2026-12-30 16:00:12`、`最近调用时间=2026-12-30 16:00:12`（已由「尚未调用」更新）、`过期时间=2027-01-29 16:00:12`、`状态=生效中`（`ACTIVE` 的中文状态标签）、`操作=撤销授权`；管理员视角「所属账号」列本租户全部行均为 `-`（后端 `GrantView` 未返回 owner 字段，前端回退 `-`）；截图 `/private/tmp/dms-aiacc/A9/artifacts/12-agent-grants-ours-active.png`、`/private/tmp/dms-aiacc/A9/artifacts/11-tenant-dropdown.png`。
  8. **撤销二次确认与取消（PASS）**：点击行内「撤销授权」弹出确认框，文案「确认撤销「acc-a9-browser-client」的授权吗？撤销后该应用持有的访问令牌与刷新令牌将立即失效。」；点击「取消」后 `POST .../revoke` 请求数 = 0，行仍为「生效中」且按钮仍在；截图 `/private/tmp/dms-aiacc/A9/artifacts/13-revoke-dialog.png`。
  9. **浏览器确认撤销（FAIL）**：再次点击「撤销授权」并确认，浏览器实际请求 `POST http://127.0.0.1:18804/api/agent/grants/2138183355545260000/revoke`（授权真实 ID 为 `2138183355545260034`，前端 JS 解析 JSON number 丢失精度）→ HTTP 500，响应 `{"code":50000,"message":"服务内部错误","traceId":"92d95b3062324113ae2e3f3d8d4183fc"}`，页面 toast「服务内部错误」，行仍「生效中」；截图 `/private/tmp/dms-aiacc/A9/artifacts/16-revoke-ui-after-confirm-failed.png`、证据 `/private/tmp/dms-aiacc/A9/artifacts/step4-revoke-ui-confirm-failed.json`、`/private/tmp/dms-aiacc/logs/main.log`（traceId `92d95b3062324113ae2e3f3d8d4183fc`：`AiException: Agent grant not found`）。
  10. **撤销失败后的后端对照验证（PASS，并完成清理）**：以租户 Token 调精确 ID `POST /api/agent/grants/2138183355545260034/revoke` → HTTP 200，`data.status=REVOKED`、`revokedAt=2026-12-30 16:02:58`；DB `agt_oauth_grant` 行 `status=REVOKED`、`revoked_at=2026-12-30 16:02:58.832`；刷新 `/tenant/profile/agent-grants` 后行显示「已撤销」且无撤销按钮（截图 `/private/tmp/dms-aiacc/A9/artifacts/17-agent-grants-after-api-revoke.png`）；用旧 Access Token 再调 `/mcp` → HTTP 401 `{"error":"invalid_token"}`。`ai_assistant_session` 中 `tenant_id=1,user_id=900107` 记录数 0（未创建会话）；DCR 客户端 `acc-a9-browser-client`（`dcr_2138182308852502529`）无公开删除 API，保留于 `agt_oauth_client`（`tenant_id=NULL`，待 A10 销毁环境）。
  11. **操作日志 `agent` 通道筛选（PASS）**：打开 `/tenant/system/audit-logs`，渠道下拉选项 `["租户后台","分销商端","外部智能体"]`，选择「外部智能体」并点击「查询」→ `GET /api/tenant/v1/audit-logs?channel=agent&sortBy=createdAt&sortDir=DESC&pageNo=1&pageSize=20&withTotal=false` HTTP 200；表格展示（`渠道=外部智能体`、`操作人 ID=900107`、`结果=成功`）：`AGENT_GRANT_REVOKED`（对象类型 `OAUTH_GRANT`、对象 ID `2138183355545260034`、2026-12-30 16:02:58）与 `AGENT_TOOL_DMS_SEARCH_DISTRIBUTORS`（对象类型 `AGENT_TOOL`、2026-12-30 16:00:12、`args={"page":1,"size":1}`）；截图 `/private/tmp/dms-aiacc/A9/artifacts/18-audit-logs-agent.png`、证据 `/private/tmp/dms-aiacc/A9/artifacts/step5-audit-filter.json`。
  12. **`pageerror` 全程监测（PASS）**：独立无痕 Chromium 监听 `pageerror` 与 `console.error`，覆盖授权页、已授权 AI 应用页、操作日志页及筛选查询：`pageErrors=[]`、`consoleErrorsCount=0`；证据 `/private/tmp/dms-aiacc/A9/artifacts/final-pageerror-pass.json`、`/private/tmp/dms-aiacc/A9/artifacts/step4-revoke-ui-confirm-failed.json`、`/private/tmp/dms-aiacc/A9/artifacts/step5-audit-filter.json`。
- 发现缺陷与观察项（含定级）：
  - **High（真实产品缺陷，A9 新增）**：`/tenant/profile/agent-grants`「撤销授权」确认后必失败。根因：后端 `OAuthModels.GrantView.id` 以 JSON number 返回雪花 ID `2138183355545260034`（> `Number.MAX_SAFE_INTEGER` `9007199254740991`），前端 `JSON.parse` 精度丢失为 `2138183355545260000`，`revokeAgentGrant(row.id)` 请求错误路径 `/api/agent/grants/2138183355545260000/revoke` → 后端 `AiException.notFound`；浏览器端用户无法撤销任何已授权 AI 应用（安全回收控制失效）。证据：`/private/tmp/dms-aiacc/A9/artifacts/step4-revoke-ui-confirm-failed.json`、`/private/tmp/dms-aiacc/A9/artifacts/16-revoke-ui-after-confirm-failed.png`、`/private/tmp/dms-aiacc/logs/main.log`（traceId `92d95b3062324113ae2e3f3d8d4183fc`）。建议：`GrantView.id` 以字符串序列化（或前端以字符串/BigInt 处理雪花 ID），并同步核查其他雪花 ID 视图。
  - **High（关联已知 D1，A3/A4 已记）**：`AiException` 被宿主 `GlobalExceptionHandler` 兜底为 HTTP 500 / `code=50000`「服务内部错误」，而非 404/403/400；本例中使错误 ID 的撤销请求返回 500、toast 提示误导。证据：同上 traceId `92d95b3062324113ae2e3f3d8d4183fc`。
  - **Observation（Low/文案一致性）**：授权页业务域标签由前端 `AGENT_DOMAIN_LABELS` 覆盖后端 `resourceScopeOptions.label`，页面渲染 `分销商/订单/分润/结算/系统`，后端返回 `分销商/订单与售后/分润/结算与提现/系统与集成`（Spec 示例为「分销商管理/订单与售后」）；提交的 domain 值（`distributor`、`order`）正确，仅中文文案不一致，建议统一。
  - **Observation（Low/UX）**：`/tenant/profile/agent-grants` 表格在 1440×900 视口宽度溢出（`scrollWidth=1370` > `clientWidth=1145`），「状态」列位于 x=1418，默认被右侧固定「操作」列遮挡，需横向滚动可见（滚动后正确显示「生效中/已撤销」；证据 `/private/tmp/dms-aiacc/A9/artifacts/layout-grants-table.json`、`/private/tmp/dms-aiacc/A9/artifacts/21-grants-scrolled-right.png`）。
  - **Observation（已知，规格要求记录）**：管理员视角「所属账号」列显示 `-`（后端 `GrantView` 无 owner 字段，前端 `grantOwnerLabel` 回退 `-`）。
- 剩余未完成项：无（A9 清单全部执行；FAIL 项为真实产品缺陷，未修改产品代码，交由主任务汇总与后续修复复测）。
