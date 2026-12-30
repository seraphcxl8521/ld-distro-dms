# A8：真实浏览器应用内帮助助手双通道与 Apple HIG 视觉

## 任务元数据

- **任务编号**：A8（阶段 1 并行，优先级 P1）
- **关联 Issue / PR**：Issue #24 / Draft PR #25
- **预估完成时长**：6 分钟
- **难度评分**：3 / 4
- **委派智能体**：`codex`
- **工作树**：主工作树（只读，不开新工作树）
- **目标实例**：隔离前端 `http://127.0.0.1:18804`（代理至 `:18803`）
- **专属凭据**：读取 `/private/tmp/dms-aiacc/creds.env` 中的 `acc_ai_a8`（归属 `DEMO_TENANT`）与平台超管账号
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-acceptance.md](../2026-12-30-cxl-ai-copilot-kit-acceptance.md)

## 环境与防冲突禁令

- **只验不改源码、不提交 Git commit**；仅允许回写本 Spec 文件底部「已完成记录」。
- **绝对不动环境**：严禁启停后端/前端/容器；**必须使用独立无痕 Chromium `user-data-dir`**（如 `/private/tmp/dms-aiacc/A8/chrome-profile`），验收后删除自身创建的临时会话与截图外临时目录。

## 大范围真实浏览器验收清单

1. **租户端帮助助手入口与 Apple HIG 浅色视觉**：
   - 登录后在 `/tenant/workbench` 检查顶栏右侧存在「帮助助手」按钮；点击打开右侧抽屉（宽度 `480px–560px` 区间、浅色背景、无样式错位/水平溢出）；
   - 验证抽屉显示「离线检索模式」徽标、隐私提醒与按当前路由动态加载的推荐问题。
2. **离线 POST SSE 流式交互、站内直达与持久化**：
   - 点击推荐问题或输入业务问题（如“售后期结算挂起怎么排查”），校验网络请求为 `POST /api/assistant/chat/stream` 且请求头无 `X-Tenant-Id`、状态 `200`；
   - 校验回答气泡流式渲染出正文、可展开「引用来源」、显示已授权站内路由卡片；点击路由卡片验证正常跳转对应租户页面；
   - 点击 👍 反馈按钮，验证状态持久化；刷新页面重新打开抽屉，核验历史会话仍在列表中且点击可恢复对话记录；删除该临时会话确认从列表消失。
3. **平台端通道切换与上下文隔离**：
   - 同一浏览器上下文再登录平台端 `/platform/login` 进入 `/platform/tenants`，打开右侧帮助助手抽屉；
   - 验证展示平台受众推荐问题、不显示租户端会话历史、发起一次平台提问（如“如何停用租户”）后返回平台相关内容与 `/platform/*` 路由，随后清理平台端临时会话。
4. **零控制台错误**：
   - 全程监听 `pageerror` 与严重 `console.error`，确认 0 未捕获 JS 异常；保留关键证据截图在 `/private/tmp/dms-aiacc/A8/`（随 `A10` 清理）。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新用例，将已完成断言、截图/网络证据、发现缺陷与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Completed
