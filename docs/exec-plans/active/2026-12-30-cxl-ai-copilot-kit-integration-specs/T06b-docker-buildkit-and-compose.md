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

- 状态：Pending
- 已完成改动：
- 验证命令与结果：
- 剩余未完成项：
