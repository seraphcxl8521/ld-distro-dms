# T02：Maven 10 模块骨架与基础库坐标管理

## 任务元数据

- **任务编号**：T02（DAG 零依赖基础层，优先级 P0）
- **前置依赖**：无
- **关联 Issue**：Issue #24
- **预估完成时长**：5 分钟
- **难度评分**：2 / 4
- **委派智能体**：`pi`
- **工作树**：新开独立工作树 `../ld-distro-dms-ai-t02`
- **分支**：`ai/t02-maven-skeleton`（基于主分支最新 `HEAD` 切出）
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-integration.md](../2026-12-30-cxl-ai-copilot-kit-integration.md)

## 目标与参考

扩展仓库为 10 模块化单体，新增 `dms-assistant` 与 `dms-agent` 两个薄适配模块 POM 骨架，在根 `pom.xml` 与 `dms-app/pom.xml` 完成 `com.cxl.ai:*:0.1.0-SNAPSHOT` 坐标管理与单向依赖约束。

参考：`../cxl-ai-copilot-kit/java/pom.xml`、`../ld-car-dealership-erp/docs/design-docs/016-cxl-ai-copilot-kit-integration.md`。

## 精准改动清单

1. 修改根 `pom.xml`：
   - `<modules>` 追加 `<module>dms-assistant</module>` 与 `<module>dms-agent</module>`；
   - `<properties>` 新增 `<cxl-ai-copilot-kit.version>0.1.0-SNAPSHOT</cxl-ai-copilot-kit.version>`；
   - `<dependencyManagement>` 声明 `com.ld.dms:dms-assistant`、`com.ld.dms:dms-agent` 以及 `com.cxl.ai:ai-runtime-core`、`ai-runtime-satoken`、`ai-assistant-spring-boot-starter`、`agent-mcp-spring-boot-starter`、`agent-oauth-spring-boot-starter`。
2. 新建 `dms-assistant/pom.xml`（及占位 `package-info.java`）：
   - 仅依赖 `dms-common`、`dms-tenant-iam`（只读查询租户/登录态）、`ai-assistant-spring-boot-starter`、`ai-runtime-satoken`、MyBatis-Plus 与测试依赖；严禁依赖 `dms-distributor`/`dms-order`/`dms-commission`/`dms-settlement`/`dms-integration` 或 `dms-agent`。
3. 新建 `dms-agent/pom.xml`（及占位 `package-info.java`）：
   - 单向依赖 `dms-common`、`dms-assistant`、6 个业务模块（供只读 Facade 调用）、`agent-mcp-spring-boot-starter`、`agent-oauth-spring-boot-starter`、MyBatis-Plus 与测试依赖。
4. 修改 `dms-app/pom.xml`：引入 `dms-assistant` 与 `dms-agent`。

## 禁止改动范围

- 严禁修改 `dms-common/pom.xml` 及 6 个业务模块的 `pom.xml`（确保零 `com.cxl.ai` 传递依赖）。
- 严禁修改 `V1__init_schema.sql`、`dms-tenant-iam/src/**`、`docs/`、`Makefile`、`deploy/` 或 `frontend-*`。

## 基础范围自检与交付标准

- 确认本地 `~/.m2` 存在 `com.cxl.ai:*:0.1.0-SNAPSHOT` 后运行 `mvn -B -ntp test-compile` 通过。
- 确认 `dms-common` 及业务模块依赖树不含 `com.cxl.ai`。
- 在分支 `ai/t02-maven-skeleton` 提交改动并填写下方「已完成记录」。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新改动，提交已完成文件并将已完成清单与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Completed
- 已完成改动：
  - 根 `pom.xml`：`<modules>` 追加 `dms-assistant`、`dms-agent`；新增 `cxl-ai-copilot-kit.version=0.1.0-SNAPSHOT`；`<dependencyManagement>` 增加 `com.ld.dms:dms-assistant`、`com.ld.dms:dms-agent` 与 5 个 `com.cxl.ai` 坐标。
  - 新建 `dms-assistant/pom.xml` 与 `com.ld.dms.assistant` 占位 `package-info.java`：仅依赖 `dms-common`、`dms-tenant-iam`、`ai-assistant-spring-boot-starter`、`ai-runtime-satoken`、MyBatis-Plus 与测试依赖。
  - 新建 `dms-agent/pom.xml` 与 `com.ld.dms.agent` 占位 `package-info.java`：单向依赖 `dms-common`、`dms-assistant`、6 个业务模块、`agent-mcp-spring-boot-starter`、`agent-oauth-spring-boot-starter`、MyBatis-Plus 与测试依赖。
  - 修改 `dms-app/pom.xml`：引入 `dms-assistant` 与 `dms-agent`。
- 验证命令与结果：
  - `mvn -B -ntp test-compile`：BUILD SUCCESS（11/11 模块，含新增 `dms-assistant`、`dms-agent`）。
  - `mvn -B -ntp -pl dms-common,dms-tenant-iam,dms-distributor,dms-order,dms-commission,dms-settlement,dms-integration dependency:tree`：exit 0，`com.cxl.ai` 匹配 0 行。
  - `mvn -B -ntp -pl dms-assistant dependency:tree`：仅出现 `dms-common` 与 `dms-tenant-iam`，无禁止依赖。
- 剩余未完成项：无。未修改 `dms-common` 与 6 个业务模块的 `pom.xml`。
