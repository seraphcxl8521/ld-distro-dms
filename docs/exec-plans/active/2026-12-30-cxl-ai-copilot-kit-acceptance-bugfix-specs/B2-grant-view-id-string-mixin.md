# B2：`GrantView.id` Jackson MixIn 字符串序列化

## 任务元数据

- **任务编号**：B2（并行修复层，优先级 P0）
- **前置依赖**：无
- **对应缺陷**：High D-A7-02 / D-A9-01（后端治本）
- **关联 Issue / PR**：Issue #24 / Draft PR #25
- **预估完成时长**：4 分钟
- **难度评分**：2 / 4
- **委派智能体**：`pi`
- **工作树**：新开独立工作树 `../ld-distro-dms-bug-b2`
- **分支**：`fix/ai-b2-grant-id-json`（基于 `seraphcxl8521/接入AI-copilot` `4397ae1` 切出）
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-acceptance-bugfix.md](../2026-12-30-cxl-ai-copilot-kit-acceptance-bugfix.md)

## 目标与根因

`OAuthModels.GrantView.id` 为 `long`（19 位雪花 ID，如 `2138183355545260034L` > `Number.MAX_SAFE_INTEGER`），默认以 JSON number 序列化，导致 JS/浏览器 `JSON.parse` 后丢失精度变为 `2138183355545260000`，调用撤销接口报 404，安全回收控制失效。kit 前端类型 `AgentGrantView.id` 已原生兼容 `number | string`。

参考：`dms-agent/src/main/java/com/ld/dms/agent/config/DmsAgentOAuthConfig.java`、`../cxl-ai-copilot-kit/java/agent-oauth-spring-boot-starter/src/main/java/com/cxl/ai/copilot/oauth/model/OAuthModels.java`。

## 精准改动清单

1. 新增 `dms-agent/src/main/java/com/ld/dms/agent/config/GrantViewIdStringMixin.java`：
   - 作为 Jackson MixIn 接口/抽象类，对 `OAuthModels.GrantView.id()` 标注 `@JsonSerialize(using = ToStringSerializer.class)`（不影响 `cxl-ai-copilot-kit` 公共 DTO，也不全局将所有 long 转为 string）。
2. 修改 `dms-agent/src/main/java/com/ld/dms/agent/config/DmsAgentOAuthConfig.java`：
   - 注册 `Jackson2ObjectMapperBuilderCustomizer` Bean，调用 `builder.mixIn(OAuthModels.GrantView.class, GrantViewIdStringMixin.class)`。
3. 在 `dms-agent/src/test/java/com/ld/dms/agent/config/` 补充基础单元测试：
   - 验证通过 Spring `Jackson2ObjectMapperBuilder` 装配 `mixIn` 后，`OAuthModels.GrantView`（`id = 2138183355545260034L`）序列化输出 JSON 字符串 `"id":"2138183355545260034"`（非数字字面量），其他字段（如 `clientId`、`status`、`scopes`、`resourceScopes`）保持不变。

## 禁止改动范围

- 严禁修改 `cxl-ai-copilot-kit` 源码、`dms-app/`、`dms-assistant/`、`dms-distributor/`、`frontend-admin/` 或 `docs/`。
- 严禁在全局 `ObjectMapper` 把所有 `Long`/`long` 统一转为字符串（避免破坏 DMS 既有接口契约）。

## 基础范围自检与交付标准

- 运行 `mvn -B -ntp -pl dms-agent test` 全部通过。
- 在分支 `fix/ai-b2-grant-id-json` 提交改动并填写下方「已完成记录」。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新改动，提交已完成文件并将已完成清单与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Completed
- 已完成改动：
  - 新增 `dms-agent/src/main/java/com/ld/dms/agent/config/GrantViewIdStringMixin.java`，对 `OAuthModels.GrantView.id()` 标注 `@JsonSerialize(using = ToStringSerializer.class)`。
  - 修改 `dms-agent/src/main/java/com/ld/dms/agent/config/DmsAgentOAuthConfig.java`，注册 `Jackson2ObjectMapperBuilderCustomizer` Bean 并调用 `builder.mixIn(OAuthModels.GrantView.class, GrantViewIdStringMixin.class)`。
  - 新增 `dms-agent/src/test/java/com/ld/dms/agent/config/GrantViewIdStringMixinTest.java`，验证经 Spring `Jackson2ObjectMapperBuilder` 装配后 `id` 输出为 JSON 字符串 `"2138183355545260034"`，且 `clientId`、`status`、`scopes`、`resourceScopes` 保持不变。
- 验证命令与结果：
  - `export JAVA_HOME=/opt/homebrew/opt/openjdk@21 PATH="/opt/homebrew/opt/openjdk@21/bin:$PATH" && mvn -B -ntp -pl dms-agent test` → `BUILD SUCCESS`，`Tests run: 87, Failures: 0, Errors: 0, Skipped: 0`。
- 剩余未完成项：无。
