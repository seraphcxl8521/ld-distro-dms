# T06b：Docker BuildKit `cxl_kit` 与 Compose 变量透传

## 任务元数据

- **任务编号**：T06b（DAG 零依赖基础层，优先级 P2）
- **前置依赖**：无
- **关联 Issue**：Issue #24
- **预估完成时长**：5 分钟
- **难度评分**：3 / 4
- **委派智能体**：`claude`
- **工作树**：新开独立工作树 `../ld-distro-dms-ai-t06b`
- **分支**：`ai/t06b-docker-buildkit`（基于主分支最新 `HEAD` 切出）
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-integration.md](../2026-12-30-cxl-ai-copilot-kit-integration.md)

## 目标与参考

改造 `backend.Dockerfile`、`web.Dockerfile` 与本地/单机生产 Docker Compose 编排，通过 BuildKit `additional_contexts`（`cxl_kit: ${CXL_AI_COPILOT_KIT_DIR:-../cxl-ai-copilot-kit}`）在构建阶段内编译安装基础库与知识包（零二进制入仓），并显式透传 `DMS_AI_*` 与 `DMS_AGENT_*` 环境变量。

参考：`../ld-car-dealership-erp/deploy/docker/backend.Dockerfile`、`../ld-car-dealership-erp/deploy/docker/web.Dockerfile`、`../ld-car-dealership-erp/deploy/local/docker-compose.yml`。

## 精准改动清单

1. 修改 `deploy/docker/backend.Dockerfile`：
   - 启用 `# syntax=docker/dockerfile:1`；
   - 在构建阶段通过 `COPY --from=cxl_kit /java /tmp/cxl-kit/java` 先编译安装 `com.cxl.ai:*` 到容器本地 `~/.m2`，再复制 DMS 10 模块 `pom.xml`（含 `dms-assistant`、`dms-agent`）与源码打包可执行 jar；
   - 保持非 root 运行用户、固定基础镜像标签、`/actuator/health/readiness` 健康检查与 `STOPSIGNAL SIGTERM`。
2. 修改 `deploy/docker/web.Dockerfile`：
   - 启用 `# syntax=docker/dockerfile:1`；
   - 通过 `COPY --from=cxl_kit /packages /tmp/cxl-kit/packages` 在容器内构建并供应 `@cxl-ai/ai-assistant-core` / `@cxl-ai/ai-assistant-vue`，再构建 `frontend-admin` 产出 `dist/`。
3. 修改 `deploy/local/docker-compose.yml` 与 `deploy/prod/single-node/docker-compose.yml`（及 `deploy/prod/single-node/.env.example` 如有）：
   - `build.additional_contexts` 声明 `cxl_kit: ${CXL_AI_COPILOT_KIT_DIR:-../cxl-ai-copilot-kit}`；
   - `dms-app` `environment` 显式透传全部 `DMS_AI_*` 与 `DMS_AGENT_*` 变量（不改端口收敛红线：MySQL/Redis 零宿主机暴露、`dms-app` 仅绑定回环 `127.0.0.1:18080:8080`）。

## 禁止改动范围

- 严禁修改 `deploy/docker/nginx/**`、`deploy/frp/**`、`Makefile`、根目录 `.env.example` 或源码文件。

## 基础范围自检与交付标准

