# Reliability

> 职责：记录运行环境、部署拓扑、数据库迁移、备份恢复、可观测性与故障处理方案。
> 当前状态：单机生产基线已确认（基线日期：2026-12-29，`192.168.0.200:10020` 单机 Docker Compose + frp/阿里云 ECS `:10020` 外网透传，见 [ADR 014](design-docs/014-ops-baseline-and-single-node-deployment.md)）；Issue #24 起增加 OAuth/MCP 协议端点精确反代与 BuildKit `cxl_kit` 容器内编译分发（见 [ADR 015](design-docs/015-cxl-ai-copilot-kit-integration.md)）；发布、备份、恢复与告警脚本已落地，实测演练证据以 [QUALITY_SCORE.md](QUALITY_SCORE.md) 登记为准，未实测项保持 `Not measured`。

## 1. 三环境同源策略

同一套源码与容器镜像定义支撑三种运行模式，消除环境漂移：
1. **本地开发 / 轻量 Demo 环境**：通过根目录 `Makefile` 单命令拉起（如 `make demo-up`），配合独立 `db/demo/` 种子数据用于开发自测与演示。
2. **本地容器仿真环境**：通过 `make local-up` / `make local-down` 管理 `deploy/local/docker-compose.yml`，使用与生产一致的 `dms-app` / `dms-web` 镜像定义、MySQL 8.0、Redis 7 与 Nginx 反代，所有端口仅绑定 `127.0.0.1`（Web `10020`、Backend `18080`、MySQL `13306`、Redis `16379`），用于验证真实 Flyway 迁移、镜像构建与联调。
3. **生产环境**：与仿真环境使用同一份镜像定义与 Compose 服务定义，仅通过外部环境变量与 `prod` Profile 切换；**生产 Profile 严禁加载 `db/demo/` 种子数据**。

## 2. 不可变构建与单机生产基线（`192.168.0.200:10020` + frp/ECS `:10020`）

### 镜像与容器规范
- **禁止生产拉取 `latest`**：所有容器镜像在 CI/构建机编译，按 **Git Commit Short SHA / 发布 Tag** 推送至私有镜像仓库或导出离线包；生产节点只拉取不可变 Tag，严禁在生产服务器现场编译业务源码。
- **容器基线**：多阶段构建减小镜像体积；运行阶段使用非 root 用户；固定基础镜像版本标签（如 `nginx:1.27-alpine`、`eclipse-temurin:21-jre-alpine`、`mysql:8.0`、`redis:7-alpine`）；配置容器级 `HEALTHCHECK` 与 `json-file` 日志轮转（生产 `max-size: "50m"` + `max-file: "5"`）防止打满磁盘。
- **镜像交付**：`Makefile` 提供 `docker-build` / `docker-push` / `docker-save` / `docker-load`，`deploy/docker/backend.Dockerfile` 与 `deploy/docker/web.Dockerfile` 为唯一镜像定义；详细命令见 [deploy/README.md](../deploy/README.md)。

### 当前已确认的单机拓扑

```text
浏览器 / 客户端
  -> 阿里云 ECS :10020（frps TCP 透传；可选 ECS 前置 Nginx HTTPS 终止）
  -> frpc（部署在 192.168.0.200）
  -> 192.168.0.200:10020（dms-web 容器内 Nginx，唯一对外入口）
  -> /api/** 反代至 dms-app:8080（容器内网络）
  -> dms-app 访问 mysql / redis（容器内网络，零宿主机端口暴露）
```

