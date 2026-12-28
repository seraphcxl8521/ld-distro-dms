你是独立集成验收任务 A1（静态合规、Schema 门禁与 OpenAPI 契约审计）的执行智能体（`codex`）。

## 严格约束（必读）
- **只验不改**：严禁修改任何源码/配置/文档，严禁 `git commit`。
- **绝对不动环境**：严禁启停 Docker/Colima/MySQL/Redis/Java 进程，严禁 `kill`/`pkill`。
- 覆盖大范围核心要点，不追求无意义全量罗列，控制在 ~4 分钟内完成。

## 验收环境
- 主工作树：`/Volumes/Data_Mac/Workspace/orca/workspaces/ld-distro-dms-export`
- 已运行的主实例 OpenAPI 地址：`http://127.0.0.1:18501/v3/api-docs`

## 验收清单
1. **Schema 门禁与 SHA-256 零漂移**：
   - 计算 `dms-app/src/main/resources/db/migration/V1__init_schema.sql` 的 SHA-256，核对与 `docs/generated/db-schema.md` 中记录值完全一致（`c196515b39b3075dac7d5704cafe11336f58495457e1f12678e91a52aa5a0592`）；
   - 确认新增的 8 个业务时间列（`ord_distribution_order.paid_at/shipped_at/closed_at`、`ord_reverse_order.applied_at/closed_at`、`cms_commission_record.reversed_at`、`stl_withdrawal_request.paid_at/terminated_at`、`stl_payout_order.failed_at`）均已存在且类型 `DATETIME(3)`（注意实为 9 列，请以实际为准如实记录）。
2. **源码安全静态审计**：
   - 扫描 `dms-order`、`dms-commission`、`dms-settlement`、`dms-integration`、`dms-common`、`dms-app` 的 `src/main`：确认 0 处 `${...}` MyBatis 动态 SQL 插值、0 处 `.last(`、0 处跨模块 Mapper/表直查；
   - 核查导出 Controller（租户 8 导出 + 分销商 6 导出）：租户导出是否全部具备 `export:execute` + 对应域读权限 `SaMode.AND` 注解；提现导出是否仅输出 `payeeInfoMasked`（绝无明文解密调用）；`filterSummary` 是否无 PII。
3. **OpenAPI 契约完整性**（请求 `http://127.0.0.1:18501/v3/api-docs`）：
   - 确认新增列表端点存在：`GET /api/tenant/v1/orders/items`、`GET /api/distributor/v1/orders/items`、`GET /api/tenant/v1/settlement/payouts`；
   - 确认租户端 8 个导出端点与分销商端 6 个导出端点全部注册，且**不存在**分销商端逆向订单/打款执行单导出端点；
   - 抽检列表端点参数是否统一为 `timeField`/`from`/`to`/`sortBy`/`sortDir`（确认分润端点已无旧的 `createdFrom`/`createdTo`/`sortOrder`）。

## 交付与汇报
完成后用中文汇报：逐项 PASS/FAIL 判定、精确断言计数、发现的缺陷或观察项（若有，附文件路径与行号或响应证据）。
Placement: this machine (local), the user named it.