- 执行 `docker build --check -f deploy/docker/backend.Dockerfile .`、`docker build --check -f deploy/docker/web.Dockerfile .` 与两份 `docker compose config` 均通过。
- 确认零硬编码密钥、无 `latest` 运行镜像引用。
- 在分支 `ai/t06b-docker-buildkit` 提交改动并填写下方「已完成记录」。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新改动，提交已完成文件并将已完成清单与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Completed（有一项上游既有阻塞与验证命令差异，见下方「验证命令与结果」「剩余未完成项」）
- 已完成改动：
  - `deploy/docker/backend.Dockerfile`：
    - 新增 `kb-builder`（`node:22-alpine`，`--platform=$BUILDPLATFORM`）构建阶段：从 `cxl_kit` 上下文取 `packages/knowledge-bundle-cli/src`，复制 `scripts/build-knowledge-bundle.mjs`、`GLOSSARY.md`、`docs/help`、`docs/product-specs`、`frontend-admin/src` 在容器内生成 `assistant-knowledge/` 知识包；
    - `builder` 阶段先 `COPY deploy/docker/maven-settings.xml /root/.m2/settings.xml` 与 `COPY --from=cxl_kit /java /tmp/cxl-kit/java`，执行 `mvn -B -ntp -f /tmp/cxl-kit/java/pom.xml -DskipTests install` 安装 `com.cxl.ai:*` 到构建容器本地 `~/.m2`；
    - 复制 10 个模块 `pom.xml`（新增 `dms-assistant`、`dms-agent`）并 `dependency:go-offline`，再复制 10 个模块源码、叠加 `kb-builder` 产出的 `assistant-knowledge/`，`install` 后 `package spring-boot:repackage` 打包可执行 jar；
    - 运行阶段保持既有 `eclipse-temurin:21-jre-alpine` 固定标签、非 root 用户 `dms`、`/actuator/health/readiness` 健康检查与 `STOPSIGNAL SIGTERM`。
  - `deploy/docker/web.Dockerfile`：
    - 新增 `kit-builder`（`node:22-alpine`，`--platform=$BUILDPLATFORM`）阶段：从 `cxl_kit` 上下文复制 kit workspace 元数据与 `ai-assistant-core` / `ai-assistant-vue` / `knowledge-bundle-cli` 包源，容器内 `pnpm install --frozen-lockfile` 并构建 `@cxl-ai/ai-assistant-core`、`@cxl-ai/ai-assistant-vue`（参考 ERP 先例的按文件复制，替代任务描述的 `COPY --from=cxl_kit /packages /tmp/cxl-kit/packages` 整目录复制，避免带入 kit 宿主 `node_modules`/`dist`）；
    - `builder` 阶段将两包 `package.json` 与 `dist` 投放到 `/cxl-ai-copilot-kit/packages/*`（对齐 `frontend-admin` 的 `file:../../cxl-ai-copilot-kit/...` 路径），`pnpm install --frozen-lockfile` 后构建 `frontend-admin` 产出 `dist/`；运行阶段保持 `nginx:1.27-alpine` 与原有健康检查不变。
  - `deploy/local/docker-compose.yml` 与 `deploy/prod/single-node/docker-compose.yml`：
    - `dms-app` / `dms-web` 的 `build.additional_contexts` 声明 `cxl_kit`，默认值按 Compose 解析规则（相对 Compose 文件所在目录）分别取 `../../../cxl-ai-copilot-kit` 与 `../../../../cxl-ai-copilot-kit`，经 `docker compose config` 实测均解析到同级的 `/Volumes/Data_Mac/Workspace/orca/workspaces/cxl-ai-copilot-kit`（任务文字 `../cxl-ai-copilot-kit` 若写在 Compose 内会解析到不存在的 `deploy/...` 目录，故按实际目录层级修正）；
    - `dms-app.environment` 显式透传全部 `DMS_AI_*`（10 个）与 `DMS_AGENT_*`（8 个）变量；local 使用 `local-dev-*` 占位默认值（与既有本地默认值风格一致），prod 默认留空由 T07 的 `ProductionSecurityValidator` Fail-Fast 校验；端口收敛策略未改（prod MySQL/Redis 无宿主机端口、`dms-app` 仅 `127.0.0.1:18080:8080`，local MySQL/Redis/dms-app/dms-web 仍全部绑定 `127.0.0.1`）。
  - `deploy/prod/single-node/.env.example`：补充 `DMS_AI_*`、`DMS_AGENT_*` 占位模板（JWT Secret 为 `CHANGE_ME_*` 占位，无真实密钥）。
  - `.dockerignore`：`docs/` 改为 `docs/*` 并豁免 `docs/help`、`docs/help/*`、`docs/product-specs`、`docs/product-specs/*` 供后端镜像构建知识包；忽略本机生成的 `dms-app/src/main/resources/assistant-knowledge/` 避免预编译产物进入构建上下文。
