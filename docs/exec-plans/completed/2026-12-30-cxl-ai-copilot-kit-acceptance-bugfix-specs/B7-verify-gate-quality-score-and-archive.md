# B7：基础范围 `make verify` 门禁、登记 `QUALITY_SCORE.md` 与归档修复计划

## 任务元数据

- **任务编号**：B7（主工作树串行收口层）
- **前置依赖**：B6
- **关联 Issue / PR**：Issue #24 / Draft PR #25
- **预估完成时长**：5 分钟
- **难度评分**：2 / 4
- **委派智能体**：`pi`
- **工作树**：不开新工作树（主工作树 `/Volumes/Data_Mac/Workspace/orca/workspaces/ld-distro-dms/接入AI-copilot`）
- **分支**：`seraphcxl8521/接入AI-copilot`
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-acceptance-bugfix.md](../2026-12-30-cxl-ai-copilot-kit-acceptance-bugfix.md)

## 目标与根因

在 `B1`–`B6` 合流与定向回归通过后，执行统一全量基础门禁 `make verify`，将修复范围与实测证据客观登记至 `docs/QUALITY_SCORE.md`（明确注明待下一轮 `codex` 定向复测确认 Passing），归档修复主计划与 7 份 Spec，并在 Draft PR `#25` 评论修复完成摘要。

参考：`docs/PLANS.md`、`docs/QUALITY_SCORE.md`。

## 精准改动清单

1. 运行统一全量门禁 `make verify`（覆盖 `build-knowledge`、`generate-db-schema` 31 表无漂移、`verify-demo-seed`、10 模块后端单测、`frontend-admin` 类型/Vitest/构建、`frontend-mobile` 类型/构建）。
2. 更新 `docs/QUALITY_SCORE.md`：
   - 登记本次验收缺陷修复（High D1、High D-A7-02/D-A9-01、Medium D2/D-A8-01 及 Low-1/Low-2/Low-4）与 `make verify` 实测命令/通过数；
   - 明确标注状态为「已修复并通过门禁，待下一轮 `codex` 定向复测闭环（真实隔离环境重测为 `Not measured`）」。
3. 回填主计划「结果」节、将状态更新为 `Completed`，并将主计划与 `2026-12-30-cxl-ai-copilot-kit-acceptance-bugfix-specs/` 从 `docs/exec-plans/active/` 归档至 `docs/exec-plans/completed/`（保留 `docs/exec-plans/active/.gitkeep`）；同步更新 `docs/PLANS.md` 索引。
4. 校验全仓相对 Markdown 链接 0 死链；提交并推送至 `origin/seraphcxl8521/接入AI-copilot`，在 Draft PR `#25` 评论修复结果与复测入口说明。

## 禁止改动范围

- 严禁修改业务源码或跳过失败测试；严禁伪造未实际执行的测试结果或跳过定向复测直接宣称验收 `Passing`。

## 基础范围自检与交付标准

- `make verify` 退出码 `0`；`docs/exec-plans/active/` 仅余 `.gitkeep`；全仓相对 Markdown 链接 `dead=0`；Draft PR `#25` 评论发送成功。
- 在主分支提交并填写下方「已完成记录」。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新改动，将已跑完命令的输出与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Completed
- 已完成改动：
  1. 运行统一全量门禁 `make verify` 退出码 0，并核对知识包/Schema 31 表/demo_seed/10 模块后端单测/双端前端类型、Vitest 与构建结果。
  2. 更新 `docs/QUALITY_SCORE.md`：顶部状态与当前基线（产品验收、自动化测试、构建与静态检查、安全与隐私、体验与无障碍、文档完整性）登记验收缺陷修复 B1–B6 结果，新增 2026-12-30 验收缺陷修复验证记录（`make verify` 命令、代码基线提交 `7dfbc24`、后端 10 模块 1426/1426、`frontend-admin` 109/109、链接校验 dead=0），明确标注「已修复并通过门禁，待下一轮 `codex` 定向复测闭环（真实隔离环境重测为 `Not measured`）」。
  3. 回填主计划 `2026-12-30-cxl-ai-copilot-kit-acceptance-bugfix.md` 状态为 `Completed`、B1–B7 任务表打勾、B7 台账行与「结果」节（实际结果/验证证据/与计划的偏差/遗留技术债）；`git mv` 主计划与 `2026-12-30-cxl-ai-copilot-kit-acceptance-bugfix-specs/` 至 `docs/exec-plans/completed/`，`docs/exec-plans/active/` 仅余 `.gitkeep`；同步更新 `docs/PLANS.md` 与 `AGENTS.md` 当前状态。
  4. 运行临时 Node 链接校验脚本校验全仓相对 Markdown 链接 0 死链（排除 `node_modules`/`target`/`dist`/`.git`、忽略行内代码反引号内链接）；提交并推送当前分支，在 Draft PR #25 评论修复摘要与定向复测入口（保持 Draft，不合并）。
- 验证命令与结果：
  - `export JAVA_HOME=/opt/homebrew/opt/openjdk@21 PATH="/opt/homebrew/opt/openjdk@21/bin:$PATH" && make verify` → 退出码 0：`build-knowledge` chunks=98 helpDocs=7 specDocs=1 routes=23 glossary=37 unsupported=0 guards=0；`generate-db-schema` 31 tables（`sha256=244b985a17129e52e7cc35c95e87fa509a3e1a47cb01694f6bcbcba3adc961b2`）无漂移；`verify-demo-seed` 一致；`verify-backend` 后端 10 模块 1426/1426（`dms-common` 64 + `dms-tenant-iam` 152 + `dms-distributor` 118 + `dms-order` 138 + `dms-commission` 204 + `dms-settlement` 125 + `dms-integration` 76 + `dms-assistant` 33 + `dms-agent` 87 + `dms-app` 429，0 failures/errors/skipped）；`verify-frontend` admin `vue-tsc --noEmit` + Vitest 20 文件 109/109 + `vite build`（built in 2.59s），mobile `vue-tsc --noEmit` + `build:h5`/`build:mp-weixin` 均 DONE Build complete。
  - 全仓相对 Markdown 链接校验（临时 Node 脚本，排除 `node_modules`/`target`/`dist`/`.git` 与行内代码反引号内链接）：`checked 221 docs, 600 relative links, dead=0`，退出码 0。
- 剩余未完成项：无（下一轮 `codex` 定向复测闭环与真实隔离环境重测为 `Not measured`，不在本任务范围）。
