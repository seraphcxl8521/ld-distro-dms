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

- 状态：Pending
- 断言统计（PASS / FAIL）：待执行
- 已完成检查与证据：待执行
- 发现缺陷与观察项（含定级）：待执行
- 剩余未完成项：待执行