- 验证命令与结果：
  - `docker build --check --build-context cxl_kit=/Volumes/Data_Mac/Workspace/orca/workspaces/cxl-ai-copilot-kit -f deploy/docker/backend.Dockerfile .` → `Check complete, no warnings found.`，exit 0。
  - `docker build --check --build-context cxl_kit=/Volumes/Data_Mac/Workspace/orca/workspaces/cxl-ai-copilot-kit -f deploy/docker/web.Dockerfile .` → `Check complete, no warnings found.`，exit 0。
  - 未带 `--build-context` 的裸命令 `docker build --check -f ... .`：BuildKit 会把 `--from=cxl_kit` 当远端镜像解析并报 `cxl_kit: pull access denied`（exit 1）；这是 BuildKit 命名上下文校验的固有限制，需与 `Makefile docker-build` 一致显式传 `--build-context cxl_kit="$CXL_AI_COPILOT_KIT_DIR"`。
  - `docker compose -f deploy/local/docker-compose.yml config` → exit 0；两份服务 `additional_contexts.cxl_kit` 均为 `/Volumes/Data_Mac/Workspace/orca/workspaces/cxl-ai-copilot-kit`，`dms-app.environment` 含全部 `DMS_AI_*`/`DMS_AGENT_*`。
  - `docker compose --env-file deploy/prod/single-node/.env.example -f deploy/prod/single-node/docker-compose.yml config` → exit 0；`cxl_kit` 解析同上，环境变量透传齐全。
  - `docker build --build-context cxl_kit=... --target kit-builder -f deploy/docker/web.Dockerfile .` → 成功（容器内 pnpm install + 两包 `tsc` 构建通过）。
  - `docker build --build-context cxl_kit=... --target builder -f deploy/docker/web.Dockerfile .` → 成功（`frontend-admin` 在容器内 `pnpm build` 产出 `dist/`，`✓ built in 3.57s`）。
  - `docker build --build-context cxl_kit=... --target kb-builder -f deploy/docker/backend.Dockerfile .` → 失败于既有语料问题：`KnowledgeBundle coverage check failed: - route missing explicit authorities: /tenant/profile/agent-grants`（T15b 新增路由 `meta` 仅含 `channel/title/hidden` 缺 `permission`，本地直接运行 `node scripts/build-knowledge-bundle.mjs` 同样失败）；`.dockerignore` 豁免与 COPY 均在容器内生效，失败与该改动无关。
  - 静态检查：新增行无 `latest` 镜像引用、无真实密钥；`git diff --name-only` 仅 6 个文件（`.dockerignore`、两个 Dockerfile、两份 compose、单机 `.env.example`），未触碰禁止范围。
- 剩余未完成项：
  - 后端镜像端到端 `docker build --target builder` 未完成：被上游既有的 `/tenant/profile/agent-grants` 路由缺少显式 `permission` 导致的知识包编译失败阻塞（需由 T15b/T19/T22 或负责人补齐该路由 `meta.permission`，属本任务禁止改动的源码范围）；修复后即可验证完整后端镜像构建。
  - 本任务未修改 `scripts/build-knowledge-bundle.mjs`，知识包输出目录为 `dms-app/src/main/resources/assistant-knowledge/`，而 kit `KnowledgeBundleLoader` 默认读取 classpath `/knowledge-bundle/` 或 `DMS_AI_KNOWLEDGE_DIR` 文件目录，运行时加载路径映射需在 T07/T19 配置与收口阶段确认。
