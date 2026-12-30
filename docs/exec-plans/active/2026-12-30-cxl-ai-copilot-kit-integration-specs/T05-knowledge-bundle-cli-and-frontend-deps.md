# T05：知识包编译脚本、`Makefile` 与前端 kit 依赖

## 任务元数据

- **任务编号**：T05（DAG 零依赖基础层，优先级 P0）
- **前置依赖**：无
- **关联 Issue**：Issue #24
- **预估完成时长**：5 分钟
- **难度评分**：2 / 4
- **委派智能体**：`pi`
- **工作树**：新开独立工作树 `../ld-distro-dms-ai-t05`
- **分支**：`ai/t05-knowledge-cli`（基于主分支最新 `HEAD` 切出）
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-integration.md](../2026-12-30-cxl-ai-copilot-kit-integration.md)

## 目标与参考

接入 `@cxl-ai/knowledge-bundle-cli` 编写 DMS 确定性知识包编译脚本，在 `Makefile` 增补 `build-knowledge` 目标与 Docker BuildKit `cxl_kit` 上下文参数，并在 `frontend-admin` 声明 `@cxl-ai/ai-assistant-core` / `@cxl-ai/ai-assistant-vue` 本地依赖，为前端下游任务解锁依赖。

参考：`../ld-car-dealership-erp/scripts/build-knowledge-bundle.mjs`、`../cxl-ai-copilot-kit/packages/knowledge-bundle-cli/src/index.mjs`。

## 精准改动清单

1. 新增 `scripts/build-knowledge-bundle.mjs`：
   - 语料源：`GLOSSARY.md`、`docs/product-specs/core-business-flows.md`、`docs/help/tenant/*.md`、`docs/help/platform/*.md`；
   - 解析 `frontend-admin/src/router/modules/*.ts` 自动抽取 `/tenant/*` 与 `/platform/*` 路由标题、分组、权限码与受众（`TENANT`/`PLATFORM`）作为授权站内入口白名单；
   - 通过 `CXL_AI_COPILOT_KIT_DIR`（默认 `../cxl-ai-copilot-kit`）加载 `@cxl-ai/knowledge-bundle-cli` 编译确定性 `knowledge-bundle.json.gz` 与 `manifest.json` 输出至 `dms-app/src/main/resources/assistant-knowledge/`（支持 `--check` 门禁校验）。
2. 修改 `Makefile`：
   - 新增 `CXL_AI_COPILOT_KIT_DIR ?= ../cxl-ai-copilot-kit` 与 `build-knowledge` 目标，并将 `build-knowledge` 挂入 `verify`；
   - 在 `docker-build` 传参 `--build-context cxl_kit="$(CXL_AI_COPILOT_KIT_DIR)"`。
3. 修改 `frontend-admin/package.json`（及按需 `frontend-admin/pnpm-workspace.yaml`）：
   - 声明 `@cxl-ai/ai-assistant-core` 与 `@cxl-ai/ai-assistant-vue` 阶段 1 本地包依赖（严禁提交预编译二进制进仓库）。

## 禁止改动范围

- 严禁修改 `frontend-admin/src/**`、`dms-app/src/main/java/**`、`docs/help/**`、`V1__init_schema.sql` 或 `deploy/**`。

## 基础范围自检与交付标准

- 执行 `node --check scripts/build-knowledge-bundle.mjs` 与 `make -n build-knowledge` 通过。
- 在 `T04a`/`T04b` 尚未合流时对空 `docs/help/` 目录具备清晰容错，且不硬编码个人绝对路径。
- 在分支 `ai/t05-knowledge-cli` 提交改动并填写下方「已完成记录」。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新改动，提交已完成文件并将已完成清单与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Pending
- 已完成改动：
- 验证命令与结果：
- 剩余未完成项：
