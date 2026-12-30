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

- 状态：Done
- 已完成改动：
  - 修改 `Makefile` `verify-frontend`：在本工作树（嵌套于主仓目录下）中，`frontend-admin/package.json` 的 `file:../../cxl-ai-copilot-kit` 会多解析一级目录；目标在检测到同级 `../cxl-ai-copilot-kit` 缺失时，临时创建指向 `$(CXL_AI_COPILOT_KIT_DIR)` 的链接供 `pnpm install` 使用，退出时清理（同级布局不受影响）。未修改业务源码、测试断言、`docs/QUALITY_SCORE.md` 或计划归档。
- 验证命令与结果：
  - `make verify` → 退出码 `0`：
    - `build-knowledge`：`chunks=98 helpDocs=7 specDocs=1 routes=23 glossary=37 unsupported=0 guards=0`，`manifest.sha256=6c7e8bf53017d44d18f434616a0656f39c16057e54a6e3551e1ba138ba4678a2`。
    - `generate-db-schema`：`Generated docs/generated/db-schema.md with 31 tables (sha256=244b985a17129e52e7cc35c95e87fa509a3e1a47cb01694f6bcbcba3adc961b2)`，无漂移。
    - `verify-demo-seed`：`demo_seed.sql 与生成器输出一致`。
    - `verify-backend`：`BUILD SUCCESS`；各模块 `Tests run` 均为 `Failures: 0, Errors: 0, Skipped: 0`：`dms-common` 64、`dms-tenant-iam` 152、`dms-distributor` 118、`dms-order` 138、`dms-commission` 204、`dms-settlement` 125、`dms-integration` 76、`dms-assistant` 31、`dms-agent` 86、`dms-app` 420（合计 1414）。
    - `verify-frontend`：`frontend-admin` `vue-tsc --noEmit` 通过，Vitest `Test Files 20 passed (20)` / `Tests 105 passed (105)`，`vite build` `✓ built in 3.28s`；`frontend-mobile` `vue-tsc --noEmit` 通过，H5 与 `mp-weixin` 构建均输出 `DONE  Build complete.`。
  - `docker compose -f deploy/local/docker-compose.yml config` → 退出码 `0`。
  - `docker compose --env-file deploy/prod/single-node/.env.example -f deploy/prod/single-node/docker-compose.yml config` → 退出码 `0`。
  - `docker build --check --build-context cxl_kit=/Volumes/Data_Mac/Workspace/orca/workspaces/cxl-ai-copilot-kit -f deploy/docker/backend.Dockerfile .` → 退出码 `0`，`Check complete, no warnings found.`；`web.Dockerfile` 同命令 → 退出码 `0`，`Check complete, no warnings found.`。
  - 裸命令 `docker build --check -f deploy/docker/backend.Dockerfile .` 与 `web.Dockerfile` 均退出码 `1`（`cxl_kit: pull access denied`，BuildKit 将命名上下文当远端镜像解析；与 T06b 已记录的固有限制一致，需按 `Makefile docker-build` 显式传 `--build-context cxl_kit=...`）。
  - Nginx 模板校验：将 `deploy/docker/nginx/default.conf.template` 按 `web.Dockerfile` 方式打入测试镜像后运行 `nginx -t` → 退出码 `0`，`syntax is ok` / `test is successful`；容器内 `curl` 验证 `/` 返回 `200`、`/oauth/consent` 返回本地 SPA `index.html` `200`（未反代）、`/oauth/token` 反代上游返回 `502`；模板中 `/oauth/*` 均为精确 `location =`（无 `/oauth/` 前缀反代）。
  - 全仓相对 Markdown 链接校验（Node 脚本，排除 `node_modules`/`target`/`dist`/`.git` 等）→ `checked 203 docs, 555 relative links, dead=0`，退出码 `0`。
  - `git status --short` 仅显示 `Makefile` 与本 Spec 两个改动文件，无预编译二进制产物入库；生成物（`knowledge-bundle/`、`demo_seed.sql`、`db-schema.md`）均已由门禁校验且无漂移。
- 剩余未完成项：无（`docs/QUALITY_SCORE.md` 登记与计划归档由 T23 负责；裸 `docker build --check` 需按上述带 `--build-context cxl_kit=...` 方式执行）。
