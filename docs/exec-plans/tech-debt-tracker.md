# Tech Debt Tracker

> 职责：记录已知但暂缓处理的技术债，避免它们只存在于口头约定中。

## 当前记录

| ID | 区域 | 问题与证据 | 影响 | 状态 | 下一步 / 关联计划 |
| --- | --- | --- | --- | --- | --- |
| TD-001 | `dms-distributor` / Outbox | `OutboxEventPublisher` 全仓库尚无 Spring Bean 持久化实现，`DistributorAuthService` / `TenantDistributorService` 通过 `ObjectProvider<OutboxEventPublisher>.getIfAvailable()` 可选注入，缺失时静默跳过 `DistributorActivated` 事件发布，`cmn_outbox_event` 运行期不会写入 | `DistributorActivated` 事件在运行期丢失，下游模块收不到分销商激活事件；后续订单/结算依赖该事件时会出现数据缺失 | Resolved | 2026-12-28 已修复：`MyBatisOutboxEventPublisher` 实现于 `dms-app`（`dms-app/src/main/java/com/ld/dms/app/infrastructure/outbox/`），由 `MyBatisOutboxEventPublisherTest` 4/4 覆盖单测，并经 `OrderMysqlRedisIntegrationTest` 5/5 在真实 MySQL 验证 `cmn_outbox_event` 持久化写入（`DistributionOrderCreated`/`DistributionOrderSettled`）；见 [2026-12-28-dms-order-implementation.md](completed/2026-12-28-dms-order-implementation.md) |
| TD-002 | `frontend-admin` 静态资源 | 二次独立集成复测观察 O1：`/favicon.ico` 返回 404（`frontend-admin/index.html` 未配 favicon），浏览器 console 产生 1 条 404 | 仅控制台噪声，不影响功能与验收 | Resolved | 2026-12-29 已修复：双端 `frontend-admin/public/` 与 `frontend-mobile/public/` 补齐统一品牌 `favicon.svg` + `favicon.ico` 并在 `index.html` 显式声明 `<link rel="icon">`（提交 `0bebdf6`）；T3.2a 构建产物三处均含 `favicon.ico`（337 bytes）与 `favicon.svg`（334 bytes）；T3.2b 容器经 Nginx `:10020` 实测 `GET /favicon.ico` → 200（337 bytes）、`GET /favicon.svg` → 200（334 bytes），控制台 404 清零；见 [2026-12-29-ops-baseline-favicon-and-doc-consistency.md](completed/2026-12-29-ops-baseline-favicon-and-doc-consistency.md) 与 [T3.2b Spec](completed/2026-12-29-ops-baseline-favicon-and-doc-consistency-specs/T3.2b-ops-and-favicon-smoke.md) |
| TD-003 | `frontend-admin` 导出按钮 | 二次复测观察 O2：导出成功后按钮不主动预置 10 秒冷却，需后端 `429` 后才进入倒计时 | 连续导出会多一次 `429` 往返；符合当前 Spec 预期 | Accepted | 若频繁触发限流再在成功响应预置冷却；见 [二次复测计划](completed/2026-12-29-frontend-admin-retest-acceptance.md) R2.1 |
| TD-004 | `frontend-admin` 外部渠道页 | 二次复测观察 O3：外部渠道页无只读详情抽屉，只读查看以列表与编辑抽屉验证 | 只读账号无法单独打开无编辑权限的详情视图 | Accepted | 若只读账号需要完整渠道详情再补只读抽屉；见 [二次复测计划](completed/2026-12-29-frontend-admin-retest-acceptance.md) R1.4 |
| TD-005 | `frontend-admin` 运营账号 | 二次复测观察 O4：`mobileMasked` 为空时前端不渲染明文按钮；接口 `/users/{id}/mobile` 已由 L2 修复为 HTTP 422/code `42200` | 无手机号账号在 UI 上无显式提示，仅能以接口层验证 | Accepted | 如需显式提示可为空脱敏值展示禁用态/说明；见 [二次复测计划](completed/2026-12-29-frontend-admin-retest-acceptance.md) R1.4 |
| TD-006 | `db/demo/demo_seed.sql` | 二次复测观察 O5：演示种子分销商子树仅 1 层（4001→4002），2–3 层下钻以路由注入受控响应验证 | 演示数据无法直接覆盖多层下钻场景 | Accepted | 需要真实多层下钻验收时扩充种子层级；见 [二次复测计划](completed/2026-12-29-frontend-admin-retest-acceptance.md) R1.3 |
| TD-007 | `dms-assistant` / `dms-agent` | 2026-12-30 定向复测 R5 Low 口径观察：租户 `SUSPENDED` 时 `/api/assistant/*` 返回 `401/40100`、`/mcp` 与 `/api/agent/tools/**` 返回 `401 invalid_token`，与 `/api/tenant/**` 的 `403/40302` 不一致 | 状态码口径不一致（fail-closed 与 0 数据泄漏不受影响） | Resolved | 2026-12-30 已修复（提交 `26c923a`）：助手停用租户抛 `TENANT_SUSPENDED` 经宿主 `GlobalExceptionHandler` 返回 `403/40302` 非空 JSON；Agent 入口新增宿主 `DmsAgentTenantInterceptor` 于 `/mcp`、`/api/agent/tools/**` 前置识别停用租户，无效/过期/撤销/停用账号仍保持 `401`；`make verify` 退出码 0（后端 1431/1431）；随后 F1-A 独立集成验收判定 Passing（93 项 92 PASS / 1 FAIL 为 RB12 Low 口径观察 O-F1A-01，5 个入口停用租户 403/40302 实测闭环、集成测试 43/43），见 [2026-12-30-cxl-ai-copilot-kit-suspended-tenant-403-fix.md](completed/2026-12-30-cxl-ai-copilot-kit-suspended-tenant-403-fix.md) 与 [2026-12-30-cxl-ai-copilot-kit-suspended-tenant-403-acceptance.md](completed/2026-12-30-cxl-ai-copilot-kit-suspended-tenant-403-acceptance.md) |

## 记录格式

| ID | 区域 | 问题与证据 | 影响 | 状态 | 下一步 / 关联计划 |
| --- | --- | --- | --- | --- | --- |

## 状态约定

- `Open`：已确认存在，尚未安排处理。
- `Planned`：已决定处理，并关联执行计划。
- `Accepted`：明确接受暂不处理，需要写明理由和复查条件。
- `Resolved`：已修复，附验证结果和日期。

## 维护规则

- 只记录有具体证据的债务，例如重复逻辑、已知缺口、临时绕过或待补测试。
- 新条目至少写明影响、触发条件和下一步，不写“以后优化”这类无法执行的描述。
- 执行计划如果明确暂缓某项工作，应同时在这里登记；完成后更新状态并保留验证记录。
- 相关规范见 [PLANS.md](../PLANS.md)，质量影响见 [QUALITY_SCORE.md](../QUALITY_SCORE.md)。
