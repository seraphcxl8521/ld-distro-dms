# R7：真实浏览器帮助助手双通道受众隔离（平台 0 `/tenant/*` 路由卡片）、离线 SSE 与 HIG 复验

## 任务元数据

- **任务编号**：R7（阶段 1 并行，优先级 P0）
- **关联 Issue / PR**：Issue #24 / Draft PR #25
- **对应闭环缺陷 / 回归范围**：**Medium D-A8-01（同 D2）**（平台端帮助抽屉 0 条 `/tenant/*` 路由卡片、点击路由不跳 `/tenant/login`）+ 双通道离线 SSE 抽屉与 Apple HIG 视觉回归
- **预估完成时长**：5 分钟
- **难度评分**：3 / 4
- **委派智能体**：`codex`
- **工作树**：主工作树（只读，不开新工作树）
- **目标实例**：隔离前端 `http://127.0.0.1:18804`（独立无痕 Chromium `user-data-dir` 上下文 A，1440×900 视口）
- **专属凭据**：读取 `/private/tmp/dms-airetest/creds.env` 中的 `R7` 专属租户运营账号（`retest_r7`）与平台超管账号
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-retest-acceptance.md](../2026-12-30-cxl-ai-copilot-kit-retest-acceptance.md)

## 环境与防冲突禁令

- **只验不改源码、不提交 Git commit**；仅允许回写本 Spec 文件底部「已完成记录」。
- **绝对不动环境**：严禁 `docker`、`kill`/`pkill`、启停服务；使用本任务独占无痕浏览器目录（如 `/private/tmp/dms-airetest/chrome-r7`），不与 `R8` 共享浏览器进程或存储，结束后关闭自身浏览器并清理本任务创建的助手会话。

## 大范围真实浏览器复验清单

1. **Medium D-A8-01 重点闭环：平台端帮助助手抽屉严格受众隔离**：
   - 登录平台管理端（`/platform/login` → `/platform/tenants`），打开顶栏「帮助」右侧抽屉；
   - 提问平台治理问题（如「停用租户会产生什么影响？」），校验展示离线检索标识、引用来源与 `/platform/*` 路由卡片，**断言 0 条 `/tenant/*` 路由卡片与 0 条 `/tenant/*` 正文链接**；
   - 故意提问租户业务问题（如「清退分销商前需要满足哪些前置条件？」「分销商怎么申请提现？」），**断言 0 条 `/tenant/*` 路由卡片、0 条 `TENANT` 受众文档引用**；
   - 点击展示的 `/platform/*` 路由卡片，确认留在平台端对应页面，**绝不跳转 `/tenant/login`**；截图落盘至 `/private/tmp/dms-airetest/R7/`。
2. **租户端帮助助手抽屉离线 SSE、反馈持久化与路由隔离回归**：
   - 切换独立无痕页登录租户端（`retest_r7`），打开顶栏「帮助」右侧抽屉，确认建议问题加载正常；
   - 发起租户业务提问（如「确认收货后的售后期是怎么计算的？」），验证流式增量展示、离线检索降级提示、引用来源、仅 `/tenant/*` 路由卡片（0 条 `/platform/*`）；
   - 点击「有帮助/无帮助」反馈按钮后刷新页面并重开该会话，确认反馈状态持久化；点击 `/tenant/*` 路由卡片正常站内跳转。
3. **Apple HIG 浅色视觉与零异常检查**：
   - 核对 1440×900 视口下抽屉布局、留白、浅色主题（非深色）及清晰层级，无遮挡错位；
   - 全程监听浏览器 `console.error`、`pageerror` 与 5xx 网络响应，断言均为 `0`。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新用例，关闭自身浏览器实例，将已完成断言、截图路径、证据与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Completed
