# Plans

> 职责：定义执行计划的写法、状态流转和归档规则。

## 目录与职责

| 路径 | 用途 |
| --- | --- |
| `docs/exec-plans/active/` | 正在执行或暂时阻塞的计划 |
| `docs/exec-plans/completed/` | 已完成并验证过的计划，保留结果与证据 |
| `docs/exec-plans/tech-debt-tracker.md` | 已知但暂缓处理的技术债 |

当前无进行中的执行计划；已归档计划见 [2026-12-26-project-skeleton-init.md](exec-plans/completed/2026-12-26-project-skeleton-init.md)（工程骨架、Flyway V1、自动化门禁与双端 Vue 3 工程初始化）、[2026-12-28-dms-order-implementation.md](exec-plans/completed/2026-12-28-dms-order-implementation.md)（`dms-order` 模块、`MyBatisOutboxEventPublisher` 清偿 `TD-001`、集成测试与全量门禁验收）、[2026-12-28-dms-order-acceptance.md](exec-plans/completed/2026-12-28-dms-order-acceptance.md)（`dms-order` 独立集成验收 A1–A10、D1–D4 修复与 R1–R5 定向复测闭环，最终判定 Passing）、[2026-12-28-dms-settlement-implementation.md](exec-plans/completed/2026-12-28-dms-settlement-implementation.md)（`dms-settlement` 模块实现、单测与真实 MySQL/Redis 集成测试、全量门禁验收与计划归档）、[2026-12-28-dms-settlement-acceptance.md](exec-plans/completed/2026-12-28-dms-settlement-acceptance.md)（`dms-settlement` 独立集成验收 A1–A10、D1 修复与 R1 定向复测闭环，最终判定 Passing）、[2026-12-28-dms-integration-implementation.md](exec-plans/completed/2026-12-28-dms-integration-implementation.md)（`dms-integration` 外部集成防腐层、开放回调验签幂等管道、渠道密钥治理、打款三态 SPI、真实 MySQL/Redis 集成测试与全量门禁验收）、[2026-12-28-dms-integration-acceptance.md](exec-plans/completed/2026-12-28-dms-integration-acceptance.md)（`dms-integration` 独立集成验收 A1–A10、D1 修复与 R1 定向复测闭环，最终判定 Passing，累计黑盒断言 260/260 全部通过）、[2026-12-28-dms-commission-implementation.md](exec-plans/completed/2026-12-28-dms-commission-implementation.md)（`dms-commission` 应用层、规则缓存、双端只读与试算 API、`OutboxEventDispatcher` 与全链路事件消费桥接、真实 MySQL/Redis 集成测试与全量门禁验收）与 [2026-12-28-dms-commission-acceptance.md](exec-plans/completed/2026-12-28-dms-commission-acceptance.md)（`dms-commission` 独立集成验收 A1–A9、累计黑盒断言 449/449 PASS、最终判定 Passing，3 项观察经 R1 定向复测全部关闭、0 遗留缺陷，验收计划已归档）、[2026-12-28-document-query-and-export.md](exec-plans/completed/2026-12-28-document-query-and-export.md)（Issue #9 / `013` 设计：8 类核心单据业务时间字段补齐、开放回调可选时间扩展、全仓统一 `timeField`/`from`/`to`/`sortBy`/`sortDir` 查询白名单、订单行与打款执行单独立分页查询、双端同步流式 UTF-8 BOM CSV 受控导出与安全/限流/审计机制、真实 MySQL/Redis 集成测试与全量门禁验收）及 [2026-12-28-document-query-and-export-acceptance.md](exec-plans/completed/2026-12-28-document-query-and-export-acceptance.md)（Issue #9 / `013` 设计独立集成验收 A1–A5，`codex` 独立执行，累计黑盒 HTTP/DB/Redis 断言 197/197 PASS，0 阻断缺陷，最终判定 Passing，环境已彻底清理）、[2026-12-30-cxl-ai-copilot-kit-integration.md](exec-plans/completed/2026-12-30-cxl-ai-copilot-kit-integration.md)（Issue #24 全量接入 `cxl-ai-copilot-kit`：10 模块后端、31 表基线、应用内帮助助手 L0 与外部智能体 L1 MCP/OAuth 2.1 网关、`frontend-admin` AI 界面与操作日志 `agent` 通道、Nginx 精确透传与 BuildKit `cxl_kit` 编译、核心安全与协议回归测试及全量门禁校验；主计划与 26 份子任务 Spec 已归档至 `docs/exec-plans/completed/2026-12-30-cxl-ai-copilot-kit-integration-specs/`）、[2026-12-30-cxl-ai-copilot-kit-acceptance.md](exec-plans/completed/2026-12-30-cxl-ai-copilot-kit-acceptance.md)（Issue #24 独立集成验收 A0–A10，9 份 Spec，220 PASS / 22 FAIL，2 High + 1 Medium 真实产品缺陷，最终判定 Failing，进入缺陷修复与定向复测，隔离环境已销毁）、[2026-12-30-cxl-ai-copilot-kit-retest-acceptance.md](exec-plans/completed/2026-12-30-cxl-ai-copilot-kit-retest-acceptance.md)（Issue #24 缺陷修复定向复测 R0–R9，8 份 Spec，424 断言 420 PASS / 4 FAIL 为 Low 口径观察，最终判定 Passing，D1/D-A7-02/D-A9-01/D2/D-A8-01 与 Low 项全部闭环，隔离环境已销毁）、[2026-12-30-cxl-ai-copilot-kit-suspended-tenant-403-acceptance.md](exec-plans/completed/2026-12-30-cxl-ai-copilot-kit-suspended-tenant-403-acceptance.md)（Issue #24 F1 停用租户 403/40302 修复独立集成验收 F1-A，93 项 92 PASS / 1 FAIL 为 RB12 Low 口径观察，最终判定 Passing，隔离环境已销毁）、[2026-12-30-cxl-ai-copilot-kit-acceptance-bugfix.md](exec-plans/completed/2026-12-30-cxl-ai-copilot-kit-acceptance-bugfix.md)（Issue #24 验收缺陷修复 B1–B7：D1/D-A7-02/D-A9-01/D2/D-A8-01 + Low 修复，`make verify` 通过，待定向复测，主计划与 7 份 Spec 归入 `docs/exec-plans/completed/2026-12-30-cxl-ai-copilot-kit-acceptance-bugfix-specs/`）、[2026-12-30-cxl-ai-copilot-kit-suspended-tenant-403-fix.md](exec-plans/completed/2026-12-30-cxl-ai-copilot-kit-suspended-tenant-403-fix.md)（Issue #24 F1 停用租户 AI 入口状态码统一 401→403/40302：`DmsPrincipalResolver` 抛 `TENANT_SUSPENDED` + 宿主 `DmsAgentTenantInterceptor` 覆盖 `/mcp` 与 `/api/agent/tools/**`，保留无效凭据/停用账号 401，`make verify` 退出码 0 后端 1431/1431，R5 Low 口径观察关闭）。