| 逻辑层级 | 职责与隔离红线 | 未来平滑演进方向 |
| --- | --- | --- |
| **入口（frp + 阿里云 ECS `:10020`）** | frpc 将内网 `192.168.0.200:10020` 以 TCP 透传映射至 ECS `:10020`；真实 frpc 配置、Token、域名与证书仅存宿主机，仓库只保留 `deploy/frp/` 脱敏模板；ECS 安全组仅放行必要端口 | 升级为 ECS/Nginx 或 LB 的 HTTPS 终止与证书续期 |
| **应用节点（`192.168.0.200` 单机）** | 运行 `deploy/prod/single-node/docker-compose.yml`：`dms-web` 绑定 `0.0.0.0:${PUBLIC_PORT:-10020}:80`，`dms-app` 仅绑定 `127.0.0.1:18080:8080`（专供本机探针巡检），MySQL/Redis 零宿主机端口暴露；Nginx 屏蔽 `/actuator/**`、`/internal/**`、`/swagger-ui/**`、`/v3/api-docs` 并静态命中 `/favicon.ico` 与 `/favicon.svg` | 应用节点可横向扩多实例并挂 LB（由 ShedLock + Redisson 保障多实例安全），或迁入 K8s |
| **数据层（同机 MySQL 8.0 + Redis 7）** | 数据目录挂载 `${DATA_ROOT:-/data/dms}/mysql` 与 `/data/dms/redis`；MySQL 开启 ROW Binlog、`sync_binlog=1`、`innodb_flush_log_at_trx_commit=1`、慢查询日志与 7 天 Binlog 过期；Redis 开启 `requirepass`、`appendonly yes`、`maxmemory` 与 `volatile-lru` | 仅改连接串即可平滑切换云托管高可用 MySQL + Redis |
| **备份与归档** | 本机 `backup-mysql.sh` 保留全量与 Binlog 备份（全量默认 ≥ 30 天）；配置 `REMOTE_SYNC_TARGET` 后自动 `rsync` 至异机（ECS/备份机/NAS） | 异机同步目标可平滑切换为对象存储私有备份桶（开版本控制、合规留存） |
| **密钥与配置注入** | 宿主机受限 `.env`（`chmod 600`，严禁入 Git）启动注入；加密主密钥必须离线加密备份 | 平滑对接云 KMS / Secret Manager |

- **对象存储（导出文件）**：8 类核心单据/流水导出当前为 [ADR 013](design-docs/013-document-query-time-fields-and-controlled-export.md) 的**同步流式 HTTP CSV 下载**（带限流、审计、防公式注入与 PII 脱敏），一期不依赖对象存储；对象存储留待后续推广海报、附件或大批量导出归档等需求出现时再引入。

### Issue #24 AI 协议端点反代与 BuildKit 构建

- **Nginx 精确透传（防劫持 `/oauth/consent`）**：`deploy/docker/nginx/default.conf.template` 保留 `/actuator*`、`/internal*`、`/swagger-ui*`、`/v3/api-docs*` 的 `404` 与 `/api/` 反代（`proxy_buffering off`、`proxy_read_timeout 180s`，覆盖 `/api/assistant/chat/stream` 的 SSE 流），并新增 8 条精确匹配 `location = ...` 反代至 `http://dms_backend`：`/.well-known/oauth-protected-resource`、`/.well-known/oauth-authorization-server`、`/oauth/authorize`、`/oauth/authorize/decision`、`/oauth/token`、`/oauth/register`、`/oauth/revoke` 与 `/mcp`（`/mcp` 关闭缓冲、`proxy_read_timeout 180s`）。严禁使用 `location /oauth/` 或 `location ^~ /oauth/` 前缀匹配，确保前端 SPA 授权确认页 `/oauth/consent` 落入 `location / { try_files ... /index.html; }` 由 `dms-web` 本地提供；`deploy/frp/ecs-nginx-https.conf.example` 同步保持 `proxy_buffering off` 与 `proxy_read_timeout 180s`。
- **BuildKit `cxl_kit` 容器内编译**：`deploy/docker/backend.Dockerfile` 与 `deploy/docker/web.Dockerfile` 启用 `# syntax=docker/dockerfile:1`；基础库源码通过 BuildKit `additional_contexts` 的 `cxl_kit` 上下文传入（本地 `deploy/local/docker-compose.yml` 默认 `../../../cxl-ai-copilot-kit`，生产 `deploy/prod/single-node/docker-compose.yml` 默认 `../../../../cxl-ai-copilot-kit`，可用 `CXL_AI_COPILOT_KIT_DIR` 覆盖），`Makefile docker-build` 显式传入 `--build-context cxl_kit="$(CXL_AI_COPILOT_KIT_DIR)"`。
  - 后端镜像：`kb-builder` 阶段在容器内运行知识包编译脚本（输出到 classpath `/knowledge-bundle/`，不进仓库），`builder` 阶段在构建容器的本地 Maven 仓库安装基础库 Java 模块后打包 DMS 10 模块可执行 JAR；基础库源码目录必须可被 BuildKit 访问，否则需先设置 `CXL_AI_COPILOT_KIT_DIR`。
  - 前端镜像：`kit-builder` 阶段在容器内构建 `@cxl-ai/ai-assistant-core` / `@cxl-ai/ai-assistant-vue`，再构建 `frontend-admin` 产出 `dist/`；仓库与服务镜像不保存预编译 JAR/npm 缓存。
