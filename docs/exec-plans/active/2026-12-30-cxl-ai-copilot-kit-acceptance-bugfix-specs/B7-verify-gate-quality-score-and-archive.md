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

- 状态：Pending
- 已完成改动：
- 验证命令与结果：
- 剩余未完成项：
