# 运维基线、Favicon 404 治理与全仓文档一致性实现计划（Issue #15）

- **状态**：Completed（Wave 1/2 与 T3.1/T3.2a/T3.2b/T3.3 全部完成，计划已归档至 `docs/exec-plans/completed/`）
- **创建日期**：2026-12-29
- **关联 Issue**：[#15 feat(ops): 落地单机运维与发布基线（192.168.0.200:10020 + frp）、修复 favicon 404 与全仓文档一致性](https://github.com/seraphcxl8521/ld-distro-dms/issues/15)
- **关联 Draft PR**：[#16 feat(ops): 落地单机运维与发布基线、修复 favicon 404 与全仓文档一致性 (#15)](https://github.com/seraphcxl8521/ld-distro-dms/pull/16)
- **主工作树**：`/Volumes/Data_Mac/Workspace/orca/workspaces/ld-distro-dms-ops-baseline`
- **主分支**：`feat/ops-baseline-and-cleanup`（基于 `main` `58395cd`）
- **子任务 Spec 目录**：`docs/exec-plans/completed/2026-12-29-ops-baseline-favicon-and-doc-consistency-specs/`
- **参考发布流程**：`ld-car-dealership-erp`（ADR-014 单槽 Docker 30 秒发布与自动回滚流程、`scripts/release-local.sh`、`deploy/` 目录结构）
- **关联文档**：[RELIABILITY.md](../../RELIABILITY.md)、[SECURITY.md](../../SECURITY.md)、[ARCHITECTURE.md](../../../ARCHITECTURE.md)、[QUALITY_SCORE.md](../../QUALITY_SCORE.md)、[tech-debt-tracker.md](../tech-debt-tracker.md)

---

## 目标与范围边界

按 [Issue #15](https://github.com/seraphcxl8521/ld-distro-dms/issues/15) 完成三块收口工作：

1. **运维与发布基线（`192.168.0.200:10020` + frp/阿里云 ECS `:10020`）**：
   - 落地多阶段 `Dockerfile`（`dms-app`、`dms-web`）、Nginx 反代配置（屏蔽 `/actuator/**`、`/internal/**`、`/swagger-ui/**`、`/v3/api-docs`、静态命中 `/favicon.ico`）、本地仿真与单机生产 Docker Compose 编排（`mysql/my.cnf`、Redis 持久与限额、端口收敛：仅 Nginx 映射 `0.0.0.0:10020:80`，`dms-app` 仅 `127.0.0.1:18080:8080`，MySQL/Redis 零宿主机暴露）及脱敏 `deploy/frp/frpc.toml.example` + ECS Nginx 参考片段。
   - 参考 `ld-car-dealership-erp` 落地 `scripts/release-local.sh` 单槽 30 秒发布与自动回滚流程（禁 `latest`、构建与切换分离、`--no-build`、优雅停机、3s 健康探针、自动校验与失败回滚、`.last_release_tag`、仅留最近 3 个 Tag、兼容镜像仓与离线 `save/load`），并扩展 `Makefile` 与 `deploy/README.md`。
   - 落地 MySQL 全量/增量 Binlog 备份脚本（本地 ≥ 30 天保留 + 可选异机同步钩子）、PITR 恢复脚本、以及通用 Webhook 四类轻量告警巡检脚本。
   - 补齐 `dms-app` JSON 结构化日志（`logging.structured.format.console=logstash`）、优雅停机超时配置、`/internal/health/readiness` 真实探测 DB/Redis、清理 `.env.example` 废弃变量并补齐引导超管/CORS 变量、对齐 `ProductionSecurityValidator` 对 `dms.open-api.*` 校验口径。
2. **`/favicon.ico` 404 治理（关闭 `TD-002`）**：
   - `frontend-admin/public/` 与 `frontend-mobile/public/` 补齐统一品牌 `favicon.svg` + `favicon.ico` 并在 `index.html` 显式声明 `<link rel="icon">`，结合 Nginx 静态缓存清零控制台 404，将 `TD-002` 置为 `Resolved`。
3. **全仓文档一致性清理与 ADR `014`**：
   - 新增 `docs/design-docs/014-ops-baseline-and-single-node-deployment.md` 并在 `docs/design-docs/index.md` 登记；
   - 修复 `ARCHITECTURE.md`、`README.md`、`AGENTS.md`、`docs/QUALITY_SCORE.md`、`docs/RELIABILITY.md`、`docs/SECURITY.md`、`docs/design-docs/index.md`、`docs/product-specs/index.md`、`docs/PRODUCT_SENSE.md`、`docs/references/*` 与 `tech-debt-tracker.md` 中已审计出的全部不一致项。

### 非目标（Non-Goals）

- 不引入 K8s、蓝绿双槽常驻网关、Prometheus/Grafana、Kafka/RocketMQ 或对象存储强依赖；
- 本期不发布 `frontend-mobile` 生产业务页面（仅补 favicon 与预留反代挂载位）；
- 不重命名历史两份 `011-` ADR 文件（仅在索引加注历史并列说明）；
- 严禁向仓库提交任何真实密钥、密码、frp Token、公网 IP 或真实 `.env`。

---

## 并行拆分判断与工作树策略

- **可并行性判断**：高度可并行。所有改动可按目录与文件所有权切分为 100% 零重叠集合，采用 **Wave 1（5 并发）→ Wave 2（5 并发）→ Wave 3（主工作树串行合流与基础验证）**。
- **超限任务二次拆细记录**（单任务 > 10 分钟或初评难度 4 分必须拆细）：
  1. 原「运维容器化 + 编排 + 发布 + 备份 + 告警」（初评 4 分 / 25 分钟）→ 拆细为 `T1.1`–`T1.5`（各 5–6 分钟，难度 2–3）。
  2. 原「后端 JSON 日志 + 真实探针 + `.env`/校验器」（初评 3 分 / 12 分钟）→ 拆细为 `T2.1`（6 分钟，难度 3）与 `T2.2`（5 分钟，难度 2）。
  3. 原「全仓文档一致性 + ADR `014`」（初评 2 分 / 14 分钟）→ 拆细为 `T2.4`（5 分钟，难度 2）与 `T2.5`（5 分钟，难度 2），质量实测登记独立留至 `T3.3`。
  4. 原「基础范围验证」（初评 3 分 / 12 分钟）→ 拆细为 `T3.2a`（5 分钟，难度 2）与 `T3.2b`（7 分钟，难度 3）。
- **工作树策略**：
  - Wave 1（`T1.1`–`T1.5`）与 Wave 2（`T2.1`–`T2.5`）：各开独立临时工作树与短生命周期分支（位于 `../ld-distro-dms-ops-<id>`），合流后立即删除临时工作树与分支。
  - Wave 3（`T3.1`、`T3.2a`、`T3.2b`、`T3.3`）：不开新工作树，在主工作树串行执行。
- **难度分与智能体委派映射**：`4 → antigravity`｜`3 → claude`｜`2 / 1 → pi`（拆细后当前无 4 分任务；若遇 30 分钟熔断且无法再拆细，则自动升档难度与智能体等级重跑）。

---

## 子任务总表

### Wave 1：运维底座与脚本（5 并发，独立工作树）

| 状态 | 编号 | 子任务名称 | 预估时长 | 难度分 | 独立工作树 / 临时分支 | 委派智能体 | Spec |
| --- | --- | --- | --- | --- | --- | --- | --- |
| [x] | T1.1 | 容器镜像底座与 Nginx 反代配置 | 5 分钟 | 2 | `../ld-distro-dms-ops-t1-1` / `ops/t1-1-docker-nginx` | `pi` | [T1.1](2026-12-29-ops-baseline-favicon-and-doc-consistency-specs/T1.1-docker-images-and-nginx.md) |
| [x] | T1.2 | 本地仿真与单机生产 Compose 编排 + frp 模板 | 6 分钟 | 3 | `../ld-distro-dms-ops-t1-2` / `ops/t1-2-compose-frp` | `claude` | [T1.2](2026-12-29-ops-baseline-favicon-and-doc-consistency-specs/T1.2-compose-and-frp-config.md) |
| [x] | T1.3 | 单槽 30s 发布回滚脚本、`Makefile` 扩展与 `deploy/README.md` | 6 分钟 | 3 | `../ld-distro-dms-ops-t1-3` / `ops/t1-3-release-makefile` | `claude` | [T1.3](2026-12-29-ops-baseline-favicon-and-doc-consistency-specs/T1.3-release-script-and-makefile.md) |
| [x] | T1.4 | MySQL 全量/增量备份与 PITR 恢复脚本 | 5 分钟 | 2 | `../ld-distro-dms-ops-t1-4` / `ops/t1-4-backup-restore` | `pi` | [T1.4](2026-12-29-ops-baseline-favicon-and-doc-consistency-specs/T1.4-mysql-backup-and-restore.md) |
| [x] | T1.5 | 四类轻量告警巡检脚本（通用 Webhook） | 5 分钟 | 2 | `../ld-distro-dms-ops-t1-5` / `ops/t1-5-ops-alert` | `pi` | [T1.5](2026-12-29-ops-baseline-favicon-and-doc-consistency-specs/T1.5-ops-alert-script.md) |

### Wave 2：后端可观测、Favicon 治理与文档同步（5 并发，独立工作树）

| 状态 | 编号 | 子任务名称 | 预估时长 | 难度分 | 独立工作树 / 临时分支 | 委派智能体 | Spec |
| --- | --- | --- | --- | --- | --- | --- | --- |
| [x] | T2.1 | 后端 JSON 结构化日志、优雅停机与真实 `readiness` 探针 | 6 分钟 | 3 | `../ld-distro-dms-ops-t2-1` / `ops/t2-1-json-log-readiness` | `claude` | [T2.1](2026-12-29-ops-baseline-favicon-and-doc-consistency-specs/T2.1-backend-json-log-and-readiness.md) |
| [x] | T2.2 | 根目录 `.env.example` 清理与 `ProductionSecurityValidator` 对齐 | 5 分钟 | 2 | `../ld-distro-dms-ops-t2-2` / `ops/t2-2-env-validator` | `pi` | [T2.2](2026-12-29-ops-baseline-favicon-and-doc-consistency-specs/T2.2-env-example-and-prod-validator.md) |
| [x] | T2.3 | 双端 `/favicon.ico` 404 治理（`TD-002`） | 4 分钟 | 1 | `../ld-distro-dms-ops-t2-3` / `ops/t2-3-favicon` | `pi` | [T2.3](2026-12-29-ops-baseline-favicon-and-doc-consistency-specs/T2.3-favicon-fix.md) |
| [x] | T2.4 | 新增 ADR `014` 并同步运维/安全文档与 ADR 索引 | 5 分钟 | 2 | `../ld-distro-dms-ops-t2-4` / `ops/t2-4-adr014-ops-docs` | `pi` | [T2.4](2026-12-29-ops-baseline-favicon-and-doc-consistency-specs/T2.4-adr014-and-ops-security-docs.md) |
| [x] | T2.5 | 全仓其余权威文档一致性清理 | 5 分钟 | 2 | `../ld-distro-dms-ops-t2-5` / `ops/t2-5-doc-consistency` | `pi` | [T2.5](2026-12-29-ops-baseline-favicon-and-doc-consistency-specs/T2.5-doc-consistency-cleanup.md) |

### Wave 3：合流、基础范围验证与质量收口（串行，主工作树，不开新工作树）

| 状态 | 编号 | 子任务名称 | 预估时长 | 难度分 | 工作树 | 委派智能体 | Spec |
| --- | --- | --- | --- | --- | --- | --- | --- |
| [x] | T3.1 | 主工作树合流 Wave 1/2、清理临时工作树与静态/Compose/死链校验 | 5 分钟 | 2 | 主工作树 | `pi` | [T3.1](2026-12-29-ops-baseline-favicon-and-doc-consistency-specs/T3.1-merge-and-static-checks.md) |
| [x] | T3.2a | 基础范围代码门禁（`make verify`） | 5 分钟 | 2 | 主工作树 | `pi` | [T3.2a](2026-12-29-ops-baseline-favicon-and-doc-consistency-specs/T3.2a-verify-baseline.md) |
| [x] | T3.2b | 基础范围容器仿真、单槽发布/回滚、备份恢复演练与 Favicon 冒烟 | 7 分钟 | 3 | 主工作树 | `claude` | [T3.2b](2026-12-29-ops-baseline-favicon-and-doc-consistency-specs/T3.2b-ops-and-favicon-smoke.md) |
| [x] | T3.3 | 更新 `docs/QUALITY_SCORE.md`、关闭 `TD-002` 并归档执行计划 | 4 分钟 | 1 | 主工作树 | `pi` | [T3.3](2026-12-29-ops-baseline-favicon-and-doc-consistency-specs/T3.3-quality-score-and-archive.md) |

---

## 基础范围测试策略（不要求全覆盖）

- **代码门禁**：`make verify`（Schema 无漂移 + 后端单测 + 双端前端类型检查/Vitest/构建）；
- **静态与配置**：`docker compose config` 全量校验、`rg` 零过时组件库引用扫描、全仓相对 Markdown 链接 0 死链校验；
- **容器与运维基础冒烟**：本地构建不可变 Tag 镜像、启动容器验证 `:10020` 访问 `/favicon.ico` 200（0 控制台 404）与 `/actuator/`、`/internal/` 返回 404、`scripts/release-local.sh latest` 拒绝与 1 次切换/回滚（≤ 30s）、1 次 `backup-mysql.sh full` + `restore-mysql.sh` 实操恢复校验及 `ops-alert.sh` 冒烟；
- **不要求全覆盖**：不重跑 317 项前端全页面 E2E、不做跨浏览器兼容与无障碍专项、不在 `192.168.0.200` 生产机直接执行破坏性操作。

---

## 主任务巡检台账与 25/30 分钟熔断治理协议

1. **派发即登记台账**：每派发一个子任务，立即在下方「运行台账」登记 `dispatchId / sessionId`、工作树、分支、委派智能体（难度分）、`startedAt` 与状态。
2. **每 5 分钟在主任务对话内巡检**：严禁派完就结束回合、严禁无超时死等；每 5 分钟定时核对所有在途子任务进度、已完成文件与耗时，发在主任务对话里并同步记录至「巡检日志」。
3. **第 25 分钟预警交接**：单任务运行满 25 分钟仍未完成时，主任务立即发送预警交接消息，要求子智能体停止新改动，并将已完成改动、已通过命令与剩余项写入对应 Spec 的「已完成记录」节并提交已完成部分。
4. **第 30 分钟硬熔断（停止 + 留痕 + 再拆细或提级重跑）**：
   - 满 30 分钟强制停止；停止前确认已完成工作已写入对应 Spec「已完成记录」（若未回报，由主任务按工作树 `git diff` 补齐），确保后续绝不重复执行已完成部分；
   - 熔断后优先将剩余工作**再拆细**重派；若确认无法再拆细，则**提高难度分**切换更高档智能体（`1/2 分 pi` → `3 分 claude` → `4 分 antigravity`）重跑。

---

## 运行台账与巡检日志

### 运行台账（派发即登记）

| 任务编号 | dispatchId / sessionId | 工作树 / 分支 | 委派智能体（难度） | startedAt | 状态 | 备注 / 产物 |
| --- | --- | --- | --- | --- | --- | --- |
| T1.1 | ctx_d8afcbc11d3e / structworker_5c5ac833-cb3e-49fb-860a-ec347f3f31e9 | `/Volumes/Data_Mac/Workspace/orca/workspaces/ld-distro-dms/ops-t1-1` / `ops/t1-1-docker-nginx` | devin（2） | 2026-12-29 21:42:09 +0800 | Completed | 提交 `1453819`；Dockerfile check、nginx -t、web 镜像与路由冒烟 PASS；worker 已 release |
| T1.2 | ctx_e22bec7ba67d / structworker_a0a9f975-679b-42bb-b02f-c34b19253dd5 | `/Volumes/Data_Mac/Workspace/orca/workspaces/ld-distro-dms/ops-t1-2` / `ops/t1-2-compose-frp` | devin（3） | 2026-12-29 21:42:09 +0800 | Completed | 提交 `381b513`；Compose 双配置/frp TOML 静态验证 PASS；worker 已 release |
| T1.3 | ctx_57012700a763 / structworker_7d586119-4d30-4070-a8b1-187567dadf43 | `/Volumes/Data_Mac/Workspace/orca/workspaces/ld-distro-dms/ops-t1-3` / `ops/t1-3-release-makefile` | devin（3） | 2026-12-29 21:42:09 +0800 | Completed | 提交 `dd67504`；`bash -n`、`latest` 拒绝、`make -n` 均 PASS；worker 已 release |
| T1.4 | ctx_99a662bc577f / structworker_59b52de6-58ae-4be3-bf1a-aa663b05a8e4 | `/Volumes/Data_Mac/Workspace/orca/workspaces/ld-distro-dms/ops-t1-4` / `ops/t1-4-backup-restore` | devin（2） | 2026-12-29 21:42:09 +0800 | Completed | 提交 `5b77252`；备份与 PITR 恢复脚本已完成；worker 已 release |
| T1.5 | ctx_1da894ca14e1 / structworker_ea2edd98-a09b-4c1f-bd45-860245e3f888 | `/Volumes/Data_Mac/Workspace/orca/workspaces/ld-distro-dms/ops-t1-5` / `ops/t1-5-ops-alert` | devin（2） | 2026-12-29 21:42:09 +0800 | Completed | 提交 `d503acf`/`22d7407`；`bash -n`、stub 正常/异常场景 PASS；worker 已 release |
| T2.1 | ctx_a4a9a451c3e4 / structworker_c29b6374-cbce-4054-be9f-3f3bd288fc58 | `/Volumes/Data_Mac/Workspace/orca/workspaces/ld-distro-dms/ops-t2-1` / `ops/t2-1-json-log-readiness` | devin（3） | 2026-12-29 21:59:28 +0800 | Completed | 提交 `6ad26da`；日志/停机配置与 readiness 单测 8/8 PASS；worker 已 release |
| T2.2 | ctx_a5697d7c37bd / structworker_ca66f2ab-6f00-43f3-9623-997c9ae4920b | `/Volumes/Data_Mac/Workspace/orca/workspaces/ld-distro-dms/ops-t2-2` / `ops/t2-2-env-validator` | devin（2） | 2026-12-29 21:59:28 +0800 | Completed | 提交 `77fb26f`；定向单测 7/7 PASS；worker 已 release |
| T2.3 | ctx_8fb6374382f4 / structworker_347f7665-7f35-417a-bc6f-514f766e82f2 | `/Volumes/Data_Mac/Workspace/orca/workspaces/ld-distro-dms/ops-t2-3` / `ops/t2-3-favicon` | devin（1） | 2026-12-29 21:59:28 +0800 | Completed | 提交 `0bebdf6`；双端构建与 favicon 产物验证 PASS；worker 已 release |
| T2.4 | ctx_24e0a5c593af / structworker_b7d011d9-6306-431a-91c8-bdc2bd3a5711 | `/Volumes/Data_Mac/Workspace/orca/workspaces/ld-distro-dms/ops-t2-4` / `ops/t2-4-adr014-ops-docs` | devin（2） | 2026-12-29 21:59:28 +0800 | Completed | 提交 `7ff46bb`；ADR 014 与 RELIABILITY/SECURITY 更新完成；worker 已 release |
| T2.5 | ctx_2d71894f9049 / structworker_9facccb9-dcaf-4e47-8692-d1c2caefa65d | `/Volumes/Data_Mac/Workspace/orca/workspaces/ld-distro-dms/ops-t2-5` / `ops/t2-5-doc-consistency` | devin（2） | 2026-12-29 21:59:28 +0800 | Completed | 提交 `9ace0e1`；Ant Design Vue 扫描 0 误残留；2 条依赖链接待合流复核；worker 已 release |
| T3.1 | ctx_508c34d63e64 / structworker_0ff7ad02-590c-4459-ba19-6a3f8278a76a | 主工作树 `/Volumes/Data_Mac/Workspace/orca/workspaces/ld-distro-dms-ops-baseline` / `feat/ops-baseline-and-cleanup` | devin（2） | 2026-12-29 22:04:30 +0800 | Completed | 合流 10 分支至 `aa08c3a`；清理 10 个 worktree/分支；静态校验与 463 链接 0 死链；worker 已 release |
| T3.2a | ctx_8e07d41c3f9b / structworker_c33445fa-0351-4a24-980f-599d727b329e | 主工作树 `/Volumes/Data_Mac/Workspace/orca/workspaces/ld-distro-dms-ops-baseline` / `feat/ops-baseline-and-cleanup` | devin（2） | 2026-12-29 22:06:04 +0800 | Completed | `make verify` 一次通过：后端 1220/1220、前端 55/55、双端构建 PASS；提交 `88c8ff8`；worker 已 release |
| T3.2b | 首轮 ctx_6dceb63b2522 / structworker_23644906-fb99-4d1d-b76e-5b001f9bb647；重跑 ctx_06ad2caee481 / task_e19f21ef340d（同 worker 续跑） | 主工作树 `/Volumes/Data_Mac/Workspace/orca/workspaces/ld-distro-dms-ops-baseline` / `feat/ops-baseline-and-cleanup` | devin（3） | 2026-12-29 22:06:04 +0800 | Completed | 重跑 `ctx_06ad2caee481` 完成；提交 `5433936`；原生 arm64 镜像/容器安全路径/favicon/readiness/JSON 日志、5s 切换与回滚、备份恢复、告警与清理均 PASS；worker 已 release |
| T3.3 | ctx_7b05412f2abe / structworker_c5f6c5b9-399a-4742-b994-fd102371fb35 | 主工作树 `/Volumes/Data_Mac/Workspace/orca/workspaces/ld-distro-dms-ops-baseline` / `feat/ops-baseline-and-cleanup` | devin（1） | 2026-12-29 22:48:39 +0800 | Completed | 提交 `db3245e`；`QUALITY_SCORE` 更新、`TD-002` Resolved、主计划与 14 份 Spec 归档；464 链接 0 死链；worker 已 release |

### 执行期调整记录

| 时间 | 任务 | 调整内容 | 原因 | 约束 / 影响 |
| --- | --- | --- | --- | --- |
| 2026-12-29 22:34:00 +0800 | T3.2b | 本地容器冒烟改用宿主机原生架构：镜像构建显式传 `PLATFORM=linux/arm64`，并重跑完整 T3.2b | 首轮在 arm64 宿主以 qemu 模拟 `linux/amd64` 运行 Maven，24 分钟仍停在 `dependency:go-offline`，最终构建取消，容器/发布/备份演练未执行 | 仅调整本地冒烟执行参数；`Makefile` 生产默认 `PLATFORM=linux/amd64` 保持不变，不修改生产镜像交付口径 |

### 巡检日志

| 巡检时间 | 触发方式 | 在途任务与已运行时长 | 核对结果 | 处置动作 |
| --- | --- | --- | --- | --- |
| 2026-12-29 21:43:23 +0800 | worker 权限唤醒后人工核对 | T1.1–T1.5 均在途（约 1 分钟） | `worker-list` 显示 5/5 `in_progress`、liveness 均为 `live`；T1.5 曾因只读环境探测等待权限，读取输出确认已继续执行 | 继续等待 worker_done，不介入改动 |
| 2026-12-29 21:51:33 +0800 | T1.2 worker_done | T1.1/T1.3–T1.5 在途（约 9 分钟），T1.2 已完成 | 核验 `381b513` 共 8 文件 483 行新增；T1.2 Spec 已记录 Compose config、端口收敛与 frp TOML 解析 PASS；其余 4/4 `in_progress/live` | 登记台账并 release T1.2 worker；继续等待剩余 worker_done |
| 2026-12-29 21:55:09 +0800 | T1.5 worker_done | T1.1/T1.3/T1.4 在途（约 13 分钟），T1.2/T1.5 已完成 | 核验 `ops/t1-5-ops-alert` 2 个提交、2 文件 331 行新增；Spec 记录 `bash -n` 与 stubbed 正常/异常场景均符合预期；其余 3/3 `in_progress/live` | 登记台账并 release T1.5 worker；继续等待剩余 worker_done |
| 2026-12-29 21:58:17 +0800 | T1.3 worker_done | T1.1/T1.4 在途（约 14 分钟），T1.2/T1.3/T1.5 已完成 | 核验 `dd67504` 共 4 文件 506 行新增；`bash -n`、`latest` 拒绝与 `make -n` 全项 PASS；剩余 T1.1/T1.4 `in_progress/live` | 登记台账并 release T1.3 worker；继续等待 T1.1/T1.4 |

| 2026-12-29 21:59:28 +0800 | Wave 1 收口 & Wave 2 派发 | Wave 1 全部完成，T2.1–T2.5 启动 | T1.1(`1453819`) 与 T1.4(`5b77252`) 均已核验并 release；Wave 2 五个 devin worker 已并行启动就绪 | 进入 Wave 2 等待 worker_done |
| 2026-12-29 22:01:02 +0800 | T2.2 worker_done | Wave 2 其余 4 项在途 | 核验 `77fb26f` 共 4 文件 79 行新增；Spec 记录 `ProductionSecurityValidatorTest` 7/7 PASS；T2.1/T2.3/T2.4/T2.5 仍 `in_progress/live` | 登记台账并 release T2.2 worker；继续等待其余 4 项 |
| 2026-12-29 22:01:38 +0800 | T2.5 worker_done | Wave 2 剩余 T2.1/T2.3/T2.4 在途 | 核验 `9ace0e1` 共 9 文件 74 行新增；文档扫描仅保留 1 处历史迁移说明；ADR 014 与 deploy/README.md 链接按预期待合流 | 登记台账并 release T2.5 worker；继续等待剩余 3 项 |
| 2026-12-29 22:01:53 +0800 | T2.3 worker_done | Wave 2 剩余 T2.1/T2.4 在途 | 核验 `0bebdf6` 共 8 文件 22 行新增；admin/mobile H5/mp-weixin 构建与 favicon 产物均 PASS；T2.1/T2.4 仍 `in_progress/live` | 登记台账并 release T2.3 worker；继续等待剩余 2 项 |
| 2026-12-29 22:02:10 +0800 | T2.4 worker_done | Wave 2 仅剩 T2.1 在途 | 核验 `7ff46bb` 共 5 文件 207 行新增；ADR 014 与运维/安全文档已完成，链接仅待 T1.3 `deploy/README.md` 合流闭合；T2.1 仍 `in_progress/live` | 登记台账并 release T2.4 worker；等待 T2.1 后进入 Wave 3 |
| 2026-12-29 22:03:06 +0800 | T2.1 worker_done / Wave 2 收口 | Wave 2 5/5 完成，准备进入 Wave 3 | 核验 `6ad26da` 共 6 文件 253 行新增；`HealthProbeControllerTest` 5/5 与 `DevLoggingConfigGuardTest` 3/3 合计 8/8 PASS；10/10 worker 均 `succeeded` | 登记台账并 release T2.1；提交台账后派发 T3.1 |
| 2026-12-29 22:04:30 +0800 | T3.1 worker_done | Wave 1/2 全部完成；T3.1 完成 | 核验 `aa08c3a` 合流 10 分支并保留 `fa15da9`；`git worktree list` 仅剩 2 个主工作树，`ops/*` 本地/远端分支均为空；Compose config、`bash -n`、残留扫描与 168 文件 463 链接 0 死链均 PASS | 登记台账并 release T3.1；提交台账后派发 T3.2a `make verify` |
| 2026-12-29 22:06:04 +0800 | T3.2a worker_done | Wave 3 T3.1/T3.2a 完成，T3.2b 待派发 | 核验 `88c8ff8` 仅更新 T3.2a Spec；`make verify` exit 0，Schema 26 表无漂移、后端 1220/1220、admin Vitest 55/55、双端构建与 favicon 产物 PASS | 登记台账并 release T3.2a；提交台账后派发 T3.2b 容器冒烟 |
| 2026-12-29 22:34:00 +0800 | 用户确认调整 T3.2b 本地架构 | T3.2b 首轮阻塞后重跑中 | 用户要求本地冒烟改用原生架构；已登记执行期调整记录，并向原 devin worker 发送 `PLATFORM=linux/arm64` 重跑指令（新 dispatch `ctx_06ad2caee481`） | 保留生产默认 `linux/amd64`；等待 T3.2b 最终实测结果 |
| 2026-12-29 22:48:39 +0800 | T3.2b 重跑 worker_done | T3.1/T3.2a/T3.2b 完成，准备启动 T3.3 | 核验 `5433936` 仅更新 T3.2b Spec；工作树干净、临时 Dockerfile 改动与 `.maven-settings.tmp.xml` 已撤销；`/`、`/favicon.ico`、`/favicon.svg` 200，敏感路径 404，readiness UP，JSON traceId 生效，切换/回滚各 5s 且 MySQL/Redis 未重启，备份恢复 27 表一致，告警正常/异常符合预期，环境已清理 | 登记台账并 release T3.2b；提交台账后派发 T3.3 质量登记与归档 |
| 2026-12-29 22:51:00 +0800 | T3.3 worker_done / Issue #15 收口 | 全部 Wave 与 T3.3 完成 | 核验 `db3245e`；`docs/QUALITY_SCORE.md` 仅 1 处 `## 验证记录`、`TD-002` Resolved、active 目录仅 `.gitkeep`、主计划与 14 份 Spec 已归档、168 文件 464 链接 0 死链 | 登记台账并 release T3.3；随后按用户要求永久落地 Aliyun Maven 镜像配置（`2626cba`） |
---

## 结果

- 实际结果：Issue #15 三块收口工作全部完成——Wave 1（T1.1–T1.5）落地多阶段 Dockerfile、Nginx 反代与静态 favicon 路由、本地仿真与单机生产 Compose 编排 + frp 模板、单槽 30 秒发布/自动回滚脚本与 `Makefile`/`deploy/README.md`、MySQL 全量/增量 Binlog 备份与 PITR 恢复脚本、四类轻量告警巡检脚本；Wave 2（T2.1–T2.5）落地后端 JSON 结构化日志/优雅停机/真实 readiness 探针、`.env.example` 清理与 `ProductionSecurityValidator` 对齐、双端 favicon 补齐（`TD-002` 关闭）、ADR `014` 与运维/安全文档同步、全仓权威文档一致性清理；Wave 3 完成 10 分支合流与临时工作树清理（T3.1）、`make verify` 基础门禁（T3.2a）、本地隔离容器/单槽发布回滚/备份恢复/告警/favicon 冒烟（T3.2b）及质量登记与归档（T3.3）。
- 验证证据：T3.1 `docker compose config` 双配置 exit 0、`bash -n` exit 0、过期组件库扫描 0 误残留、全仓 168 文件 463 相对链接 0 死链；T3.2a `make verify` exit 0（Schema 26 表无漂移 `sha256=c196515b...`；后端 1220/1220：`dms-common` 62 + `dms-tenant-iam` 147 + `dms-distributor` 110 + `dms-order` 128 + `dms-commission` 197 + `dms-settlement` 119 + `dms-integration` 74 + `dms-app` 383；`frontend-admin` Vitest 9 文件 55/55 + 双端构建与 favicon 产物通过）；T3.2b 原生 `PLATFORM=linux/arm64` 本地隔离 Docker：`/`、`/favicon.ico`、`/favicon.svg` 均 200，`/actuator/health`、`/internal/health/liveness`、`/swagger-ui/index.html` 经 Nginx 404，`/actuator/health/readiness` 200 `{"status":"UP"}`，`/internal/health/readiness` `data.status=READY`（db/redis/diskSpace/ping/ssl UP），`dms-app` JSON 日志含 `traceId`，MySQL/Redis 零宿主机暴露，单槽切换实测 5s、回滚实测 5s 且 MySQL/Redis 未重启，`backup-mysql.sh full`/`binlog` 成功、`restore-mysql.sh --full --target-db dms_restore_drill` 校验和 OK 且源库/恢复库均 27 表 26 表 checksum 一致，`ops-alert.sh` 正常 exit 0 / 模拟异常 exit 1，演练后容器/镜像/临时目录已清理；T3.3 `docs/QUALITY_SCORE.md` 仅 1 处 `## 验证记录` 二级标题、全仓相对 Markdown 链接 0 死链。详见 [QUALITY_SCORE.md](../../QUALITY_SCORE.md) 最新验证记录与各子任务 Spec 已完成记录。
- 与计划的偏差：T3.2b 首轮在 arm64 宿主机以默认 `PLATFORM=linux/amd64` 经 qemu 模拟运行 Maven 约 24 分钟仍停在 `dependency:go-offline` 后按熔断记录为 Blocked；经用户确认后重跑改用宿主机原生 `PLATFORM=linux/arm64` 并临时注入 Aliyun Maven 镜像加速（`.maven-settings.tmp.xml` 与临时 Dockerfile 行已在构建后撤销，未提交；随后按用户确认已永久落地仓库内 Aliyun Maven 镜像配置），生产默认 `PLATFORM=linux/amd64` 未改动，生产 `linux/amd64` 镜像未在本机验证。其余无偏差。
- 遗留技术债：`TD-002` 已置为 `Resolved`（双端 favicon 补齐、构建产物与容器 `/favicon.ico` 200 实测）；`TD-001` 保持 `Resolved`，`TD-003`–`TD-006` 保持 `Accepted`。未新增技术债；观察项：`dms-app` 启动时 Sa-Token 打印 4 行 ASCII banner 非 JSON 日志（建议后续在 `application-prod.yml` 增加 `sa-token.is-print: false`）、真实 `192.168.0.200` 生产机部署与真实生产 `linux/amd64` 镜像构建、全页面深链/非 Chromium/移动端真实浏览器 E2E 与真实第三方支付/打款网关仍为 `Not measured`，见 T3.2b Spec 与 `docs/QUALITY_SCORE.md`。
- 后续变更（2026-12-29）：按用户确认，Docker 构建永久优先 Aliyun Maven 公共镜像——新增 `deploy/docker/maven-settings.xml`，并在 `deploy/docker/backend.Dockerfile` 构建阶段复制到 `/root/.m2/settings.xml`；生产默认 `PLATFORM=linux/amd64` 不变。
