# T04b：终端用户帮助手册 B（租户 2 篇 + 平台 2 篇）

## 任务元数据

- **任务编号**：T04b（DAG 零依赖基础层，优先级 P2）
- **前置依赖**：无
- **关联 Issue**：Issue #24
- **预估完成时长**：4 分钟
- **难度评分**：2 / 4
- **委派智能体**：`pi`
- **工作树**：新开独立工作树 `../ld-distro-dms-ai-t04b`
- **分支**：`ai/t04b-help-tenant-b-platform`（基于主分支最新 `HEAD` 切出）
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-integration.md](../2026-12-30-cxl-ai-copilot-kit-integration.md)

## 目标与参考

编写租户端后 2 篇与平台端 2 篇终端用户帮助手册，补全帮助知识包语料；术语严格对齐 `GLOSSARY.md`，严禁泄露研发内部表名、类名、SQL 或 `/api/` 路径。

参考：`GLOSSARY.md`、`docs/product-specs/core-business-flows.md`、`docs/SECURITY.md`。

## 精准改动清单

1. 在 `docs/help/tenant/` 新建 2 篇（frontmatter `audience: [TENANT]`）：
   - `docs/help/tenant/04-settlement-withdrawal-and-payout.md`：结算账户四桶余额、待抵扣欠款自动抵扣与禁止提现规则、账户止付、提现审批与驳回、打款执行单失败重试与滞留查单、人工核销适用场景。
   - `docs/help/tenant/05-system-export-and-audit.md`：租户业务规则总配置、外部渠道与开放回调失败排查、8 类业务单据受控导出规则（93 天窗口/行数上限/频次限流/仅脱敏）、操作日志检索与外部智能体委托授权及撤销说明。
2. 在 `docs/help/platform/` 新建 2 篇（frontmatter `audience: [PLATFORM]`）：
   - `docs/help/platform/01-tenant-governance.md`：租户开通、启用/停用影响（立即拦截业务与外部智能体）、租户基础配置调整、重置租户管理员密码与强制踢出全员。
   - `docs/help/platform/02-platform-admins.md`：平台超级管理员维护、登录安全与通道隔离说明。

## 禁止改动范围

- 严禁创建或修改 `docs/help/tenant/01~03-*`、`GLOSSARY.md`、`scripts/` 或任何代码文件。

## 基础范围自检与交付标准

- 扫描新增 4 篇文档确认无表名、无 `/api/` 路径、无真实密钥/敏感信息、无禁用同义词。
- 在分支 `ai/t04b-help-tenant-b-platform` 提交改动并填写下方「已完成记录」。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新改动，提交已完成文件并将已完成清单与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Done
- 已完成改动：
  - 新增 `docs/help/tenant/04-settlement-withdrawal-and-payout.md`：覆盖结算账户四桶余额（冻结余额、可提现余额、提现中金额、待抵扣欠款）、待抵扣欠款自动抵扣与禁止提现规则、账户止付与解除止付、提现申请审批通过/驳回/自动审核、打款执行单成功核销/明确失败原单重试与终止、超时未知状态自动查单与滞留告警、人工核销适用场景与限制及常见问题排查；frontmatter 含 `audience: [TENANT]`、`module: settlement`、`routes: ["/tenant/settlement/accounts", "/tenant/settlement/ledger", "/tenant/settlement/withdrawals", "/tenant/settlement/payouts"]`。
  - 新增 `docs/help/tenant/05-system-export-and-audit.md`：覆盖业务配置全部字段、默认值与边界（自动审核分销商、自购返佣、售后期 1~90 天、最大分润层级 1~3 级、最低提现金额、提现手续费率、自动审核额度上限）、外部渠道配置与密钥一次性展示/轮换/启停、开放回调七类事件与验签/防重放/幂等排查、8 类业务单据受控导出（93 天窗口、10,000 行上限、每 10 秒 1 次限流、仅脱敏列、CSV 防公式注入与审计）、操作日志检索与外部智能体 OAuth 2.1 委托授权（5 个只读业务域）及撤销说明；frontmatter 含 `audience: [TENANT]`、`module: system`、`routes: ["/tenant/system/setting", "/tenant/system/channels", "/tenant/system/callbacks", "/tenant/system/audit-logs", "/tenant/profile/agent-grants"]`。
  - 新增 `docs/help/platform/01-tenant-governance.md`：覆盖租户列表与详情、租户开通（唯一且不可改编码、原子创建默认配置/内置角色/初始管理员）、启用/停用影响（立即拦截业务、分销商端、开放回调、外部智能体与帮助助手并递增全员令牌版本）、租户基础信息与业务配置快照调整边界、重置租户账号密码（令牌版本递增并单账号强制下线）与强制踢出全员（全部在线会话失效）；frontmatter 含 `audience: [PLATFORM]`、`module: platform`、`routes: ["/platform/tenants"]`。
  - 新增 `docs/help/platform/02-platform-admins.md`：覆盖平台超级管理员列表检索、新增（用户名唯一、密码 8~64 位含字母和数字）、启用/禁用（踢出在线会话、自身与最后启用管理员防锁死保护）、软删除、平台端登录安全（5 次失败锁定 15 分钟、改密强制下线与审计）以及平台端与租户端会话/令牌/外部智能体授权通道隔离说明；frontmatter 含 `audience: [PLATFORM]`、`module: platform`、`routes: ["/platform/admins"]`。
  - 术语对齐 `GLOSSARY.md` 与 `docs/product-specs/core-business-flows.md`，正文未出现数据库表名、Java 类名、SQL、`/api/` 路径、真实密钥或敏感信息。
- 验证命令与结果：
  - `rg -n "dst_|ord_|cms_|tnt_|cmn_|agt_|ai_|int_|stl_|/api/|SELECT |INSERT |UPDATE |DELETE |\.java|\.sql" docs/help/tenant/04-*.md docs/help/tenant/05-*.md docs/help/platform/*.md`：无命中（退出码 1），确认无表名、`/api/` 路径与研发内部引用。
  - 禁用同义词扫描（覆盖 `GLOSSARY.md` 各 `_Avoid_` 词条）：首轮命中 `锁定期间`、`注销`、`提现单号`/`打款单号`、`不可撤回`、`TraceId`、`用户 ID` 等易误判表达，已全部改写；复扫无命中（退出码 1），并确认无真实密钥或敏感数据。
  - `CXL_AI_COPILOT_KIT_DIR=/Volumes/Data_Mac/Workspace/orca/workspaces/cxl-ai-copilot-kit node scripts/build-knowledge-bundle.mjs`：退出码 0，输出 `chunks=98 helpDocs=7 specDocs=1 routes=22 glossary=33 unsupported=0 guards=0`、`bundleBytes=28379`；解压产物核对 4 篇新增帮助文档的 `audience` 分别为 `TENANT`/`TENANT`/`PLATFORM`/`PLATFORM`，`module` 分别为 `settlement`/`system`/`platform`/`platform`，通过 `zh-CN-strict` 语言门禁。
  - `node scripts/build-knowledge-bundle.mjs --check`：输出 `KnowledgeBundle check passed: dms-app/src/main/resources/assistant-knowledge`（退出码 0）；`git status --short` 仅显示新增的 4 篇文档与 `docs/help/platform/` 目录（生成物已被忽略）。
- 剩余未完成项：
  - 无（T15b 的 `frontmatter` 中 `/tenant/profile/agent-grants` 前端路由与「外部智能体」操作日志筛选通道由并行任务补齐；本任务未修改任何代码文件、`GLOSSARY.md`、`scripts/` 或租户端 01~03 帮助文档）。
