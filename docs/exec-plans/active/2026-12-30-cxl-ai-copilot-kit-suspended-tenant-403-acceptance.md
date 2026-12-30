# 停用租户 AI 接口 `403/40302` 修复独立集成验收计划（Issue #24 / PR #25）

- **状态**：Active（环境就绪，F1-A 已派发）
- **创建日期**：2026-12-30
- **关联 Issue**：[#24](https://github.com/seraphcxl8521/ld-distro-dms/issues/24)
- **关联 Draft PR**：[#25](https://github.com/seraphcxl8521/ld-distro-dms/pull/25)
- **关联修复**：[suspended-tenant-403-fix](../completed/2026-12-30-cxl-ai-copilot-kit-suspended-tenant-403-fix.md)（`26c923a` 代码+测试、`39ac6ae` 文档）
- **关联复测**：[retest-acceptance](../completed/2026-12-30-cxl-ai-copilot-kit-retest-acceptance.md)（R5 遗留 4 条 Low 口径观察）
- **验收工作树**：`/Volumes/Data_Mac/Workspace/orca/workspaces/ld-distro-dms/接入AI-copilot`（分支 `seraphcxl8521/接入AI-copilot`，基线 `39ac6ae`）
- **Sub-task Spec**：`docs/exec-plans/active/2026-12-30-cxl-ai-copilot-kit-suspended-tenant-403-acceptance-specs/F1-A-suspended-tenant-403-independent-acceptance.md`
- **委派智能体**：`codex`（独立只验不改源码）

## 环境

- 隔离 MySQL 8.0 `127.0.0.1:18801`（`ld-distro-dms-aif1-mysql`，Flyway V1 31 表 + `demo_seed.sql` 1040 单 + `f1_*` 账号与临时租户 `ACC_AI_F1_T`(930)）；
- 隔离 Redis 7 `127.0.0.1:18802`（`ld-distro-dms-aif1-redis`，DB0）；
- 主后端 `127.0.0.1:18803`（prod profile，`DMS_AI_API_KEY` 空 → 离线 BM25，`MOBILE_HMAC_SALT` 对齐 demo 种子，`DMS_AGENT_OAUTH_ISSUER=http://127.0.0.1:18803`）；
- 凭据与只读辅助：`/private/tmp/dms-aif1/creds.env`、`bin/db-query.sh`、`bin/redis-inspect.sh`（不提交，验收后销毁）。

## 任务与运行台账

| 任务 | dispatch / task | 范围 | 智能体（难度） | startedAt | 状态 | 结果 |
| --- | --- | --- | --- | --- | --- | --- |
| F1-A | ctx_3235f388f9c8 / task_8423ef9cd297 | 停用租户 403/40302 独立集成验收 | `codex`（3） | 2026-12-30 17:31 | Running | 派发成功；待回报 |

## 巡检日志

| 巡检时间 | 触发方式 | 在途任务与已运行时长 | 核对结果 | 处置动作 |
| --- | --- | --- | --- | --- |
| 2026-12-30 17:41 | 5 分钟计时巡检 | F1-A 约 10 分钟 | F1-A live/working；`:18803` readiness 200；工作区暂无未提交 Spec 记录改动 | 未满 25 分钟，不干预；续挂下一轮 5 分钟计时 |
| 2026-12-30 17:36 | 5 分钟计时巡检 | F1-A 约 5 分钟 | F1-A state=ready/liveness=live/activity=working；`:18803` readiness 200；独立库 `mvn -B -ntp -pl dms-app -am test -Dgroups=integration` 43/43 BUILD SUCCESS（exit=0） | 未满 25 分钟，不干预；续挂下一轮 5 分钟计时 |
| 2026-12-30 17:30 | 环境核验 | F1-A 待派发 | MySQL/Redis 容器就绪，Flyway 32 表（含 history）、demo_seed 1040 单、`f1_*` 4 账号、租户 930 与角色 `9300201`/`9300202` 实查一致；`:18803` readiness 200、`/.well-known` 200、平台管理员/f1_admin/分销商 T1 登录均 200、`code=0` | 挂下一轮 5 分钟计时 |

## 判定标准

- **Passing**：0 Blocker / 0 High / 0 Medium；F1 停用租户 `403/40302` 在 `/api/assistant/*`、`/mcp`、`/api/agent/tools/**` 全部验证通过；无效/撤销/停用账号等仍 `401`、RBAC 仍 `403`、跨通道不回归；隔离环境与临时数据销毁后 0 残留。
- **Failing**：任一 Blocker / High / Medium 真实产品缺陷或未修复 F1 行为。

## 结果（完成时填写）

- 最终判定：待执行
- 断言统计：待执行
- 缺陷清单：待执行
- 隔离环境清理核验：待执行
