# 014 运维基线与单机部署：192.168.0.200 单机 Docker Compose + frp/ECS 外网透传

- **状态**：Accepted
- **最近更新**：2026-12-29
- **关联需求**：[GitHub Issue #15](https://github.com/seraphcxl8521/ld-distro-dms/issues/15)
- **关联文档**：[RELIABILITY.md](../RELIABILITY.md)、[SECURITY.md](../SECURITY.md)、[004-tech-stack-and-infrastructure.md](004-tech-stack-and-infrastructure.md)、[013-document-query-time-fields-and-controlled-export.md](013-document-query-time-fields-and-controlled-export.md)、[deploy/README.md](../../deploy/README.md)、[QUALITY_SCORE.md](../QUALITY_SCORE.md)

## 背景与问题

[RELIABILITY.md](../RELIABILITY.md) 在 2026-12-26 给出的运维基线是通用的“云上双节点 + 对象存储”拓扑假设，但项目尚未上线，实际已确认的生产承载方式是内网主机 `192.168.0.200:10020` 单机 Docker Compose，外网经 frp 透传到阿里云 ECS `:10020`。需要把这一事实固化为正式决策，并回答以下问题：

1. 单机部署下哪些端口可以暴露、由谁暴露、如何避免 Actuator/内部探针被公网访问；
2. 没有双槽/蓝绿网关时，如何在可接受的维护窗口内完成不可变镜像发布与失败自动回滚；
3. 单机故障域下备份如何留存到异机，以及未来何时、如何平滑演进到双节点或云托管；
4. 原“对象存储承载导出文件”的假设与 [013](013-document-query-time-fields-and-controlled-export.md) 已落地的同步流式 CSV 导出不一致，需明确边界。

## 约束

- **单机资源与内网定位**：生产业务主机位于内网（`192.168.0.200`），不直接持有公网 IP；一期不引入 K8s、LB、蓝绿双槽常驻网关、Prometheus/Grafana、Kafka/RocketMQ 或对象存储强依赖。
- **可接受停服窗口**：当前流量与上线节奏允许发布期间秒级到 30 秒级的短时不可用，以换取低运维成本。
- **安全红线**：遵循 [SECURITY.md](../SECURITY.md)；仓库严禁提交真实密码、Token、frp 凭据、公网 IP、域名或 `.env` 真实值；`/actuator/**` 与 `/internal/**` 严禁经 Nginx `:10020` 暴露公网。
- **不可变构建**：生产只使用不可变镜像 Tag（Git short SHA / 发布 Tag），严禁 `latest`，严禁在生产机现场编译业务源码（本机构建镜像需在停机窗口外完成）。
- **迁移窗口**：项目未上线，`V1__init_schema.sql` 可继续压平；发布流程不得重启 MySQL/Redis。
- **参考实现**：发布流程与目录结构参考 `ld-car-dealership-erp` 的 ADR-014（单槽 Docker 30 秒发布与自动回滚）、`scripts/release-local.sh` 与 `deploy/` 布局。

## 决策

### 1. 单机生产拓扑：`192.168.0.200:10020` + frp/阿里云 ECS `:10020`

```text
浏览器 / 客户端
  -> 阿里云 ECS :10020（frps TCP 透传；可选 ECS 前置 Nginx HTTPS 终止）
  -> frpc（部署在 192.168.0.200）
  -> 192.168.0.200:10020（dms-web 容器内 Nginx）
  -> /api/** 反代至 dms-app:8080（容器内网络）
  -> dms-app 访问 mysql / redis（容器内网络，零宿主机端口暴露）
```

- 生产编排位于 `deploy/prod/single-node/docker-compose.yml`，包含 `mysql`、`redis`、`dms-app`、`dms-web` 四个服务，全部 `restart: unless-stopped` 并配置 `json-file` 日志轮转（`max-size: "50m"`、`max-file: "5"`）。
- **MySQL**：`mysql:8.0`，数据挂载 `${DATA_ROOT:-/data/dms}/mysql`，配置 `mysql/my.cnf`（`utf8mb4`、`binlog_format=ROW`、`sync_binlog=1`、`innodb_flush_log_at_trx_commit=1`、慢查询日志、`binlog_expire_logs_seconds=604800`、`+08:00` 时区）；**不暴露任何宿主机端口**。
- **Redis**：`redis:7-alpine`，数据挂载 `${DATA_ROOT:-/data/dms}/redis`，开启 `requirepass`、`appendonly yes`、`--maxmemory` 限额与 `volatile-lru` 淘汰策略，带健康检查；**不暴露任何宿主机端口**。
- **dms-app**：`image: ${IMAGE_PREFIX:-dms-app}:${IMAGE_TAG:?IMAGE_TAG is required}`，固定 `SPRING_PROFILES_ACTIVE=prod`，`stop_grace_period: 25s`，`depends_on` MySQL/Redis `service_healthy`，容器内 `HEALTHCHECK` 探测 `/actuator/health/readiness`。
- **dms-web**：`image: ${WEB_IMAGE_PREFIX:-dms-web}:${IMAGE_TAG:?IMAGE_TAG is required}`，`stop_grace_period: 10s`，`depends_on` `dms-app` `service_healthy`，容器内 `HEALTHCHECK` 探测首页。
- **本地容器仿真**：`deploy/local/docker-compose.yml` 复用同一套 `deploy/docker/` 镜像定义与 `dms-app`/`dms-web` 服务，所有端口仅绑定 `127.0.0.1`（Web `10020`、Backend `18080`、MySQL `13306`、Redis `16379`），由 `make local-up` / `make local-down` 管理。

### 2. 端口收敛红线

| 服务 | 生产宿主机绑定 | 说明 |
| --- | --- | --- |
| `dms-web`（Nginx） | `0.0.0.0:${PUBLIC_PORT:-10020}:80` | 唯一对外入口；`192.168.0.200` 仅在内网，外网经 frp/ECS 透传 |
| `dms-app` | `127.0.0.1:18080:8080` | 仅本机回环，供宿主机探针与 `scripts/release-local.sh` 健康校验 |
| `mysql` | 无 | 仅容器内网络访问 |
| `redis` | 无 | 仅容器内网络访问 |

- 任何新增服务必须沿用“仅 Nginx 可被外部访问、应用仅回环、数据层零宿主机暴露”的收敛规则；如需临时调试端口，必须在发布前移除。

### 3. Nginx 反代安全边界与静态资源

`deploy/docker/nginx/default.conf.template` 在 `dms-web` 容器内生效：

- `server_tokens off`、`client_max_body_size 10m`、`limit_conn_zone`/`limit_conn` 基础连接数兜底；
- 显式返回 `404` 屏蔽 `/actuator`、`/actuator/`、`/internal`、`/internal/`、`/swagger-ui/`、`/v3/api-docs`，确保 Spring Boot Actuator 与业务内网探针都不会经 `:10020` 暴露；
- `/api/` 反代至 `http://dms_backend`（keepalive 32，透传 `Host`、`X-Real-IP`、`X-Forwarded-For`、`X-Forwarded-Proto`），`proxy_read_timeout 120s` 并关闭导出路径缓冲以兼容 [013](013-document-query-time-fields-and-controlled-export.md) 的同步流式 CSV 导出；
- `/favicon.ico` 与 `/favicon.svg` 静态命中（`log_not_found off`、`expires 7d`），配合双端前端 `public/` 资源关闭 `TD-002` 的 404；
- SPA 路由回退 `try_files $uri $uri/ /index.html`，并预留 `frontend-mobile` H5 挂载注释位。

### 4. frp 外网映射与 ECS 入口

- 仓库只保留脱敏模板 `deploy/frp/frpc.toml.example` 与 `deploy/frp/ecs-nginx-https.conf.example`；真实 `frpc.toml`、frps 地址、Token、域名与证书必须保存在宿主机（如 `/etc/frp/frpc.toml`）且不入 Git。
- `frpc` 将本机 `192.168.0.200:10020` 以 TCP 代理映射到阿里云 ECS `:10020`；ECS 安全组仅放行 `:10020`（以及 frps 控制端口），或由 ECS 前置 Nginx 按模板做 HTTPS 终止后反代至 `127.0.0.1:10020`。
- `transport.proxyProtocolVersion = "v2"` 仅在本地 Nginx 显式配置 `proxy_protocol` 监听后才可启用，否则会导致转发请求失败。

### 5. 单槽 30 秒发布与自动回滚（参考 `ld-car-dealership-erp` ADR-014）

- **交付物**：`scripts/release-local.sh`、`deploy/README.md` 与 `Makefile` 的 `local-up` / `local-down` / `docker-build` / `docker-push` / `docker-save` / `docker-load` 目标；`deploy/docker/backend.Dockerfile`、`deploy/docker/web.Dockerfile` 提供多阶段、非 root、固定基础镜像 Tag 的不可变构建。
- **拒绝 `latest`**：发布脚本与 `Makefile` 的构建/推送/发布入口均拒绝空 Tag 与 `latest`。
- **准备与切换分离**：`RELEASE_MODE=build|pull|load` 在停机窗口外完成 `compose build` / `compose pull` / 校验已 `docker load` 的镜像；切换阶段固定只执行 `docker compose up -d --no-build dms-app dms-web`，不重启 MySQL 与 Redis。
- **原子切换与自动校验**：原子改写 `.env` 的 `IMAGE_TAG=` 行并保留原文件权限；随后 90 秒内轮询容器内 `/actuator/health/readiness` 为 `"status":"UP"`、`${PUBLIC_URL}` 可访问、`${PUBLIC_URL}favicon.ico` 返回 `200`；任一失败立即自动回滚到上一稳定 Tag。
- **回滚锚点与镜像清理**：成功后写入 `.last_release_tag` 供 `scripts/release-local.sh --rollback [previous-tag]` 使用；仅保留最近 3 个 Tag 的 `dms-app`/`dms-web` 镜像，并打印切换耗时（目标 ≤ 30 秒）。
- **优雅停机**：`dms-app` 保持 `server.shutdown: graceful` 并配置 `spring.lifecycle.timeout-per-shutdown-phase: 15s`，配合 Compose `stop_grace_period: 25s` 在单槽替换时排空在途请求。

### 6. 可观测性、日志与两类健康探针

- **JSON 结构化日志**：生产 profile 启用 Spring Boot 3.4 原生结构化日志（`logging.structured.format.console: logstash`），MDC 中的 `traceId` 随 JSON 字段输出；安全审计日志由 `dms-common` 的 `SecurityAuditLogger` 输出单行 JSON（口径见 [SECURITY.md](../SECURITY.md)）。
- **探针区分**：
  - `/actuator/health/*`：Spring Boot Actuator 探针（`liveness`/`readiness` 由 `management.endpoint.health.probes.enabled` 开启），供容器 `HEALTHCHECK`、`release-local.sh` 与告警巡检使用；
  - `/internal/health/*`：业务内网探针（`HealthProbeController`），`liveness` 返回轻量存活，`readiness` 真实探测 MySQL 与 Redis，异常返回 `503` 且不泄露连接串或异常堆栈；
  - 两者均**禁止**经 Nginx `:10020` 暴露公网，仅允许 `127.0.0.1:18080` 宿主机/内网巡检访问。
- **四类极简告警**：`deploy/prod/single-node/scripts/ops-alert.sh` 每 5 分钟由宿主机 `cron` 执行，覆盖服务存活与探针、磁盘水位、MySQL/Redis 与备份新鲜度、关键分销业务异常（`cmn_outbox_event` `FAILED`、`stl_payout_order` 超时滞留）；配置 `ALERT_WEBHOOK_URL` 时聚合为一条结构化中文告警推送（支持 `generic`/`feishu`/`dingtalk`/`wecom`），未配置时写本地日志并返回非零退出码。

### 7. 备份、异机同步与恢复

- `deploy/prod/single-node/scripts/backup-mysql.sh`：
  - `full`（建议每日 02:00）：经 `docker compose exec` 执行 `mysqldump --single-transaction --source-data=2 --routines --triggers --events --hex-blob`，gzip 压缩并生成 `.sha256`，按 `BACKUP_RETENTION_DAYS`（默认 30 天）清理，成功写入 `last_full_success` 时间戳；
  - `binlog`（建议每 10 分钟）：跳过最后一个活跃文件，增量归档已关闭 Binlog 并生成 `.sha256`，成功写入 `last_binlog_success` 时间戳；
  - **异机同步钩子**：配置 `REMOTE_SYNC_TARGET`（如 `rsync` 目标 `user@ecs:/backup/dms/`）时自动把本机备份目录同步至异机；未配置则跳过并打印提示。生产上线前必须配置异机同步，避免单机磁盘故障同时丢失数据与备份。
- `deploy/prod/single-node/scripts/restore-mysql.sh`：支持 `--full <path.sql.gz>`（恢复前校验 `.sha256`）、`--target-db <db_name>`（默认建议独立演练库）、`--binlog-dir <dir>` 与 `--stop-datetime` 做 PITR 重放，并要求显式 `--yes` 或交互确认，防止误覆盖生产库。
- 恢复目标沿用 [RELIABILITY.md](../RELIABILITY.md)：**RPO ≤ 15 分钟**（10 分钟 Binlog 归档节奏）、**RTO ≤ 1–2 小时**；上线前必须完成至少一次独立库恢复演练并登记至 [QUALITY_SCORE.md](../QUALITY_SCORE.md)。

### 8. 对象存储与受控导出的边界

- 8 类核心单据/流水（订单、订单行、逆向订单、正向分润、分润冲正、资金流水、提现申请、打款执行单）的导出已按 [013](013-document-query-time-fields-and-controlled-export.md) 落地为**同步流式 HTTP CSV 下载**（带限流、审计、防公式注入与 PII 脱敏），不依赖对象存储，也不引入异步导出任务表。
- 对象存储不再作为一期基础设施强依赖；留待后续推广海报、附件、大批量导出归档等需求出现时再引入，届时备份异机同步可由 `REMOTE_SYNC_TARGET` 平滑切换为对象存储私有备份桶。

### 9. 演进至双节点 / 云托管的边界

- 当前单槽设计把停机窗口明确限制在秒级到 30 秒级；当业务需要零停机发布或单机容量不足时，按以下边界演进，业务代码无需重写：
  1. 镜像与 Compose 服务定义保持不可变 Tag，可直接迁移到双节点：应用节点（Nginx + `dms-app`，可挂 LB 多实例，由 ShedLock + Redisson 保障多实例安全）与数据节点（MySQL 8.0 + Redis + 备份任务，仅内网可达）；
  2. 数据层通过连接串环境变量切换为云托管高可用 MySQL + Redis；
  3. 备份通过 `REMOTE_SYNC_TARGET` 或对象存储私有备份桶归档；
  4. 外网入口由 frp TCP 透传升级为 ECS/Nginx 或 LB 的 HTTPS 终止与证书续期；
  5. 只有出现多实例吞吐或运维瓶颈时才评估 K8s；一期不引入。
- 该演进方向与 [RELIABILITY.md](../RELIABILITY.md) 的“双节点 / 云托管平滑演进方向”章节保持一致，本 ADR 不替代 [004](004-tech-stack-and-infrastructure.md) 的技术栈选型。

## 备选方案

- **一期直接落地云上双节点 + 对象存储**：更接近长期目标，但当前未上线、流量小，双节点与对象存储带来额外成本、网络与运维复杂度，收益不足，暂不采用。
- **蓝绿双槽常驻网关实现零停机**：需常驻两套应用容器与网关切换逻辑；当前 30 秒内单槽切换加自动回滚已满足可用性诉求，避免资源翻倍与配置复杂化。
- **内网主机直接通过路由器 NAT 暴露 10020**：业务主机无公网 IP，且家庭/办公宽带出口不可控；frp + ECS 提供可控的入口、安全组与 HTTPS 终止能力。
- **在生产机现场 `git pull` 后编译或使用 `latest`**：不可复现、无法审计版本、无法快速回滚到确定版本，直接违反不可变构建原则，拒绝。
- **异步导出任务 + 对象存储承载导出文件**：已在 [013](013-document-query-time-fields-and-controlled-export.md) 评估并否决；当前 10,000 行上限 + 93 天时间窗 + 同步流式 CSV 已满足对账需求。

## 影响

- **新增运维资产**：`deploy/docker/`（Dockerfile、Nginx 模板）、`deploy/local/`、`deploy/prod/single-node/`（Compose、`my.cnf`、备份/恢复/告警脚本）、`deploy/frp/` 脱敏模板、`deploy/README.md`、`scripts/release-local.sh`、根目录 `.dockerignore`，以及 `Makefile` 新增目标。
- **文档对齐**：[RELIABILITY.md](../RELIABILITY.md) 由通用云上双节点假设收敛为单机基线并保留演进章节；[ARCHITECTURE.md](../../ARCHITECTURE.md) 部署拓扑节与本 ADR 互链；[SECURITY.md](../SECURITY.md) 同步探针屏蔽、JSON 日志与前端 RBAC 落地事实。
- **宿主机约定**：`deploy/prod/single-node/.env` 权限 `600`、真实 frpc 配置与 Token 仅存宿主机；数据目录默认 `/data/dms`。
- **运维代价**：单机仍是单点故障，发布存在秒级到 30 秒级短暂停服，需通过异机备份、告警巡检与恢复演练控制风险。

## 验证方式

1. **配置静态校验**：`docker compose -f deploy/local/docker-compose.yml config >/dev/null` 与 `docker compose --env-file deploy/prod/single-node/.env.example -f deploy/prod/single-node/docker-compose.yml config >/dev/null` 通过；`bash -n scripts/release-local.sh` 及三个单机运维脚本语法检查通过。
2. **容器仿真与安全边界冒烟**：本地构建不可变 Tag 镜像并启动后，`http://127.0.0.1:10020/` 与 `/favicon.ico`、`/favicon.svg` 返回 `200`，`/actuator/health`、`/internal/health/liveness`、`/swagger-ui/index.html` 返回 `404`。
3. **单槽发布与回滚**：`scripts/release-local.sh latest` 被拒绝；一次正常切换耗时 ≤ 30 秒；注入故障时自动回滚到上一 Tag。
4. **备份与恢复**：执行一次 `backup-mysql.sh full` 与 `restore-mysql.sh --target-db dms_restore_drill --yes`，校验 `.sha256` 与恢复后数据一致性。
5. **告警巡检**：`ops-alert.sh` 在依赖异常与恢复两种状态下分别返回非零/零退出码并输出预期告警或静默。
6. **实测登记**：上述命令的实际执行结果由 Issue #15 的 T3.2b/T3.3 登记至 [QUALITY_SCORE.md](../QUALITY_SCORE.md)；未执行项保持 `Not measured`。

## 状态

- **Accepted**（2026-12-29）：本 ADR 将生产部署基线从 [RELIABILITY.md](../RELIABILITY.md) 2026-12-26 的通用云上双节点假设收敛为 `192.168.0.200:10020` 单机 Docker Compose + frp/阿里云 ECS `:10020` 透传；未来切换到双节点或云托管时追加新 ADR 并更新状态，不删除本文。