- **AI 环境变量清单**：Compose 为 `dms-app` 显式透传 `DMS_AI_*` 与 `DMS_AGENT_*` 变量。Spring 配置（`application.yml`）主要消费：`DMS_AI_ENABLED`、`DMS_AI_BASE_URL`、`DMS_AI_API_KEY`、`DMS_AI_MODEL`、`DMS_AI_MAX_TOKENS`、`DMS_AI_TIMEOUT_SECONDS`、`DMS_AI_FIRST_TOKEN_TIMEOUT_SECONDS`、`DMS_AI_RETENTION_DAYS`、`DMS_AI_KNOWLEDGE_DIR`、`DMS_AI_CLEANUP_CRON`、`DMS_AI_RATE_LIMIT_PER_MINUTE`、`DMS_AI_RATE_LIMIT_PER_DAY`；`DMS_AGENT_ENABLED`、`DMS_AGENT_RATE_LIMIT_PER_MINUTE`、`DMS_AGENT_RATE_LIMIT_PER_DAY`、`DMS_AGENT_OAUTH_ISSUER`、`DMS_AGENT_OAUTH_JWT_SECRET`、`DMS_AGENT_DCR_ENABLED`、`DMS_AGENT_ALLOWED_REDIRECT_HOSTS`、`DMS_AGENT_DCR_RATE_LIMIT_PER_MINUTE`、`DMS_AGENT_DCR_RATE_LIMIT_WINDOW_SECONDS`。其中 `DMS_AI_API_KEY` 可留空（自动降级离线知识检索），`DMS_AI_KNOWLEDGE_DIR` 可覆盖 classpath 知识包目录；`prod` profile 下启用 OAuth 时 `ProductionSecurityValidator` 要求注入非占位且至少 32 字节的 `DMS_AGENT_OAUTH_JWT_SECRET` 与非空 `DMS_AGENT_OAUTH_ISSUER`，否则拒绝启动；本地 Compose 仅使用 `local-dev-*` 占位值，真实密钥仅存宿主机受限 `.env`（严禁入 Git）。

## 3. 数据库迁移与 Schema 变更

- **迁移工具**：Flyway 管理 MySQL 8.0 DDL；物理结构快照自动生成至 [generated/db-schema.md](generated/db-schema.md)。
- **迁移执行与版本**：运行期 Flyway 由 Spring Boot 自动配置在应用启动时执行（`spring.flyway.enabled: true`、`locations: classpath:db/migration`、`validate-on-migrate: true`），依赖版本由 Spring Boot `spring-boot-starter-parent` 管理（当前 Spring Boot 3.5.16 对应 Flyway 11.7.2）；`flyway-maven-plugin` 仅用于本地 `make demo-up` 在导入演示种子前初始化 schema，插件版本固定为 11.7.2 与 Boot 管理版本保持一致。
- **V1 压平铁律**：
  - **首次上线前**：所有表结构压平为单一 `V1__init_schema.sql`，保持干净基线。
  - **首次上线后**：严禁修改任何已发布的迁移脚本，所有变更必须追加 `V2+`，并采用 **Expand-and-Contract**（向后兼容先行加列/加表 → 全量发版稳定 → 下窗口清理旧结构）避免锁表与滚动发布中断。

