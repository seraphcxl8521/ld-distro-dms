# Tech Debt Tracker

> 职责：记录已知但暂缓处理的技术债，避免它们只存在于口头约定中。

## 当前记录

| ID | 区域 | 问题与证据 | 影响 | 状态 | 下一步 / 关联计划 |
| --- | --- | --- | --- | --- | --- |
| TD-001 | `dms-distributor` / Outbox | `OutboxEventPublisher` 全仓库尚无 Spring Bean 持久化实现，`DistributorAuthService` / `TenantDistributorService` 通过 `ObjectProvider<OutboxEventPublisher>.getIfAvailable()` 可选注入，缺失时静默跳过 `DistributorActivated` 事件发布，`cmn_outbox_event` 运行期不会写入 | `DistributorActivated` 事件在运行期丢失，下游模块收不到分销商激活事件；后续订单/结算依赖该事件时会出现数据缺失 | Resolved | 2026-12-28 已修复：`MyBatisOutboxEventPublisher` 实现于 `dms-app`（`dms-app/src/main/java/com/ld/dms/app/infrastructure/outbox/`），由 `MyBatisOutboxEventPublisherTest` 4/4 覆盖单测，并经 `OrderMysqlRedisIntegrationTest` 5/5 在真实 MySQL 验证 `cmn_outbox_event` 持久化写入（`DistributionOrderCreated`/`DistributionOrderSettled`）；见 [2026-12-28-dms-order-implementation.md](completed/2026-12-28-dms-order-implementation.md) |

## 记录格式

| ID | 区域 | 问题与证据 | 影响 | 状态 | 下一步 / 关联计划 |
| --- | --- | --- | --- | --- | --- |

## 状态约定

- `Open`：已确认存在，尚未安排处理。
- `Planned`：已决定处理，并关联执行计划。
- `Accepted`：明确接受暂不处理，需要写明理由和复查条件。
- `Resolved`：已修复，附验证结果和日期。

## 维护规则

- 只记录有具体证据的债务，例如重复逻辑、已知缺口、临时绕过或待补测试。
- 新条目至少写明影响、触发条件和下一步，不写“以后优化”这类无法执行的描述。
- 执行计划如果明确暂缓某项工作，应同时在这里登记；完成后更新状态并保留验证记录。
- 相关规范见 [PLANS.md](../PLANS.md)，质量影响见 [QUALITY_SCORE.md](../QUALITY_SCORE.md)。
