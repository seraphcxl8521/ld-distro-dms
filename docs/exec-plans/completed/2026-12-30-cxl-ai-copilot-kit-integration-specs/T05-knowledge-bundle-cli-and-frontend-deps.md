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

- 状态：Done
- 已完成改动：
  - 新增 `scripts/build-knowledge-bundle.mjs`：以 `GLOSSARY.md`、`docs/product-specs/core-business-flows.md`、`docs/help/tenant/*.md`、`docs/help/platform/*.md` 为语料，通过 `CXL_AI_COPILOT_KIT_DIR`（默认 `../cxl-ai-copilot-kit`）加载 `@cxl-ai/knowledge-bundle-cli`，解析 `frontend-admin/src/router/modules/*.ts` 的 `/tenant/*` 与 `/platform/*` 静态路由标题、权限码、模块与 `TENANT`/`PLATFORM` 受众，输出确定性 `knowledge-bundle.json.gz` 与 `manifest.json` 到 `dms-app/src/main/resources/assistant-knowledge/`，支持 `--check` 门禁校验；`docs/help/` 缺失或为空时输出明确提示并跳过帮助语料，不失败。
  - 修改 `Makefile`：新增 `CXL_AI_COPILOT_KIT_DIR ?= ../cxl-ai-copilot-kit` 与 `build-knowledge` 目标，将 `build-knowledge` 挂入 `verify`，并为 `docker-build` 两条 buildx 命令增加 `--build-context cxl_kit="$(CXL_AI_COPILOT_KIT_DIR)"`。
  - 修改 `frontend-admin/package.json` 与 `frontend-admin/pnpm-workspace.yaml`（及 `frontend-admin/pnpm-lock.yaml`）：声明 `@cxl-ai/ai-assistant-core`、`@cxl-ai/ai-assistant-vue` 本地 `file:` 依赖并添加 `ai-assistant-core` 本地 override。
  - 修改 `.gitignore`：忽略构建期生成的 `dms-app/src/main/resources/assistant-knowledge/`，避免预编译知识包污染仓库。
- 验证命令与结果：
  - `node --check scripts/build-knowledge-bundle.mjs`：通过。
  - `make -n build-knowledge`：输出 `CXL_AI_COPILOT_KIT_DIR="../cxl-ai-copilot-kit" node scripts/build-knowledge-bundle.mjs`，退出码 0；`make -n verify` 首条为 `build-knowledge`，`make -n docker-build` 两条 buildx 均带 `--build-context cxl_kit="../cxl-ai-copilot-kit"`。
  - `node scripts/build-knowledge-bundle.mjs`：空 `docs/help/` 下成功生成知识包（chunks=8 helpDocs=0 specDocs=1 routes=22 glossary=33），输出明确跳过帮助语料提示；临时放入租户/平台 frontmatter 样例后复测 helpDocs=2、`audience` 分别为 `TENANT`/`PLATFORM`、module 分别为 `distributor`/`platform`，随后移除临时目录并重新生成。
  - `node scripts/build-knowledge-bundle.mjs --check`：通过（`KnowledgeBundle check passed`）。
  - `cd frontend-admin && pnpm install --lockfile-only`：成功更新 lockfile，退出码 0。
- 剩余未完成项：
  - `T04a`/`T04b` 合流后需重新执行 `make build-knowledge` 将 7 篇帮助手册纳入知识包；`T06b` 容器化构建需在 Dockerfile 中接入 `scripts/build-knowledge-bundle.mjs` 与生成的 `assistant-knowledge/`。
  - 未在本任务运行全量 `make verify`（包含前后端测试，由 `T22` 收口执行）；未运行 `frontend-admin` 安装后的类型检查与单测（仅新增无引用的本地依赖与 lockfile）。
