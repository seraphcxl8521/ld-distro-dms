# T7 熔断交接记录

- 触发原因：原 T7 运行近 30 分钟仍处于方案调研阶段，触发超时熔断拆细为 `T7a` 与 `T7b`。
- 已确认的现状与已完成事项（后续子任务无需重复排查）：
  1. 本机 `ld-distro-dms-mysql` 与 `ld-distro-dms-redis` 容器已启动；注意旧容器中的 `ld_distro_dms` 库可能是老版 `V1__init_schema.sql`，运行真实集成测试前需确保 Flyway 迁移与最新 `V1__init_schema.sql` 一致（或参考 `Makefile` 重建库）。
  2. 分销商冻结/清退拒绝导出（HTTP `403 DISTRIBUTOR_NOT_ACTIVE`）：当前 `IamChannelInterceptor` 仅校验租户启用态，未校验分销商 `ACTIVE` 状态；可通过可选注入 `DistributorStatusFacade`（或独立轻量拦截器）在 `/api/distributor/v1/**` 校验，零破坏既有构造器单测。
  3. 原 T7 未修改任何源码文件，工作树干净。
- 拆分后的接力子任务：
  - **T7a（`pi`，难度 2，~4 分钟）**：落地分销商 `ACTIVE` 状态拦截校验与单测，并确保本地 MySQL/Redis 已就绪最新 Schema。
  - **T7b（`claude`，难度 3，~6 分钟）**：仅专注编写并运行 `DocumentQueryExportMysqlRedisIntegrationTest`。