## 命名与流转

- 文件名：`YYYY-MM-DD-<short-slug>.md`，例如 `2026-12-26-docs-skeleton.md`。
- 新计划放入 `active/`，状态使用 `Active` 或 `Blocked`。
- 完成前必须执行验证并补充结果、证据和遗留项；完成后移动到 `completed/`，不删除历史。
- 被替代的计划移动到 `completed/` 并在文件顶部标明 `Superseded`，链接替代计划。
- 暂缓事项写入 `tech-debt-tracker.md`，不要只在计划里口头提到。

## 计划模板

```markdown
# <Title>

- 状态：Active | Blocked | Completed | Superseded
- 负责人：待指定
- 开始日期：YYYY-MM-DD
- 关联规格/设计/Issue：

## 目标

## 背景与约束

## 范围与非目标

## 步骤

- [ ] 步骤一
- [ ] 步骤二

## 验证

- 命令或检查：
- 预期结果：

## 风险与回退

## 结果（完成时填写）

- 实际结果：
- 验证证据：
- 与计划的偏差：
- 遗留技术债：
```

## 规则

- 计划必须链接到对应的产品规格、设计文档或缺陷说明，不替代它们。
- 每完成一个步骤就更新状态；范围变化时同步修改“范围与非目标”并说明原因。
- 只有实际执行过的验证才能写成通过，失败和未验证项必须保留。
- 架构、安全、质量或可靠性影响按对应文档更新，见 [AGENTS.md](../AGENTS.md)。
