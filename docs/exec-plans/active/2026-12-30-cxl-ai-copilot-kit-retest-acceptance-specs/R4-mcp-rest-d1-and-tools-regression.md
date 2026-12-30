# R4：MCP `/mcp` & 薄 REST 越权/超限语义状态码、5 业务域代表工具、跨租户/PII/审计回归

## 任务元数据

- **任务编号**：R4（阶段 1 并行，优先级 P0）
- **关联 Issue / PR**：Issue #24 / Draft PR #25
- **对应闭环缺陷 / 回归范围**：**High D1**（REST 工具越权/缺权限/未授权域/超上限参数返回 4xx 而非 500）+ MCP `/mcp` & 薄 REST 5 大业务域代表工具、跨租户隔离、PII 脱敏与 `cmn_audit_log`（`channel='agent'`）大范围回归
- **预估完成时长**：5 分钟
- **难度评分**：3 / 4
- **委派智能体**：`codex`
- **工作树**：主工作树（只读，不开新工作树）
- **目标实例**：主后端 `http://127.0.0.1:18803`（Redis DB 0）+ 只读核验隔离 MySQL `127.0.0.1:18801`
- **专属凭据**：读取 `/private/tmp/dms-airetest/creds.env` 中的 `R4` 专属租户 1 全权运营账号（`retest_r4_t1`）、租户 2 运营账号（`retest_r4_t2`）与低权限运营账号（`retest_r4_low`）
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-retest-acceptance.md](../2026-12-30-cxl-ai-copilot-kit-retest-acceptance.md)

## 环境与防冲突禁令

- **只验不改源码、不提交 Git commit**；仅允许回写本 Spec 文件底部「已完成记录」。
- **绝对不动环境**：严禁 `docker`、`kill`/`pkill`、启停服务、修改基线业务数据；DCR 客户端使用唯一前缀 `retest-r4-*`，测试结束后撤销本任务所有 grant。

## 大范围黑盒复验清单

1. **High D1 闭环：薄 REST `/api/agent/tools` 异常语义状态码（0 处 500）**：
   - 无 Token / 非法 Token 调 `GET /api/agent/tools` 与 `POST /api/agent/tools/{name}` → 返回 `401`（非空 JSON），绝非 `500`；
   - 仅勾选 `order` 业务域的 Token 调用未授权域工具（如 `list_distributors` / `list_withdrawals`）→ 返回 `403`（非空 JSON），绝非 `500`；
   - 低权限账号（`retest_r4_low`）授权后调用超出其 RBAC 权限的工具 → 返回 `403`（非空 JSON），绝非 `500`；
   - 传入超上限参数（如 `pageSize > 100` / 非法时间区间）或不存在工具名 → 返回语义 `400` / `404`（非空 JSON），绝非 `500`。
2. **MCP `/mcp` & 薄 REST 5 大业务域代表工具真数据回归**：
   - 使用全 5 域授权的 `retest_r4_t1` Token，通过 `POST /mcp`（`initialize`、`tools/list`、`tools/call`）与 `POST /api/agent/tools/{name}` 抽检覆盖全部 5 大业务域的代表只读工具（`distributor`、`order`、`commission`、`settlement`、`system` 各至少 1–2 个，验证 `tools/list` 13 个工具完整可见且业务域子集授权时按域裁剪）；
   - 验证返回数据与 `DEMO_TENANT` 演示种子一致，且所有工具均只读无写副作用。
3. **跨租户隔离、PII 脱敏与审计落库回归**：
   - 使用 `retest_r4_t1`（租户 1）Token 伪造 `X-Tenant-Id: 2` 或按租户 2 业务单号查询 → 0 条租户 2 数据泄漏；使用 `retest_r4_t2`（租户 2）Token 对照确认严格归属租户 2；
   - 检查分销商列表/详情、订单、提现工具输出中手机号/证件/银行卡号全部脱敏，0 明文 PII；
   - 查询隔离库 `cmn_audit_log`，确认本次工具调用按 `channel='agent'` 落库（含 `tenant_id`、`operator_id`、`action`、结果码与 `trace_id`）。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新用例，将已完成断言、HTTP/DB 证据、发现缺陷与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Pending
- 断言统计（PASS / FAIL）：待执行
- 已完成检查与证据：待执行
- 发现缺陷与观察项（含定级）：待执行
- 剩余未完成项：待执行
