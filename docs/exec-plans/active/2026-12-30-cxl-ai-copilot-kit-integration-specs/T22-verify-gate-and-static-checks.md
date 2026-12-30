# T22：基础范围全量门禁校验（`make verify` + 静态检验）

## 任务元数据

- **任务编号**：T22（主工作树串行收口层）
- **前置依赖**：T20、T21
- **关联 Issue**：Issue #24
- **预估完成时长**：5 分钟
- **难度评分**：2 / 4
- **委派智能体**：`pi`
- **工作树**：不开新工作树（主工作树 `/Volumes/Data_Mac/Workspace/orca/workspaces/ld-distro-dms/接入AI-copilot`）
- **分支**：`seraphcxl8521/接入AI-copilot`
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-integration.md](../2026-12-30-cxl-ai-copilot-kit-integration.md)

## 目标与参考

在主工作树执行全量基础门禁校验，产出一份完整、可复核的命令与实测输出记录，为 `T23` 登记 `docs/QUALITY_SCORE.md` 与最终交付提供客观依据。

## 精准改动清单

1. 执行统一一键门禁 `make verify`（覆盖 `build-knowledge`、`generate-db-schema` 无漂移、`verify-demo-seed`、10 模块后端全部单测与架构/Schema 守卫、`frontend-admin` 类型/Vitest/构建、`frontend-mobile` 类型/构建）。
2. 执行运维静态校验：
   - `docker compose -f deploy/local/docker-compose.yml config`
   - `docker compose --env-file deploy/prod/single-node/.env.example -f deploy/prod/single-node/docker-compose.yml config`
   - `docker build --check -f deploy/docker/backend.Dockerfile .` 与 `web.Dockerfile`
   - Nginx 模板校验（`nginx -t` 并核对 `/oauth/consent` 未被反代劫持）
3. 执行全仓相对 Markdown 链接校验（确认 0 死链）与 `git status` 检查（确认 0 预编译二进制产物污染仓库）。
4. 如遇失败，先定位原因修复至全部通过后再记录最终实测数据。

## 禁止改动范围

- 严禁跳测或注释测试断言；严禁修改 `docs/QUALITY_SCORE.md` 或移动计划文件（由 `T23` 负责）。

## 基础范围自检与交付标准

- 上述门禁命令退出码全为 `0`，各模块通过数与校验输出完整记录在下方「已完成记录」。
- 在主分支提交（若有小修复与 Spec 记录）并填写下方「已完成记录」。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新改动，将已跑完命令的输出与剩余待验证项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Pending
- 已完成改动：
- 验证命令与结果：
- 剩余未完成项：
