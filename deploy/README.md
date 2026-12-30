# deploy

本目录保存 `ld-distro-dms` 的容器镜像、Docker Compose 编排、单机生产运维脚本与 frp 接入模板。真实 `.env`、密码、Token、frp 凭据和公网地址只允许保存在宿主机，严禁提交到 Git；仓库内只保留 `.env.example` 与脱敏模板。

## 目录结构

```text
deploy/
├── docker/                         # dms-app / dms-web 多阶段 Dockerfile、Nginx 模板与 Maven settings
├── local/                          # 本地 Docker 仿真编排（端口仅绑定 127.0.0.1）
├── prod/single-node/               # 192.168.0.200 单机生产编排与运维脚本
│   ├── docker-compose.yml
│   ├── .env.example
│   ├── mysql/my.cnf
│   └── scripts/
│       ├── backup-mysql.sh         # MySQL 全量 / Binlog 备份
│       ├── restore-mysql.sh        # 全量恢复与可选 PITR 重放
│       └── ops-alert.sh            # 四类轻量告警巡检
└── frp/                            # frpc 与 ECS Nginx 脱敏参考模板
```

## 本地 Docker 仿真

在仓库根目录执行：

```bash
make local-up      # 构建并启动本地仿真栈
make local-down    # 停止本地仿真栈（保留数据卷）
```

`deploy/local/docker-compose.yml` 使用同一套 `dms-app` / `dms-web` 镜像定义，并启动本地 MySQL 8.0 与 Redis 7。默认入口为 `http://127.0.0.1:10020/`，后端调试端口为 `127.0.0.1:18080`；如需覆盖端口或本地密码，复制 `deploy/local/.env.example` 为 `deploy/local/.env` 后修改，真实 `.env` 不提交。

## 镜像构建、推送与离线交付

镜像 Tag 必须使用不可变标识，默认取当前 Git short SHA；所有入口都拒绝 `latest`。后端镜像构建阶段通过仓库内 `deploy/docker/maven-settings.xml` 将 Maven Central 优先指向阿里云公共镜像 `https://maven.aliyun.com/repository/public`，不依赖宿主机 `~/.m2/settings.xml`。本地 arm64 机器可显式传 `PLATFORM=linux/arm64` 做原生冒烟，生产默认仍为 `linux/amd64`。

```bash
# 构建 linux/amd64 镜像：dms-app:<TAG> 与 dms-web:<TAG>
make docker-build TAG=$(git rev-parse --short HEAD)

# 推送到镜像仓库（先完成 docker login）
export IMAGE_REGISTRY=registry.example.com
export IMAGE_NAMESPACE=your-namespace
make docker-push TAG=$(git rev-parse --short HEAD)

# 导出离线镜像包 dms-images-<TAG>.tar.gz
make docker-save TAG=$(git rev-parse --short HEAD)

# 在目标机导入离线镜像包（包在仓库根目录时可省略 IMAGE_ARCHIVE）
make docker-load TAG=<image-tag>
make docker-load TAG=<image-tag> IMAGE_ARCHIVE=/path/to/dms-images-<TAG>.tar.gz
```

使用镜像仓库发布时，在目标机 `deploy/prod/single-node/.env` 中把 `IMAGE_PREFIX` 与 `WEB_IMAGE_PREFIX` 配成完整仓库前缀，例如 `registry.example.com/your-namespace/dms-app` 和 `registry.example.com/your-namespace/dms-web`；离线或本机构建模式保持默认 `dms-app` / `dms-web` 即可。

## 192.168.0.200:10020 单机首次部署

1. 准备数据目录，并确认 `/data/dms` 位于持久化数据盘：

   ```bash
   sudo mkdir -p /data/dms/mysql /data/dms/redis /data/dms/backup
   ```

2. 在仓库根目录创建生产 `.env`，权限收紧为仅当前用户可读写：

   ```bash
   cp deploy/prod/single-node/.env.example deploy/prod/single-node/.env
   chmod 600 deploy/prod/single-node/.env
   ```

   按 `.env.example` 注释填写 `IMAGE_TAG`、`PUBLIC_PORT=10020`、`DATA_ROOT`、`DB_*`、`REDIS_*`、`SA_TOKEN_SECRET`、`PII_AES_GCM_MASTER_KEY`、`MOBILE_HMAC_SALT`、`OPEN_API_*`、`DMS_BOOTSTRAP_ADMIN_*`、`DMS_CORS_ALLOWED_ORIGIN_PATTERNS`、备份与告警配置。所有密钥使用随机强值，不能写入仓库或日志。

3. 校验 Compose 配置：

   ```bash
   docker compose --env-file deploy/prod/single-node/.env \
     -f deploy/prod/single-node/docker-compose.yml config >/dev/null
   ```

4. 先启动有状态服务并确认健康：

   ```bash
   docker compose --env-file deploy/prod/single-node/.env \
     -f deploy/prod/single-node/docker-compose.yml up -d mysql redis
   docker compose --env-file deploy/prod/single-node/.env \
     -f deploy/prod/single-node/docker-compose.yml ps
   ```

5. 准备首个不可变 Tag 镜像后发布。三选一：

   ```bash
   # A. 目标机本机构建
   RELEASE_MODE=build scripts/release-local.sh <image-tag>

   # B. 已从镜像仓库推送，目标机拉取
   RELEASE_MODE=pull scripts/release-local.sh <image-tag>

   # C. 已用 make docker-load 导入离线包
   RELEASE_MODE=load scripts/release-local.sh <image-tag>
   ```

   首次发布没有上一稳定 Tag，`.last_release_tag` 会在第二次成功发布后开始记录回滚目标。

