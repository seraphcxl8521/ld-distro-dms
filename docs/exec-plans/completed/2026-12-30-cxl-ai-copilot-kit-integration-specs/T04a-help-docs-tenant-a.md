# T04a：终端用户帮助手册 A（租户核心 3 篇）

## 任务元数据

- **任务编号**：T04a（DAG 零依赖基础层，优先级 P2）
- **前置依赖**：无
- **关联 Issue**：Issue #24
- **预估完成时长**：4 分钟
- **难度评分**：2 / 4
- **委派智能体**：`pi`
- **工作树**：新开独立工作树 `../ld-distro-dms-ai-t04a`
- **分支**：`ai/t04a-help-tenant-a`（基于主分支最新 `HEAD` 切出）
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-integration.md](../2026-12-30-cxl-ai-copilot-kit-integration.md)

## 目标与参考

编写租户端核心业务前 3 篇终端用户帮助手册，作为帮助知识包语料源；术语严格对齐 `GLOSSARY.md`，面向业务运营与财务，严禁出现数据库表名、Java 类名、SQL 或 `/api/` 路径。

参考：`GLOSSARY.md`、`docs/product-specs/core-business-flows.md`、`frontend-admin/src/router/modules/*.ts`。

## 精准改动清单

在 `docs/help/tenant/` 新建 3 篇 Markdown 文档（含 frontmatter `audience: [TENANT]`、`module`、`routes`）：
1. `docs/help/tenant/01-distributor-and-hierarchy.md`：分销商入驻与审核、等级自动晋升与人工调级、移线（子树跟随、防成环、不影响历史归因快照）、冻结与清退前置条件（需结清或人工核销、下级自动上移）。
2. `docs/help/tenant/02-orders-and-reverse-flow.md`：分销订单与订单行、归因快照固化、确认收货后 `T+N` 售后期、逆向订单三态（处理中挂起结算、撤销恢复、退款触发分润冲正）与常见问题排查。
3. `docs/help/tenant/03-commission-rules-and-simulation.md`：多级分润、等级极差、自购返佣开关、SKU/类目覆盖规则优先级（SKU > 类目 > 默认）、尾差守恒、分润规则试算方法与分润冲正说明。

## 禁止改动范围

- 严禁创建或修改 `docs/help/tenant/04-*`、`05-*`、`docs/help/platform/`、`GLOSSARY.md`、`scripts/` 或任何代码文件。

## 基础范围自检与交付标准

- 扫描 `docs/help/tenant/01~03-*.md` 确认无表名（如 `dst_`、`ord_`、`cms_`）、无 `/api/` 路径、无禁用同义词。
- 在分支 `ai/t04a-help-tenant-a` 提交改动并填写下方「已完成记录」。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新改动，提交已完成文件并将已完成清单与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Done
- 已完成改动：
  - 新增 `docs/help/tenant/01-distributor-and-hierarchy.md`：覆盖分销商入驻与审核、等级自动晋升与人工调级、移线（子树跟随、防成环、不影响历史归因快照）、冻结与清退前置条件（需结清或人工核销、下级自动上移）及常见问题排查；frontmatter 含 `audience: [TENANT]`、`module: distributor`、`routes: ["/tenant/distributors", "/tenant/distributor-tiers"]`。
  - 新增 `docs/help/tenant/02-orders-and-reverse-flow.md`：覆盖分销订单与订单行、归因快照固化、确认收货后 `T+N` 售后期与结算挂起、逆向订单三态（处理中挂起结算、已关闭恢复、已退款触发分润冲正）及常见问题排查；frontmatter 含 `audience: [TENANT]`、`module: order`、`routes: ["/tenant/orders", "/tenant/order-items", "/tenant/reverse-orders"]`。
  - 新增 `docs/help/tenant/03-commission-rules-and-simulation.md`：覆盖多级分润、等级极差、自购返佣开关、SKU/类目覆盖规则优先级（SKU > 类目 > 默认）、尾差守恒、在线试算方法与分润冲正说明；frontmatter 含 `audience: [TENANT]`、`module: commission`、`routes: ["/tenant/commission/rules", "/tenant/commission/records", "/tenant/commission/reversals"]`。
  - 术语对齐 `GLOSSARY.md` 与 `docs/product-specs/core-business-flows.md`，正文未出现数据库表名、Java 类名、SQL、`/api/` 路径或禁用同义词。
- 验证命令与结果：
  - `rg -n "dst_|ord_|cms_|tnt_|cmn_|agt_|ai_|/api/|SELECT |INSERT |UPDATE |DELETE |\.java|\.sql" docs/help/tenant/0[1-3]-*.md`：无命中（退出码 1），确认无表名、`/api/` 路径与研发内部引用。
  - 禁用同义词扫描（覆盖 `GLOSSARY.md` 各 `_Avoid_` 词条）：首次扫描命中 4 处（`团队树`、`平级奖/越级奖`、`回退`、`修改上级`），已全部改写；复扫无命中（退出码 1）。
  - `CXL_AI_COPILOT_KIT_DIR=/Volumes/Data_Mac/Workspace/orca/workspaces/cxl-ai-copilot-kit node scripts/build-knowledge-bundle.mjs`：退出码 0，输出 `chunks=42 helpDocs=3 specDocs=1 routes=22 glossary=33 unsupported=0 guards=0`；解压产物核对 3 篇帮助文档的 `audience` 均为 `TENANT`，`module` 分别为 `distributor`/`order`/`commission`，通过 `zh-CN-strict` 语言门禁；`git status --short` 仅显示 `?? docs/help/`（生成物已被忽略）。
- 剩余未完成项：
  - 无（T04b 另行新增租户端 04~05 与平台端 01~02 帮助手册，不属于本任务范围）。
