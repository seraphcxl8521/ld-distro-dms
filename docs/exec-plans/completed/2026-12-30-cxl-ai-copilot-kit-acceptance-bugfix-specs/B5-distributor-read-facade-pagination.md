# B5：`DistributorReadFacadeImpl` 移除 `.last("LIMIT ...")` 改用标准分页

## 任务元数据

- **任务编号**：B5（并行修复层，优先级 P2）
- **前置依赖**：无
- **对应缺陷**：Low-4（A1 观察项：本次 PR 新增的 1 处 `.last("LIMIT ...")` 拼接）
- **关联 Issue / PR**：Issue #24 / Draft PR #25
- **预估完成时长**：4 分钟
- **难度评分**：1 / 4
- **委派智能体**：`pi`
- **工作树**：新开独立工作树 `../ld-distro-dms-bug-b5`
- **分支**：`fix/ai-b5-facade-pagination`（基于 `seraphcxl8521/接入AI-copilot` `4397ae1` 切出）
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-acceptance-bugfix.md](../2026-12-30-cxl-ai-copilot-kit-acceptance-bugfix.md)

## 目标与根因

A1 静态审计指出本次 PR 在 `dms-distributor/src/main/java/com/ld/dms/distributor/application/facade/DistributorReadFacadeImpl.java:75` 新增了 1 处 `.last("LIMIT " + offset + ", " + pageSize)` 拼接；应改为 MyBatis-Plus 标准 `Page<DistributorEntity>` 参数化分页，保持与持久层规范一致，不触碰历史存量 `.last(`。

参考：`dms-distributor/src/main/java/com/ld/dms/distributor/application/facade/DistributorReadFacadeImpl.java`。

## 精准改动清单

1. 修改 `dms-distributor/src/main/java/com/ld/dms/distributor/application/facade/DistributorReadFacadeImpl.java`：
   - 将第 75 行 `.last("LIMIT " + offset + ", " + pageSize)` + `selectList(...)` 替换为 `Page<DistributorEntity> page = new Page<>(pageNo, pageSize, false);`（若原逻辑已有独立 `count` 则关闭自动 count，避免多余 SQL）并调用 `distributorMapper.selectPage(page, pageWrapper)` 返回 records。
   - 保持分页参数边界校验与返回值语义 100% 不变。
2. 核对并更新/补充 `dms-distributor/src/test/` 下对应 `DistributorReadFacadeImpl` 单元测试（若测试使用 mock `selectList` 需同步对齐 `selectPage` 桩与分页参数断言）。

## 禁止改动范围

- 严禁修改历史存量 `DistributorPortalService`、`DistributorAuthService`、`TenantDistributorService` 中的 `.last(`。
- 严禁修改 `dms-app/`、`dms-assistant/`、`dms-agent/`、`frontend-admin/` 或 `docs/`。

## 基础范围自检与交付标准

- 运行 `mvn -B -ntp -pl dms-distributor test` 全部通过。
- 确认 `DistributorReadFacadeImpl.java` 中 `.last(` 为 0 处。
- 在分支 `fix/ai-b5-facade-pagination` 提交改动并填写下方「已完成记录」。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新改动，提交已完成文件并将已完成清单与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Completed
- 已完成改动：
  - `DistributorReadFacadeImpl.searchDistributors` 移除 `.last("LIMIT " + offset + ", " + pageSize)` 与 `selectList`，改为 `new Page<>(pageNo, pageSize, false)` + `distributorMapper.selectPage(...)`（已有独立 `selectCount`，关闭自动 count）；分页边界校验、空结果短路与返回语义保持不变。
  - `DistributorReadFacadeImplTest` 将搜索分页用例的桩从 `selectList` 对齐为 `selectPage`，并断言 `current=2`、`size=10`、`searchCount=false` 及分页 wrapper 不含 `LIMIT`。
- 验证命令与结果：
  - `rg -n '\.last\(' dms-distributor/src/main/java/com/ld/dms/distributor/application/facade/DistributorReadFacadeImpl.java`：0 处（无匹配，退出码 1）。
  - `mvn -B -ntp -pl dms-distributor test`：Tests run: 118, Failures: 0, Errors: 0, Skipped: 0，BUILD SUCCESS。
- 剩余未完成项：无。