- 断言统计（PASS / FAIL）：PASS 79 / FAIL 0（平台通道 42 + 租户通道 33 + 清理核验 4；大范围复验清单 1/2/3 全部必验项通过，Medium D-A8-01 复测闭环）
- 已完成检查与证据：
  - **执行方式与环境**：Playwright + 本机 system Chrome headless `1440×900`，两套互不共享存储的独立持久化无痕 profile（`/private/tmp/dms-airetest/R7/chrome-platform-<runId>/` 与 `/private/tmp/dms-airetest/R7/chrome-tenant-<runId>/`）；全程只读验收，未改源码/配置/测试/计划，未执行 docker/kill/启停/清库，未改演示基线；仅经 `http://127.0.0.1:18804` 真实浏览器交互、`http://127.0.0.1:18803` 只读 API 与只读 MySQL 辅助脚本核验。命令 `node /private/tmp/dms-airetest/R7/run-r7.cjs`（`NODE_PATH` 指向 Playwright 依赖）→ 输出 `SUMMARY PASS=79 FAIL=0 TOTAL=79`；完整证据 `/private/tmp/dms-airetest/R7/evidence.json`、日志 `/private/tmp/dms-airetest/R7/run-r7.log`、截图 `/private/tmp/dms-airetest/R7/shots/`（13 张）。Token 与密码均未落盘到仓库或本记录。
  - **1. Medium D-A8-01 平台端抽屉严格受众隔离（P01–P36）**：
    - 平台超管登录 `/platform/login` → `/platform/tenants`（页面标题「租户管理」、`POST /api/platform/v1/auth/login` 200）；顶栏「帮助助手」可见，右侧抽屉打开，`GET /api/assistant/suggestions?currentPath=/platform/tenants` 200、`mode=offline`、4 条平台运营问题（「怎么开通一个新租户？」「停用租户会产生什么影响？」「怎么重置租户管理员密码？」「怎么强制踢出某个租户的全部账号？」），DOM 推荐问题与 API 一致、0 租户业务问题。
    - 平台提问「停用租户会产生什么影响？」→ `POST /api/assistant/chat/stream` 200、`Content-Type: text/event-stream`、请求 `Accept: text/event-stream`、无 `X-Tenant-Id`、Authorization 匹配平台 Token、`currentPath=/platform/tenants`；SSE 事件依序 `meta,delta,references,routes,done`（0 条 `error`），`meta.mode=offline`、`done.fallbackMode=OFFLINE_SEARCH`，1 个 delta（908 字）与 `done.content` 完全一致；`references` 3 条全部为 `01-tenant-governance#section-6/11/5`（0 条 `TENANT` 受众文档，3 条 `PLATFORM` 文档）；`routes` 为 `["/platform/admins","/platform/tenants"]`（0 条 `/tenant/*` 路由）；正文含 0 处 `/tenant/`、0 条 `/tenant/*` Markdown 链接；DOM 路由卡片 2 张全部 `/platform/*`、0 张 `/tenant/*`，DOM 正文链接与 SSE 一致。
    - 平台故意提问租户业务问题「清退分销商前需要满足哪些前置条件？」→ SSE 200/离线/`OFFLINE_SEARCH`；`references` 为 `core-business-flows#section-5/7`（共享规格）+ `01-tenant-governance#section-4`（PLATFORM），0 条 `TENANT` 文档；`routes` 仅 `/platform/admins`、`/platform/tenants`（0 条 `/tenant/*`）；正文 0 处 `/tenant/`、0 条 `/tenant/*` 链接、0 张 `/tenant/*` 路由卡片，且不返回租户端答案正文；展开「参考来源（3）」条目与 SSE 引用一致。
    - 平台故意提问租户业务问题「分销商怎么申请提现？」→ SSE 200/离线/`OFFLINE_SEARCH`；`references` 为 `01-tenant-governance#section-9/4` + `core-business-flows#section-11`，0 条 `TENANT` 文档；`routes` 仅 `/platform/admins`、`/platform/tenants`（0 条 `/tenant/*`）；正文 0 处 `/tenant/`、0 条 `/tenant/*` 链接、0 张 `/tenant/*` 路由卡片；展开「参考来源（3）」条目与 SSE 引用一致。
    - 点击路由卡片并核验站内跳转（两次）：Q1 点击「平台管理员 /platform/admins」→ URL `/platform/admins`、页面标题「平台管理员」、顶栏通道标签「平台管理端」、抽屉关闭；Q3 点击「租户管理 /platform/tenants」→ URL `/platform/tenants`、页面标题「租户管理」、通道标签「平台管理端」、抽屉关闭；两次均未跳转 `/tenant/login`。路由切换后重开抽屉，`GET /api/assistant/suggestions?currentPath=/platform/admins` 200、`mode=offline`、5 条平台问题（0 条租户业务问题）。
    - 平台通道全程 `console.error=0`、`pageerror=0`、HTTP 5xx `0`、`requestfailed=0`。
  - **2. 租户端离线 SSE、反馈持久化与路由隔离回归（T01–T27）**：
    - `retest_r7` 经 `/tenant/login` 登录（租户编码 `DEMO_TENANT`）→ `/tenant/workbench`（页面标题「运营工作台」，`POST /api/tenant/v1/auth/login` 200）；顶栏「帮助助手」可见；抽屉打开，`GET /api/assistant/suggestions?currentPath=/tenant/workbench` 200、`mode=offline`、5 条租户运营问题且无平台专有推荐问题（「怎么开通一个新租户？」等）。
    - 租户提问「确认收货后的售后期是怎么计算的？」→ `POST /api/assistant/chat/stream` 200、`Content-Type: text/event-stream`、`Accept: text/event-stream`、无 `X-Tenant-Id`、Authorization 匹配租户 Token、`currentPath=/tenant/workbench`；SSE 事件依序 `meta,delta,references,routes,done`（0 条 `error`），`meta.mode=offline`、`done.fallbackMode=OFFLINE_SEARCH`；1 个 delta（979 字）与 `done.content` 一致，DOM 内容由 0→810 字渲染完成（正文链接文案渲染，故 DOM 长度不含 Markdown 路径）；离线检索标识「离线检索模式」、展开后「参考来源（3）」3 条与 SSE 引用逐条一致；`references` 3 条均为 `TENANT` 文档（`02-orders-and-reverse-flow#section-6`、`04-settlement-withdrawal-and-payout#section-2`、`05-system-export-and-audit#section-4`），0 条 `PLATFORM` 文档；`routes` 6 条全部 `/tenant/*`（`/tenant/order-items`、`/tenant/orders`、`/tenant/commission/reversals`、`/tenant/commission/rules`、`/tenant/reverse-orders`、`/tenant/settlement/accounts`），0 条 `/platform/*`；DOM 路由卡片 6 张与 SSE 一致且全部 `/tenant/*`；正文 0 处 `/platform/`、0 条 `/platform/*` 链接，6 条正文链接均为 `/tenant/*` 且与 DOM `.content-link` 一一对应。
    - 反馈：点击 👍 → `POST /api/assistant/messages/{id}/feedback` 200、`code=0`、URL 中 messageId 与 SSE `done.messageId` 一致；DOM 按钮 `aria-label` 变为「已点赞」且 `active`，👎 保持未选中；MySQL `ai_assistant_message`：`feedback=UP`、`fallback_mode=OFFLINE_SEARCH`、`JSON_LENGTH(routes_json)=6`、`JSON_LENGTH(references_json)=3`、`tenant_id=1`、`user_id=920107`；`ai_assistant_session`：`tenant_id=1`、`user_id=920107`、`audience=TENANT`、`message_count=2`、`deleted_at IS NULL`。
    - 持久化恢复：刷新页面 → 重开抽屉 → 历史弹窗列出标题「确认收货后的售后期是怎么计算的？」的会话；点击恢复后仍显示原问题、与流式回答等长的正文（810 字）、「已点赞」选中态、6 张 `/tenant/*` 路由卡片与「参考来源（3）」；`GET /api/assistant/sessions` 返回该会话。
    - 站内直达：点击「订单行明细 /tenant/order-items」路由卡片 → URL `/tenant/order-items`、页面标题「订单行明细」、通道标签「租户运营后台」、抽屉关闭，未跳转 `/tenant/login` 或 `/platform/*`。
    - 租户通道全程 `console.error=0`、`pageerror=0`、HTTP 5xx `0`、`requestfailed=0`。
  - **3. Apple HIG 浅色视觉与布局核验（P03–P09、T03–T09）**：
    - 1440×900 视口下抽屉 `x=920..1440, y=0..900, 520×900`（宽度在 480–560 区间、右对齐贴边、无水平溢出：doc 1440/1440、panel/messages/suggestions scrollWidth==clientWidth 520）。
    - 两通道抽屉均为浅色主题：面板 `rgb(245,245,247)`（相对亮度 0.914）、抽屉 `rgb(255,255,255)`、页面底 `rgb(245,245,247)`，无 `dark` class / `data-theme`；标题 `rgb(29,29,31)`、字号 15px/字重 600、对比度 15.46:1；五个分区按 header(0–53) → privacy(53–87) → messages(87–688 平台 / 87–651 租户) → suggestions(688–779 / 651–779) → footer(779–900) 顺序排列、互不重叠且均在抽屉边界内；内边距一致（header 14/16、privacy 8/16、messages 16、suggestions 12/16、footer 12/16/16），无遮挡错位。
    - 截图（`/private/tmp/dms-airetest/R7/shots/`）：`01-platform-drawer-initial.png`、`02-platform-q1-answer.png`、`03-platform-after-route-click.png`、`04-platform-q2-tenant-question.png`、`05-platform-q3-tenant-question.png`、`06-platform-after-route-click-2.png`、`10-tenant-workbench.png`、`11-tenant-drawer.png`、`12-tenant-answer.png`、`13-tenant-feedback-up.png`、`14-tenant-history-dialog.png`、`15-tenant-history-restored.png`、`16-tenant-after-route-click.png`（另经 `view_image` 人工核对平台 Q1/Q2 与租户回答/恢复截图：浅色、右抽屉、卡片与引用布局正常）。
  - **4. 清理与残留核验（C01–C04）**：
    - 本任务共创建 3 个助手会话（平台 `2138200123558879234`、`2138200130605309953`；租户 `2138200144886915074`），全部经 `DELETE /api/assistant/sessions/{id}` 返回 200 `code=0`；MySQL 复核 3/3 行 `deleted_at IS NOT NULL` 且 `delete_token=id`；清理后平台通道与 `retest_r7` 会话列表均 0 条，`SELECT COUNT(*) FROM ai_assistant_session WHERE deleted_at IS NULL AND user_id IN (10001,920107)` 无活动行，全表 `WHERE deleted_at IS NULL` 计数为 `0`。
    - 未创建任何 OAuth client/grant：浏览器网络记录中 `/oauth/*` 请求 0 条，`agt_oauth_grant WHERE user_id=920107` 计数 0。
    - 两个浏览器上下文已关闭，进程检查无残留 `chrome-platform`/`chrome-tenant` 进程。
    - 未修改任何业务源码、配置、测试或计划文件；仅回写本 Spec 的「已完成记录」。
- 发现缺陷与观察项（含定级）：无 Blocker / High / Medium 缺陷；**Medium D-A8-01（同 D2）复测闭环通过**（平台端对平台问题与两个租户业务问题均 0 条 `/tenant/*` 路由卡片/正文链接、0 条 `TENANT` 文档引用，两次点击路由卡片均停留在对应 `/platform/*` 页面，未跳 `/tenant/login`）。观察项（非缺陷）：① 离线 BM25 每个回答仅产生 1 个 `delta` 事件整段下发（租户回答 delta 1 个 979 字，DOM 长度 0→810 一次跳变），POST SSE 流式传输与渲染正常，与首轮 A8 观察一致；②「参考来源（N）」为 `<details>` 默认折叠，展开后条目与 SSE `references` 逐条一致；③ 路由卡片点击后抽屉按设计关闭并站内跳转，页面标题与卡片标题一致。
- 剩余未完成项：无（本 Spec 大范围复验清单 1/2/3 全部执行并通过）；真实外网 LLM 在线模式、非 Chromium 浏览器/无障碍专项、生产机部署及 R8 专属的 `/oauth/consent`/`agent-grants`/审计筛选浏览器复验不在本子任务范围，交由对应子任务与主计划覆盖。
