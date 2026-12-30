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

- 状态：Pending
- 断言统计（PASS / FAIL）：
- 已完成检查与证据：
- 发现缺陷与观察项（含定级）：
- 剩余未完成项：
