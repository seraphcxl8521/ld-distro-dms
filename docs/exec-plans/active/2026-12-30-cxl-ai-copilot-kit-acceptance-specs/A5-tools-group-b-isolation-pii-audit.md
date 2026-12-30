# A5：L1 工具组 B（6 工具）、跨租户隔离、PII 脱敏与审计落库

## 任务元数据

- **任务编号**：A5（阶段 1 并行，优先级 P0）
- **关联 Issue / PR**：Issue #24 / Draft PR #25
- **预估完成时长**：5 分钟
- **难度评分**：3 / 4
- **委派智能体**：`codex`
- **工作树**：主工作树（只读，不开新工作树）
- **目标实例**：主后端 `http://127.0.0.1:18803`（Redis DB 0）+ 只读核验隔离 MySQL `127.0.0.1:18801`
- **专属凭据**：读取 `/private/tmp/dms-aiacc/creds.env` 中的 `acc_ai_a5`（归属 `DEMO_TENANT`）与 `acc_ai_a5_b`（归属 `DEMO_TENANT_B`）
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-acceptance.md](../2026-12-30-cxl-ai-copilot-kit-acceptance.md)

## 环境与防冲突禁令

- **只验不改源码、不提交 Git commit**；仅允许回写本 Spec 文件底部「已完成记录」。
- **绝对不动环境**：严禁启停进程或修改演示数据；DCR 客户端带 `acc-a5-` 前缀，结束前撤销本任务授权。

## 大范围黑盒验收清单

1. **L1 工具组 B（6 个工具）真实演示数据黑盒验证**：
   - `dms_list_commission_rules`：返回 `DEMO_TENANT` 生效规则与 SKU/类目覆盖；
   - `dms_simulate_commission`：调用纯内存试算接口返回多级/极差试算明细，且核验真实数据库 `cms_commission_record` 行数无新增（零副作用）；
   - `dms_search_commission_records`：验证分页检索正向分润与冲正流水（上限 50）；
   - `dms_search_settlement_accounts`：验证返回四桶余额、待抵扣欠款与止付状态；
   - `dms_search_withdrawals_and_payouts`：验证返回提现审批与打款失败/滞留单，且**收款账号信息 100% 脱敏（0 明文银行卡/支付宝/手机号）**；
   - `dms_search_system_diagnostics`：分别验证租户业务配置、开放回调日志摘要（**0 明文渠道密钥/签名原文**）与帮助知识包只读检索。
2. **严格跨租户隔离（`DEMO_TENANT` vs `DEMO_TENANT_B`）**：
   - 用 `acc_ai_a5_b`（租户 B）查出一笔租户 B 订单号与分销商 ID；
   - 用 `acc_ai_a5`（租户 A）的 Agent Token 传入租户 B 的订单号/分销商 ID，同时伪造请求头 `X-Tenant-Id: 2`，验证所有工具均返回未找到/空列表，**零串读租户 B 任何记录**。
3. **`cmn_audit_log`（`channel='agent'`）审计闭环**：
   - 核验真实 MySQL `cmn_audit_log` 写入 `channel='agent'`、`tenant_id=DEMO_TENANT`、`operator_id=acc_ai_a5.id`、`action=AGENT_TOOL_*` 记录，`detail` 0 明文 PII/Token/密钥；
   - 调用 `GET /api/tenant/v1/audit-logs?channel=agent`（以 `acc_ai_a5` 身份）验证可精准查回上述工具调用记录，且不含租户 B 审计记录。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新用例，将已完成断言、证据、发现缺陷与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Pending
- 断言统计（PASS / FAIL）：
- 已完成检查与证据：
- 发现缺陷与观察项（含定级）：
- 剩余未完成项：
