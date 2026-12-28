你是阶段 3 拆细子任务 T7b-2 的执行智能体（真实 HTTP 受控导出与安全机制集成测试）。

## 任务目标（聚焦单一职责，控制在 5 分钟内完成）
仅新建 **1 个集成测试类**：`dms-app/src/test/java/com/ld/dms/app/integration/DocumentExportSecurityMysqlRedisIntegrationTest.java`。
**不要花时间编排冗长的 Outbox / 外部打款回调造数**：直接用 `JdbcTemplate` 插入最小样本行（或复用既有租户/分销商创建方法），专注用真实 HTTP + MySQL + Redis 验证受控 CSV 导出的全部安全机制与格式契约！
本机 Colima + `ld-distro-dms-mysql` + `ld-distro-dms-redis` 已启动且 Healthy，最新 `V1__init_schema.sql` 已迁移至 `ld_distro_dms_export` 库；环境变量位于主工作树 `/Volumes/Data_Mac/Workspace/orca/workspaces/ld-distro-dms-export/.env`（不要把 `.env` 提交进 Git）。

## 允许修改的文件范围
- `dms-app/src/test/java/com/ld/dms/app/integration/DocumentExportSecurityMysqlRedisIntegrationTest.java`（新建）
- 若真实 MySQL/Redis 联调暴露阶段 1/2 的实际导出/限流/权限 Bug，允许做最小化精准修复并在汇报中明确列出。

## 测试场景（`@Tag("integration")` + `@SpringBootTest(webEnvironment = RANDOM_PORT, properties = { ..., "dms.export.max-rows.tenant=2", "dms.export.max-rows.distributor=2" })`）
- 使用唯一租户编码（如带 `System.nanoTime()` 后缀）避免与其他测试冲突；每个用例前清理对应测试租户/用户的 Redis 导出限流键（`dms:export:rl:*`）。
1. **权限与隔离（HTTP）**：
   - 租户账号缺少 `export:execute` 权限调导出返回 HTTP `403`；
   - 租户 A 导出结果不含租户 B 的数据；
   - 分销商 A 导出仅含本人数据（不含同租户分销商 B）；
   - 冻结分销商访问分销商导出接口返回 HTTP `403`（`40305 DISTRIBUTOR_NOT_ACTIVE`；可登录后直接 DB 置为 `FROZEN` 模拟已持 Token 被拦截，测试 `IamChannelInterceptor` 兜底）；
   - 分销商访问租户导出接口返回 HTTP `403`。
2. **时间窗与超限预检（HTTP）**：
   - 缺少 `from`/`to` 或跨度 > 93 天返回 HTTP `400`；
   - 租户插入 3 条订单（超过 `max-rows.tenant=2`）调导出，断言返回 HTTP `422`、JSON 错误码 `42219`，且响应 `Content-Type` 为 `application/json`（绝无残缺 CSV 输出）。
3. **真实 Redis 限流（HTTP）**：
   - 同一租户操作员连续两次调导出：第 1 次 HTTP `200`，第 2 次 HTTP `429` 且携带 `Retry-After` 响应头。
4. **CSV 内容、脱敏、RFC-4180 转义与防公式注入（HTTP）**：
   - 订单行 SKU 名称含 `,`、`"`、换行与 `=CMD()`，提现驳回原因含 `+1+1`、金额含负数流水、收款信息含脱敏掩码（`payee_info_masked`）与密文（不含明文卡号/手机号）：
   - 断言响应字节以 UTF-8 BOM（`0xEF 0xBB 0xBF`）开头、`Content-Disposition: attachment`；
   - 断言金额列为元（保留 2 位小数，负数不被误加单引号）、分润比例列为百分比（保留 2 位小数）；
   - 断言提现导出不含任何明文 PII，仅含脱敏值；
   - 断言含特殊字符的文本已 RFC-4180 双引号转义，且 `=CMD()`/`+1+1` 已前置单引号 `'`。

## 验证执行
```bash
set -a && . /Volumes/Data_Mac/Workspace/orca/workspaces/ld-distro-dms-export/.env && set +a && JAVA_HOME=/opt/homebrew/opt/openjdk@21 PATH="/opt/homebrew/opt/openjdk@21/bin:$PATH" mvn -pl dms-app test -Dtest=DocumentExportSecurityMysqlRedisIntegrationTest -Dgroups=integration -Ddms.test.excludedGroups=none
```
通过后使用中文 commit message 在当前子分支提交（不 push）。

## 交付与汇报
完成后汇报：新增/修改文件清单、是否修复联调 Bug、测试通过数、commit hash。
Placement: this machine (local), the user named it.