- 断言统计（PASS / FAIL）：39 PASS / 1 FAIL（共 40 条断言；FAIL 为缺陷 D-A8-01：平台端路由卡片混入 `/tenant/*`）
- 已完成检查与证据：
  - 环境与脚本：Playwright + 本机 Chrome headless `1440×900`，独立 `user-data-dir=/private/tmp/dms-aiacc/A8/chrome-profile`（运行前后删除）；命令 `node /private/tmp/dms-aiacc/A8/run-a8.cjs`，输出 `SUMMARY pass=39 fail=1 assertions=40`（日志 `run-a8.log`、结构化证据 `result.json` 均在 `/private/tmp/dms-aiacc/A8/`）。
  - 租户入口与视觉（A8-01~A8-11）：登录 `acc_ai_a8` 进入 `/tenant/workbench`；顶栏右侧存在「帮助助手」按钮（观测 `x=897, y=12, 112×32, vw=1440`）；点击打开右侧抽屉 `width=520px`（x=920..1440）；面板底色 `rgb(245,245,247)`（亮度 0.961），顶栏/抽屉 `rgb(255,255,255)`，5 个分区均在抽屉边界内且 doc/panel/drawer scrollWidth==clientWidth 无水平溢出；显示「帮助助手」标题、「离线检索模式」徽标、隐私提醒“请勿输入客户手机号、身份证号等敏感信息”；`GET /api/assistant/suggestions?currentPath=%2Ftenant%2Fworkbench` 返回 200、`mode=offline`、5 条工作台推荐问题（含“工作台上的待处理事项分别代表什么？”）。
  - 离线 POST SSE（A8-12~A8-19）：输入“售后期结算挂起怎么排查”发起 `POST /api/assistant/chat/stream`，状态 200、`Content-Type: text/event-stream`；SSE 事件 `meta:1, delta:1, references:1, routes:1, done:1`；请求头无 `x-tenant-id`，`Accept: text/event-stream`，Authorization 与租户 Token 匹配，请求体 `currentPath:/tenant/workbench`；DOM 回答正文由 0→685 字符流式渲染，最终无错误、无 typing 残留、内容含“售后期/结算挂起/逆向订单”；展开「参考来源（3）」列出 3 条手册条目；3 张路由卡片均为 `/tenant/*`（`/tenant/order-items`、`/tenant/orders`、`/tenant/reverse-orders`）。
  - 反馈持久化与历史恢复（A8-20~A8-25）：点击 👍 → `POST /api/assistant/messages/{id}/feedback` 200（`feedback:"UP"`），aria-label 由“点赞”变“已点赞”、class 含 `active`、提示“感谢您的认可”；`GET /api/assistant/sessions` 返回 1 条会话/2 条消息，会话详情助手消息 `feedback:"UP"`；DB `ai_assistant_message` 中助手消息 `feedback=UP`。刷新页面重开抽屉，历史会话仍在且标题为“售后期结算挂起怎么排查”；点击恢复用户问题、685 字回答、已点赞态、3 张路由卡片与来源。
  - 站内直达与动态推荐（A8-26~A8-27）：点击“订单行明细”路由卡片后抽屉关闭，URL 由 `/tenant/workbench` 跳为 `/tenant/order-items`，页面标题“订单行明细”；重开抽屉触发 `GET /suggestions?currentPath=%2Ftenant%2Forder-items` 200，推荐问题切换为订单域问题（与工作台列表不同）。
  - 平台端隔离（A8-28~A8-34）：同一浏览器上下文并存 `dms_tenant_token` 与 `dms_platform_token` 登录平台进入 `/platform/tenants`；抽屉推荐问题为平台受众 4 条（“怎么开通一个新租户？”等，无工作台问题）；历史弹窗显示“暂无历史会话”（此时 API 租户端 1 条、平台端 0 条）；平台提问“如何停用租户”走 `POST /chat/stream` 200/`text/event-stream`，无 `x-tenant-id`，Authorization 匹配平台 Token 且不匹配租户 Token，回答为平台治理手册内容（路由卡片见 D-A8-01）。
  - 清理与零错误（A8-35~A8-40）：平台端与租户端临时会话均通过历史弹窗删除，DELETE 200、列表显示“暂无历史会话”、`GET /api/assistant/sessions` 返回 0 条；DB `ai_assistant_session` 对应行已软删除（租户会话 `2138183232861868033 deleted_at=2026-12-30 16:00:11.392`，平台会话 `2138183268433760258 deleted_at=2026-12-30 15:59:52.622`），清理后 `SELECT COUNT(*) FROM ai_assistant_session WHERE deleted_at IS NULL` = 0；全程 `pageerror=0`、`console.error=0`。
  - 截图（`/private/tmp/dms-aiacc/A8/`）：`01-tenant-workbench.png`、`02-tenant-assistant-drawer.png`、`03-tenant-assistant-answer.png`、`04-route-after-card.png`、`05-tenant-feedback-up.png`、`06-tenant-history-after-reload.png`、`08-platform-assistant-drawer.png`、`09-platform-history-empty.png`、`10-platform-assistant-answer.png`、`11-platform-session-deleted.png`、`12-tenant-session-deleted.png`、`13-platform-answer-route-cards.png`、`14-platform-tenant-card-click-result.png`。
- 发现缺陷与观察项（含定级）：
  - **D-A8-01（Medium）**：平台端帮助助手回答的路由卡片混入不可用的租户端 `/tenant/*` 路由。提问“如何停用租户”返回 5 张卡片：`平台管理员 /platform/admins`、`租户管理 /platform/tenants`、`结算账户 /tenant/settlement/accounts`、`提现申请 /tenant/settlement/withdrawals`、`运营账号 /tenant/system/users`（证据：`result.json` A8-33、截图 `10-platform-assistant-answer.png`、`13-platform-answer-route-cards.png`）。影响补充复现（`run-impact.cjs`、`impact-result.json`）：仅持有平台 Token 的干净上下文中点击「结算账户 /tenant/settlement/accounts」→ 跳转 `http://127.0.0.1:18804/tenant/login?redirect=/tenant/settlement/accounts`（页面标题“租户端登录”，截图 `14-platform-tenant-card-click-result.png`）。根因线索：`DmsPrincipalResolver.resolvePlatform()` 设置 `superScope=true`，kit `KnowledgeSearchService.routeVisible` 对 `superScope` 直接放行全部路由而未按 audience 过滤。待修复后定向复测。
  - 观察项（非缺陷）：① 规格写“引用来源”，UI 实际标签为“参考来源（N）”，语义等价；② 离线 BM25 问答 SSE 仅 1 个 `delta` 事件整段下发，DOM 一次由 0→685，POST SSE 传输与渲染正常但未观察到逐段增量；③ 会话删除为软删除（`deleted_at` 置位、消息行保留），与持久层实现一致；④ 环境问题（非产品缺陷，已由协调者解决）：初始 `:18804` 浏览器登录经 Vite 代理到 `:18803` 时被 Spring CORS 以 `403 Invalid CORS request` 拒绝（`backend.main.env` 未设置 `DMS_CORS_ALLOWED_ORIGIN_PATTERNS`，prod 默认拒绝跨域；curl 带 `Origin: http://127.0.0.1:18804` → 403，`Origin: http://127.0.0.1:18803` → 200），本机 8080 反向代理剥离 Origin 后复测 `login_with_origin_18804=200`，已完成全部浏览器断言。
- 剩余未完成项：无（A8 清单 4 大项 40 条断言均已执行）；仅 D-A8-01 待研发修复后做定向复测。