## 4. 数据持久性与备份恢复目标

- **MySQL 持久性**：开启行级 Binlog（`ROW`）与强刷盘策略（`innodb_flush_log_at_trx_commit=1`、`sync_binlog=1`）；数据目录位于持久化数据盘，生产宿主机建议同时开启磁盘快照。
- **全量 + 增量 PITR 备份（单机脚本）**：
  - `deploy/prod/single-node/scripts/backup-mysql.sh full`：每日低峰（建议 02:00）执行 `mysqldump --single-transaction --source-data=2 --routines --triggers --events --hex-blob` 并 gzip 压缩、生成 `.sha256`，按 `BACKUP_RETENTION_DAYS`（默认 **30 天**）清理，成功后写入 `last_full_success` 状态时间戳；
  - `deploy/prod/single-node/scripts/backup-mysql.sh binlog`：建议每 10 分钟增量归档已关闭的 Binlog（跳过最后一个活跃文件）并生成 `.sha256`，成功后写入 `last_binlog_success` 状态时间戳；
  - **异机同步**：配置 `REMOTE_SYNC_TARGET`（如 `rsync` 目标 `user@ecs:/backup/dms/`）时自动同步本机备份目录至异机；未配置时跳过并提示。生产上线前必须配置异机同步，避免单机磁盘故障同时丢失数据与备份；
  - `deploy/prod/single-node/scripts/restore-mysql.sh`：支持 `--full <path.sql.gz>`（自动校验 `.sha256`）、`--target-db <db_name>`（演练优先使用独立库）、`--binlog-dir <dir>` 与 `--stop-datetime` 做 PITR 重放，并要求显式 `--yes` 或交互确认防止误覆盖生产库。
- **Redis 定位**：仅存会话、分润规则缓存、限流、开放回调 Nonce 防重放（TTL 600s）与短时分布式锁，配置内存上限与淘汰策略，绝不作为唯一持久化真相源。
- **恢复目标与演练门槛**：
  - 起步目标：**RPO ≤ 15 分钟**（10 分钟 Binlog 归档节奏），**RTO ≤ 1–2 小时**（单节点部署存在维护窗口与故障切换停服风险）。
  - **演练门槛**：生产上线前必须完成至少一次从备份恢复的实操演练并登记至 [QUALITY_SCORE.md](QUALITY_SCORE.md)；当前恢复演练状态为 **`Not measured`**。

## 5. 可观测性与四类核心告警

- **两类健康探针必须区分且均不得公网暴露**：
  - `/actuator/health/*`：Spring Boot Actuator 探针（`liveness`/`readiness` 由 `management.endpoint.health.probes.enabled` 开启），用于容器 `HEALTHCHECK`、`scripts/release-local.sh` 发布校验与告警巡检，访问入口为 `127.0.0.1:18080`；
  - `/internal/health/*`：业务内网探针（`HealthProbeController`），`liveness` 返回轻量存活，`readiness` 真实探测 MySQL 与 Redis，任一依赖异常返回 `503` 且不泄露连接串或异常堆栈；
  - Nginx `:10020` 显式对 `/actuator`、`/actuator/`、`/internal`、`/internal/` 返回 `404`，两类探针仅限宿主机/内网巡检访问。
