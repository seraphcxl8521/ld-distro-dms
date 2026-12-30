# 停用租户 AI 接口 `403/40302` 修复独立集成验收计划（Issue #24 / PR #25）

- **状态**：Completed（2026-12-30，F1-A 与协调员收口全部执行；最终判定 **Passing**，93 断言 92 PASS / 1 FAIL 为 RB12 Low 口径观察）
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
| F1-A | ctx_3235f388f9c8 / task_8423ef9cd297 | 停用租户 403/40302 独立集成验收 | `codex`（3） | 2026-12-30 17:31 → 17:43 完成 | Passed | 合计 **92 PASS / 1 FAIL（93 项）**：静态与边界 8/8 PASS；运行期黑盒 84 PASS / 1 FAIL（85 项）。5 个入口（suggestions、chat/stream、/mcp、GET /api/agent/tools、POST /api/agent/tools/dms_search_orders）停用租户全部 HTTP 403 + `application/json` 非空 + `code=40302`「租户已停用」，无 401/500/406/空体、无 ERROR 堆栈；无效/篡改/匿名/撤销授权/停用账号仍 401；RBAC 越权仍 403/40300；跨通道与恢复后重签 Token 200、停用前旧 Agent Token 401；唯一 FAIL 为 RB12（停用前签发的租户助手会话在租户恢复 ACTIVE 后返回 200，Spec 字面预期 401），裁决为 Low 口径观察 O-F1A-01；清理：5 条 grant 全 REVOKED、0 ACTIVE、0 会话、租户 930 与 f1_* 均 ACTIVE、角色 9300202 权限保持 `[distributor:read]`；残余 DCR 客户端 `dcr_2138208402322321410` 待销毁 |

## 巡检日志

| 巡检时间 | 触发方式 | 在途任务与已运行时长 | 核对结果 | 处置动作 |
| --- | --- | --- | --- | --- |
| 2026-12-30 17:43 | F1-A 完成回报 + 环境销毁 | F1-A 约 12 分钟（已完成） | F1-A 92 PASS / 1 FAIL（RB12 Low 口径观察，0 Blocker/High/Medium）；隔离环境按 PID 停止 `:18803`，删除 `ld-distro-dms-aif1-mysql`/`ld-distro-dms-aif1-redis` 容器与 `/private/tmp/dms-aif1`；端口 18801–18805 与 8080 0 监听、`docker ps -a` 无 aif1/aiacc/airetest 容器、`ps` 残留 0 | 判定 **Passing**；归档计划与 Spec，更新 QUALITY_SCORE/AGENTS/PLANS，提交推送并评论 PR #25 |
| 2026-12-30 17:41 | 5 分钟计时巡检 | F1-A 约 10 分钟 | F1-A live/working；`:18803` readiness 200；工作区暂无未提交 Spec 记录改动 | 未满 25 分钟，不干预；续挂下一轮 5 分钟计时 |
| 2026-12-30 17:36 | 5 分钟计时巡检 | F1-A 约 5 分钟 | F1-A state=ready/liveness=live/activity=working；`:18803` readiness 200；独立库 `mvn -B -ntp -pl dms-app -am test -Dgroups=integration` 43/43 BUILD SUCCESS（exit=0） | 未满 25 分钟，不干预；续挂下一轮 5 分钟计时 |
| 2026-12-30 17:30 | 环境核验 | F1-A 待派发 | MySQL/Redis 容器就绪，Flyway 32 表（含 history）、demo_seed 1040 单、`f1_*` 4 账号、租户 930 与角色 `9300201`/`9300202` 实查一致；`:18803` readiness 200、`/.well-known` 200、平台管理员/f1_admin/分销商 T1 登录均 200、`code=0` | 挂下一轮 5 分钟计时 |

## 判定标准

- **Passing**：0 Blocker / 0 High / 0 Medium；F1 停用租户 `403/40302` 在 `/api/assistant/*`、`/mcp`、`/api/agent/tools/**` 全部验证通过；无效/撤销/停用账号等仍 `401`、RBAC 仍 `403`、跨通道不回归；隔离环境与临时数据销毁后 0 残留。
- **Failing**：任一 Blocker / High / Medium 真实产品缺陷或未修复 F1 行为。

## 结果（完成时填写）

- **最终判定**：**Passing**（0 Blocker / 0 High / 0 Medium）。F1 停用租户 `403/40302` 在真实隔离环境 5 个入口全部验证通过；无效/撤销/停用账号保持 `401`、RBAC 保持 `403`、跨通道无回归；独立库 `make verify-integration` 43/43 `BUILD SUCCESS`；隔离环境销毁后 0 残留。
- **断言统计**：F1-A 合计 **93 项：92 PASS / 1 FAIL**（静态与边界审计 8/8 PASS；运行期黑盒 85 项：84 PASS / 1 FAIL）。唯一 FAIL 为 RB12，裁决为 Low 口径观察，不阻塞 Passing。
  - 基线 13/13 PASS；停用租户 `403/40302` 10/10 PASS（5 入口主断言 + 5 条 traceId 无 ERROR 堆栈/日志校验）；无效凭据不过度拦截与跨通道 23/23 PASS；恢复与账号停用 12/12 PASS；RBAC 与恢复基线 11 PASS / 1 FAIL；恢复后撤销授权仍 401 5/5 PASS；清理与零残留 10/10 PASS。
- **缺陷清单**：无 Blocker / High / Medium 真实产品缺陷。
  - **Observation / Low｜O-F1A-01（RB12，验收期望口径偏差，非 F1 引入缺陷）**：停用前签发的 `f1_admin` 助手会话（Sa-Token）在租户恢复 `ACTIVE` 后 `GET /api/assistant/suggestions` 返回 `200 code=0 mode=offline`，而 Spec 字面按 `token_version` 自增预期 `401`。根因：`PlatformTenantService.updateTenantStatus` 停用时只递增租户下 `token_version`（保障 Agent JWT 秒级失效），未 `kickout` Sa-Token 会话；停用期间该会话被 `DmsPrincipalResolver` 以 `403/40302` 拒绝，恢复后按既有 ADR 008 设计恢复访问。F1 已使停用期间 fail-closed 403，恢复后旧人类会话行为属既有会话生命周期口径，与 `/api/tenant/**` 一致，不作为产品缺陷；如需停用即踢下线可另立需求。Evidence: `F1-A` Spec（运行脚本 `run2.log`/`evidence.json` 随环境销毁，结论已回写 Spec）。
  - **Observation / Info｜O-F1A-02**：DCR 无客户端删除 API，`dcr_2138208402322321410`（`f1a-1798623583-857808`）随隔离环境销毁，关联 5 条 grant 已全 REVOKED。
  - **未测边界**：过期 JWT（签名有效、`exp` 已过）在真实环境未构造（无签名密钥；以篡改签名 JWT 覆盖 `parseAndVerify` 失败路径，过期分支由 `DmsAgentTokenAuthenticatorTest` 覆盖）；真实 `make verify` 与前端/浏览器验证不在本任务范围。
- **隔离环境清理核验（2026-12-30 17:43）**：按 PID 停止 `:18803` 进程（`ps` 残留 0）；`docker rm -f ld-distro-dms-aif1-mysql ld-distro-dms-aif1-redis` 成功；删除 `/private/tmp/dms-aif1` 后目录不存在；`lsof` 核验端口 `18801`–`18805` 与 `8080` 监听数均为 0；`docker ps -a` 名称含 `aif1`/`aiacc`/`airetest` 容器 0 个。
