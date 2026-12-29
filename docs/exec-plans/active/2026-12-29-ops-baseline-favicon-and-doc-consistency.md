# 运维基线、Favicon 404 治理与全仓文档一致性实现计划（Issue #15）

- **状态**：Active（计划已确认并落盘，暂未启动执行）
- **创建日期**：2026-12-29
- **关联 Issue**：[#15 feat(ops): 落地单机运维与发布基线（192.168.0.200:10020 + frp）、修复 favicon 404 与全仓文档一致性](https://github.com/seraphcxl8521/ld-distro-dms/issues/15)
- **关联 Draft PR**：[#16 feat(ops): 落地单机运维与发布基线、修复 favicon 404 与全仓文档一致性 (#15)](https://github.com/seraphcxl8521/ld-distro-dms/pull/16)
- **主工作树**：`/Volumes/Data_Mac/Workspace/orca/workspaces/ld-distro-dms-ops-baseline`
- **主分支**：`feat/ops-baseline-and-cleanup`（基于 `main` `58395cd`）
- **子任务 Spec 目录**：`docs/exec-plans/active/2026-12-29-ops-baseline-favicon-and-doc-consistency-specs/`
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
| [ ] | T1.1 | 容器镜像底座与 Nginx 反代配置 | 5 分钟 | 2 | `../ld-distro-dms-ops-t1-1` / `ops/t1-1-docker-nginx` | `pi` | [T1.1](2026-12-29-ops-baseline-favicon-and-doc-consistency-specs/T1.1-docker-images-and-nginx.md) |
| [ ] | T1.2 | 本地仿真与单机生产 Compose 编排 + frp 模板 | 6 分钟 | 3 | `../ld-distro-dms-ops-t1-2` / `ops/t1-2-compose-frp` | `claude` | [T1.2](2026-12-29-ops-baseline-favicon-and-doc-consistency-specs/T1.2-compose-and-frp-config.md) |
| [ ] | T1.3 | 单槽 30s 发布回滚脚本、`Makefile` 扩展与 `deploy/README.md` | 6 分钟 | 3 | `../ld-distro-dms-ops-t1-3` / `ops/t1-3-release-makefile` | `claude` | [T1.3](2026-12-29-ops-baseline-favicon-and-doc-consistency-specs/T1.3-release-script-and-makefile.md) |
| [ ] | T1.4 | MySQL 全量/增量备份与 PITR 恢复脚本 | 5 分钟 | 2 | `../ld-distro-dms-ops-t1-4` / `ops/t1-4-backup-restore` | `pi` | [T1.4](2026-12-29-ops-baseline-favicon-and-doc-consistency-specs/T1.4-mysql-backup-and-restore.md) |
| [ ] | T1.5 | 四类轻量告警巡检脚本（通用 Webhook） | 5 分钟 | 2 | `../ld-distro-dms-ops-t1-5` / `ops/t1-5-ops-alert` | `pi` | [T1.5](2026-12-29-ops-baseline-favicon-and-doc-consistency-specs/T1.5-ops-alert-script.md) |

### Wave 2：后端可观测、Favicon 治理与文档同步（5 并发，独立工作树）

| 状态 | 编号 | 子任务名称 | 预估时长 | 难度分 | 独立工作树 / 临时分支 | 委派智能体 | Spec |
| --- | --- | --- | --- | --- | --- | --- | --- |
| [ ] | T2.1 | 后端 JSON 结构化日志、优雅停机与真实 `readiness` 探针 | 6 分钟 | 3 | `../ld-distro-dms-ops-t2-1` / `ops/t2-1-json-log-readiness` | `claude` | [T2.1](2026-12-29-ops-baseline-favicon-and-doc-consistency-specs/T2.1-backend-json-log-and-readiness.md) |
| [ ] | T2.2 | 根目录 `.env.example` 清理与 `ProductionSecurityValidator` 对齐 | 5 分钟 | 2 | `../ld-distro-dms-ops-t2-2` / `ops/t2-2-env-validator` | `pi` | [T2.2](2026-12-29-ops-baseline-favicon-and-doc-consistency-specs/T2.2-env-example-and-prod-validator.md) |
| [ ] | T2.3 | 双端 `/favicon.ico` 404 治理（`TD-002`） | 4 分钟 | 1 | `../ld-distro-dms-ops-t2-3` / `ops/t2-3-favicon` | `pi` | [T2.3](2026-12-29-ops-baseline-favicon-and-doc-consistency-specs/T2.3-favicon-fix.md) |
| [ ] | T2.4 | 新增 ADR `014` 并同步运维/安全文档与 ADR 索引 | 5 分钟 | 2 | `../ld-distro-dms-ops-t2-4` / `ops/t2-4-adr014-ops-docs` | `pi` | [T2.4](2026-12-29-ops-baseline-favicon-and-doc-consistency-specs/T2.4-adr014-and-ops-security-docs.md) |
| [ ] | T2.5 | 全仓其余权威文档一致性清理 | 5 分钟 | 2 | `../ld-distro-dms-ops-t2-5` / `ops/t2-5-doc-consistency` | `pi` | [T2.5](2026-12-29-ops-baseline-favicon-and-doc-consistency-specs/T2.5-doc-consistency-cleanup.md) |

### Wave 3：合流、基础范围验证与质量收口（串行，主工作树，不开新工作树）

| 状态 | 编号 | 子任务名称 | 预估时长 | 难度分 | 工作树 | 委派智能体 | Spec |
| --- | --- | --- | --- | --- | --- | --- | --- |
| [ ] | T3.1 | 主工作树合流 Wave 1/2、清理临时工作树与静态/Compose/死链校验 | 5 分钟 | 2 | 主工作树 | `pi` | [T3.1](2026-12-29-ops-baseline-favicon-and-doc-consistency-specs/T3.1-merge-and-static-checks.md) |
| [ ] | T3.2a | 基础范围代码门禁（`make verify`） | 5 分钟 | 2 | 主工作树 | `pi` | [T3.2a](2026-12-29-ops-baseline-favicon-and-doc-consistency-specs/T3.2a-verify-baseline.md) |
| [ ] | T3.2b | 基础范围容器仿真、单槽发布/回滚、备份恢复演练与 Favicon 冒烟 | 7 分钟 | 3 | 主工作树 | `claude` | [T3.2b](2026-12-29-ops-baseline-favicon-and-doc-consistency-specs/T3.2b-ops-and-favicon-smoke.md) |
| [ ] | T3.3 | 更新 `docs/QUALITY_SCORE.md`、关闭 `TD-002` 并归档执行计划 | 4 分钟 | 1 | 主工作树 | `pi` | [T3.3](2026-12-29-ops-baseline-favicon-and-doc-consistency-specs/T3.3-quality-score-and-archive.md) |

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

### 运行台账（派发即登记，当前未启动执行）

| 任务编号 | dispatchId / sessionId | 工作树 / 分支 | 委派智能体（难度） | startedAt | 状态 | 备注 / 产物 |
| --- | --- | --- | --- | --- | --- | --- |
| （尚未派发） | - | - | - | - | Pending | 等待启动执行指令 |

### 巡检日志

| 巡检时间 | 触发方式 | 在途任务与已运行时长 | 核对结果 | 处置动作 |
| --- | --- | --- | --- | --- |
| （尚未启动） | - | - | - | - |

---

## 结果（完成时填写）

- 实际结果：待执行
- 验证证据：待执行
- 与计划的偏差：待执行
- 遗留技术债：待执行