- **日志与追踪**：生产 profile 启用 Spring Boot 3.5 原生 JSON 结构化日志（`logging.structured.format.console: logstash`），`X-Trace-Id` 全链路透传并随 MDC 写入 JSON 字段（脱敏口径见 [SECURITY.md](SECURITY.md)）。
- **四类必备极简告警**：由 `deploy/prod/single-node/scripts/ops-alert.sh` 每 5 分钟 `cron` 巡检，存在异常时聚合为一条结构化中文告警，配置 `ALERT_WEBHOOK_URL`（`generic`/`feishu`/`dingtalk`/`wecom`）时推送 Webhook，未配置时写入本地日志文件并返回非零退出码：
  1. 服务存活与探针：`dms-web`、`dms-app`、`mysql`、`redis` 容器状态；`http://127.0.0.1:18080/actuator/health/readiness` 为 `"status":"UP"`；`http://127.0.0.1:${PUBLIC_PORT:-10020}/` 返回 `200`；MySQL ping 与 Redis `PONG`。
  2. 宿主机与磁盘水位：`/` 与 `${DATA_ROOT:-/data/dms}` 挂载点使用率 > 80%。
  3. 数据层与备份新鲜度：MySQL 连接占比与 Redis 内存使用率 > 80%；当日全量备份（超过 26 小时）与最近 Binlog 归档（超过 20 分钟）状态时间戳。
  4. 关键分销业务异常：`cmn_outbox_event` `FAILED` 死信堆积、`stl_payout_order` `PAYING` 超时滞留（默认 30 分钟），以及账户余额与流水对账差异。

## 6. 发布、回滚与故障排查清单

单槽发布与自动回滚流程详见 [deploy/README.md](../deploy/README.md) 与 [ADR 014](design-docs/014-ops-baseline-and-single-node-deployment.md)，脚本入口为 `scripts/release-local.sh`：

- **发布前**：确认 Flyway 迁移前向兼容、不可变镜像 Tag 已通过 `make verify`、最近一次全量与增量备份落盘成功（且已配置 `REMOTE_SYNC_TARGET` 异机同步）。
- **发布准备（停机窗口外）**：`RELEASE_MODE=build|pull|load scripts/release-local.sh <image-tag>` 完成镜像构建/拉取/离线导入校验；脚本拒绝空 Tag 与 `latest`。随后自动执行幂等步骤 `scripts/reencrypt-demo-pii.py`，把演示种子 PII 密文重加密为当前环境密钥并重算手机号盲索引（可用 `SKIP_DEMO_PII_REENCRYPT=1` 跳过；解密失败会阻止发布）。
- **发布切换**：脚本原子改写 `.env` 中的 `IMAGE_TAG=` 并仅执行 `docker compose up -d --no-build dms-app dms-web`（不重启 MySQL 与 Redis），`dms-app` 优雅停机（`server.shutdown: graceful` + `spring.lifecycle.timeout-per-shutdown-phase: 15s`，Compose `stop_grace_period: 25s`）；目标切换耗时 ≤ 30 秒。
- **自动校验与回滚**：切换后 90 秒内校验容器内 `/actuator/health/readiness` 为 `"status":"UP"`、`${PUBLIC_URL}` 可访问与 `${PUBLIC_URL}favicon.ico` 返回 `200`；任一失败立即自动回滚到上一稳定 Tag。手动回滚使用 `scripts/release-local.sh --rollback [previous-tag]`（省略时读取 `.last_release_tag`）；成功后仅保留最近 3 个 Tag 镜像。
- **数据库变更回滚策略**：优先采用前滚修复脚本，避免破坏性降级。
- **核心故障排查入口**：
  - 分润/入账未到账：按 `X-Trace-Id` 与 `order_id` 查 `int_callback_log` → `cmn_outbox_event` 状态与重试次数。
  - 打款卡在 `PAYING`：查 `stl_payout_order.next_query_at` 与通道查单日志，严禁人工直接退回未确认终态的打款单。
  - 外网不可达但本机正常：先确认 `http://127.0.0.1:10020/` 与 `127.0.0.1:18080/actuator/health/readiness`，再查 `frpc` 进程、ECS 安全组与 frps 日志。

## 维护规则

- 拓扑、备份或运维流程变化时同步更新本文件与 [ADR 014](design-docs/014-ops-baseline-and-single-node-deployment.md)，AI 端点反代与构建分发变化同步 [ADR 015](design-docs/015-cxl-ai-copilot-kit-integration.md)，并将实测演练证据记入 [QUALITY_SCORE.md](QUALITY_SCORE.md)。