## 日常发布与回滚

发布脚本把镜像准备和容器切换分开：`build` / `pull` / `load` 校验都在停机窗口外完成，切换阶段只执行 `docker compose up -d --no-build dms-app dms-web`，不重启 MySQL 与 Redis。

在镜像准备完成后、切换容器前，脚本会自动执行 `scripts/reencrypt-demo-pii.py`（幂等）：

- 演示种子 `db/demo/demo_seed.sql` 使用仓库内 demo 密钥生成 PII 密文与 `mobile_hash`；若目标环境 `.env` 使用独立的 `PII_AES_GCM_MASTER_KEY` / `MOBILE_HMAC_SALT`，脚本会用当前环境密钥重新加密 `tnt_tenant.contact_phone_encrypted`、`dst_distributor.mobile_encrypted`、`tnt_user.mobile_encrypted`、`stl_withdrawal_request.payee_info_encrypted`、`int_channel_config.secret_encrypted`，并重算 `mobile_hash`。
- 已用当前密钥加密的行会跳过；两种密钥都无法解密的行会让脚本返回非零并阻止发布。
- 需要目标机具备 `python3` 与 `cryptography` 模块；MySQL 容器需处于运行状态。可用 `SKIP_DEMO_PII_REENCRYPT=1` 显式跳过。

脚本随后会原子改写 `.env` 中的 `IMAGE_TAG=`，并在 90 秒内检查：

- `dms-app` 容器内 `/actuator/health/readiness` 返回 `"status":"UP"`；
- `PUBLIC_URL`（默认 `http://127.0.0.1:10020/`）可访问；
- `${PUBLIC_URL}favicon.ico` 返回 200。

任一检查失败会立即回滚到发布前的稳定 Tag；成功后会打印切换耗时（目标不超过 30 秒），并清理 `dms-app` / `dms-web` 旧镜像，仅保留最近 3 个 Tag。

```bash
# 日常发布（按交付方式选择 build / pull / load）
RELEASE_MODE=pull scripts/release-local.sh <new-image-tag>

# 手动回滚：优先使用显式 Tag；省略时读取 deploy/prod/single-node/.last_release_tag
scripts/release-local.sh --rollback <previous-tag>
scripts/release-local.sh --rollback
```

可用环境变量覆盖默认路径：`DEPLOY_DIR`、`COMPOSE_FILE`、`ENV_FILE`、`PUBLIC_URL`、`ROLLBACK_FILE`。正常情况下不需要覆盖；`PUBLIC_URL` 用于 frp 或域名接入后的入口验证，必须保留尾部 `/` 或由脚本自动补齐。

## frp 外网映射接入

1. 在 `192.168.0.200` 上确认本机入口 `http://127.0.0.1:10020/` 与 `/favicon.ico` 均为 200。
2. 复制 `deploy/frp/frpc.toml.example` 为宿主机私有配置（例如 `/etc/frp/frpc.toml`），填写 frps 地址、Token 与 `192.168.0.200:10020` 到 ECS `:10020` 的 TCP 映射；真实 Token 不写入仓库。
3. 启动 frpc（按实际安装方式选择 systemd 或前台调试命令）：

   ```bash
   sudo systemctl enable --now frpc
   sudo systemctl status frpc
   ```

4. 在 ECS 安全组放行 `:10020`，或在 ECS 前置 Nginx 按 `deploy/frp/ecs-nginx-https.conf.example` 做 HTTPS 终止并反代到 `127.0.0.1:10020`。
5. 验证外网入口后，发布时用 `PUBLIC_URL` 指向该入口，例如：

   ```bash
   PUBLIC_URL='https://your-domain.example/' RELEASE_MODE=pull scripts/release-local.sh <new-image-tag>
   ```

## cron 定时备份与告警

建议在 `192.168.0.200` 为部署用户配置以下 cron（按实际仓库路径调整）。脚本从生产 `.env` 读取备份、Webhook 与保留期配置，失败会返回非零退出码。

```cron
PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin

# 每日 02:00 全量备份；每 10 分钟归档已关闭 Binlog
0 2 * * * cd /opt/ld-distro-dms && deploy/prod/single-node/scripts/backup-mysql.sh full >> /var/log/dms-backup.log 2>&1
*/10 * * * * cd /opt/ld-distro-dms && deploy/prod/single-node/scripts/backup-mysql.sh binlog >> /var/log/dms-backup.log 2>&1

# 每 5 分钟巡检服务存活、磁盘水位、备份新鲜度与关键业务异常
*/5 * * * * cd /opt/ld-distro-dms && deploy/prod/single-node/scripts/ops-alert.sh >> /var/log/dms-ops-alert.log 2>&1
```

恢复演练必须优先恢复到独立数据库，不直接覆盖生产库：

```bash
deploy/prod/single-node/scripts/restore-mysql.sh \
  --full /data/dms/backup/full/dms-full-<timestamp>.sql.gz \
  --target-db dms_restore_drill \
  --yes
```

## Compose 配置校验

```bash
docker compose -f deploy/local/docker-compose.yml config >/dev/null
docker compose --env-file deploy/prod/single-node/.env.example \
  -f deploy/prod/single-node/docker-compose.yml config >/dev/null
```

`.env.example` 只用于语法校验；真实部署必须使用宿主机上的 `.env`，并确保权限为 `600`。
