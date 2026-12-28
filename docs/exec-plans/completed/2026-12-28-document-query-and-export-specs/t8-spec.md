你是阶段 3 收口子任务 T8 的执行智能体（全量门禁回归与文档归档）。

## 任务目标
按照 Issue #9、`013` 设计文档与 `docs/PLANS.md` 归档规则：
1. 在主工作树运行全量后端单元测试与真实 MySQL + Redis 集成测试门禁：
   - `make generate-db-schema`（确认 `docs/generated/db-schema.md` 无漂移）
   - `make verify-backend`（记录各模块精确通过数）
   - `make verify-integration`（主工作树已备好 `.env` 且 MySQL/Redis 已 Healthy；记录总通过数）
2. 若有任何历史测试或新测试失败，**立即汇报失败详情**（不要掩盖、不要跳过或篡改断言）；如全绿则继续更新文档。
3. 更新文档（均用中文）：
   - `docs/QUALITY_SCORE.md`：登记本次 `make verify-backend`、`make verify-integration` 实测命令、模块测试数、Schema SHA-256（`c196515b...` 以实际为准）与新增集成测试结果。
   - `AGENTS.md`：在“当前状态”中简洁补充本次 `feat/document-query-csv-export`（Issue #9 / `013` 设计文档）已完成落地与最新验证数字（注意不要删除既有已验收历史记录）。
   - `docs/PLANS.md`：在已完成计划列表中补充本计划链接。
   - 完善 `docs/exec-plans/active/2026-12-28-document-query-and-export.md` 的「结果（完成时填写）」章节（实测证据、与计划的偏差如 T7 熔断拆细为 T7a/T7b-1/T7b-2、遗留项），将状态改为 `Completed`，连同 `handoff-t7.md` 与 `2026-12-28-document-query-and-export-specs/` 一起移动到 `docs/exec-plans/completed/`（确保 `docs/exec-plans/active/.gitkeep` 保留）。
4. 使用中文 commit message 在当前主分支提交全部改动（**不要 push，也不要修改 PR**，由协调者统一推送并更新 Draft PR #10）。

## 允许修改的文件范围
- `docs/QUALITY_SCORE.md`
- `AGENTS.md`
- `docs/PLANS.md`
- `docs/exec-plans/active/**`（移动到 `docs/exec-plans/completed/`）
- `docs/exec-plans/completed/**`

## 交付与汇报
完成后汇报：
- `make generate-db-schema` / `make verify-backend`（各模块通过数） / `make verify-integration`（总通过数）精确输出摘要；
- 改动与归档文件清单；
- commit hash。
Placement: this machine (local), the user named it.
