# A4：MCP `/mcp` & 薄 REST 协议 + L1 工具组 A（7 工具）

## 任务元数据

- **任务编号**：A4（阶段 1 并行，优先级 P0）
- **关联 Issue / PR**：Issue #24 / Draft PR #25
- **预估完成时长**：5 分钟
- **难度评分**：3 / 4
- **委派智能体**：`codex`
- **工作树**：主工作树（只读，不开新工作树）
- **目标实例**：主后端 `http://127.0.0.1:18803`（Redis DB 0）
- **专属凭据**：读取 `/private/tmp/dms-aiacc/creds.env` 中的 `A4` 专属租户运营账号（`acc_ai_a4`，归属 `DEMO_TENANT`）
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-acceptance.md](../2026-12-30-cxl-ai-copilot-kit-acceptance.md)

## 环境与防冲突禁令

- **只验不改源码、不提交 Git commit**；仅允许回写本 Spec 文件底部「已完成记录」。
- **绝对不动环境**：严禁启停进程或改演示基线数据；DCR 客户端带 `acc-a4-` 前缀，结束前撤销本任务授权。

## 大范围黑盒验收清单

1. **MCP Streamable HTTP 标准协议闭环**：
   - 无 Token 访问 `/mcp` 返回 `401`（带 `WWW-Authenticate` 指向 `/.well-known/oauth-protected-resource`）；
   - 为 `acc_ai_a4` 签发全 5 域 Agent Access Token，依次执行 `/mcp` JSON-RPC：`initialize`、`ping`、`tools/list`（校验可见 13 个 `L1_READ` 工具，0 写工具、0 `pii:decrypt`）；
   - 同步验证薄 REST 入口 `GET /api/agent/tools` 与 `POST /api/agent/tools/dms_workbench_overview` 返回结构一致。
2. **业务域裁剪与权限交集验证**：
   - 再签发 1 个仅勾选 `domains: ["distributor"]` 的受限 Token，校验 `/mcp` `tools/list` 隐藏 `order`/`commission`/`settlement` 工具，且强行 `tools/call` 调用 `dms_search_orders` 被拒绝。
3. **L1 工具组 A（7 个工具）真实演示数据黑盒验证**：
   - `dms_workbench_overview`：校验返回 `DEMO_TENANT` 真实聚合计数非空且结构合规；
   - `dms_search_distributors`：验证检索演示分销商，传 `pageSize=100` 被强制限制在 `<= 50`，手机号均为脱敏格式（如 `138****1234`），0 明文手机号；
   - `dms_get_distributor_detail`：验证返回详情、等级日志与移线日志且无明文 PII；
   - `dms_get_distributor_tree`：验证返回上下级团队树结构；
   - `dms_search_orders`：验证检索 `DEMO_TENANT` 480 单中的分页数据（`<= 50`）；
   - `dms_get_order_detail`：验证返回订单行、归因快照与预计结算时间；
   - `dms_search_reverse_orders`：验证检索逆向单及 `PROCESSING` 挂起信息。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新用例，将已完成断言、证据、发现缺陷与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Pending
- 断言统计（PASS / FAIL）：
- 已完成检查与证据：
- 发现缺陷与观察项（含定级）：
- 剩余未完成项：
