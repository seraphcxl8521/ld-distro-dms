# 004 技术栈与基础中间件选型

- **状态**：Accepted
- **最近更新**：2026-12-29
- **关联文档**：[ARCHITECTURE.md](../../ARCHITECTURE.md)、[docs/FRONTEND.md](../FRONTEND.md)、[001-modular-monolith-and-module-boundaries.md](001-modular-monolith-and-module-boundaries.md)、[002-saas-shared-db-tenant-isolation.md](002-saas-shared-db-tenant-isolation.md)

## 背景与问题

在明确 8 模块后端模块化单体、SaaS 共享库表 `tenant_id` 隔离、正逆向分润账务流转与双端前端形态后，需要敲定具有较强长期锁定效应的语言版本、构建工具、ORM、鉴权框架、中间件边界、前端组件生态以及资金精度底线。

## 约束

- 必须原生支撑 MySQL 共享库表 `tenant_id` 强制拦截，以及复杂的分销商层级树与财务对账聚合查询。
- 必须支持 4 套隔离通道（平台超管、租户运营、分销商移动端、外部商城开放回调）与冻结即时踢下线风控。
- 一期团队追求低运维成本与高研发效率，避免过早引入重型分布式中间件。
- 资金核算与部分退款分摊必须杜绝浮点误差。

## 决策

1. **后端核心与构建**：**Java 21 (LTS) + Spring Boot 3.4.x + Maven 多模块**（对应 8 个后端子模块）。
2. **存储、ORM 与迁移**：**MySQL 8.0 + MyBatis-Plus 3.5.x + Flyway**。
   - 使用 MyBatis-Plus `TenantLineInnerInterceptor` 强制注入 `tenant_id`，平台超管跨租户查询通过白名单注解显式放行。
   - 使用 Flyway 管理版本化 DDL 迁移脚本，作为生成 `docs/generated/db-schema.md` 的唯一源头。
3. **4 通道认证与鉴权**：**Sa-Token（多账号体系 `StpLogic`）+ 自定义 HMAC 签名与防重放过滤器（`/api/open/**`）**，分离平台、租户、分销商三套登录态并支持风控冻结即时失效。
4. **中间件克制边界**：
   - 仅引入 **MySQL + Redis（Spring Data Redis + Redisson）**，Redis 用于多端会话、分润规则缓存与并发分布式锁。
   - 定时任务（Outbox 事件投递、`T+N` 售后期结算扫描、打款超时查单）采用 **Spring `@Scheduled` + ShedLock** 保证多实例不重跑。
   - **一期不引入 Kafka/RocketMQ 与 XXL-JOB**，待单机/多实例 Outbox 出现吞吐瓶颈后再平滑演进。
5. **前端双端技术栈（统一 TypeScript + pnpm + Pinia）**：
   - `frontend-admin`（PC 管理端）：**Vue 3 + Vite + TypeScript + Element Plus + Pinia + Vue Router + Axios**（2026-12-29 由负责人将 PC 管理端组件库统一切换为 Element Plus，沿用既有 Apple HIG 浅色主题基线，替代 Ant Design Vue 4）。
   - `frontend-mobile`（H5 + 微信小程序）：**uni-app（Vue 3 + Vite + TypeScript CLI 模式）+ Wot Design Uni + Pinia**。
6. **资金与工程底线**：
   - 金额存储统一使用 **`BIGINT`（单位：分）**，Java 领域层统一封装 `dms-common` 的 **`Money` 值对象**，严禁使用 `double`/`float`。
   - 业务主键采用雪花算法生成 **`BIGINT` 分布式 ID**。
   - 接口契约使用 **SpringDoc OpenAPI 3** 自动生成；核心测试采用 **JUnit 5 + Mockito + Testcontainers（MySQL）**。

## 备选方案

- **Spring Data JPA (Hibernate 6)**：多租户拦截与复杂财务对账 SQL 控制力不如 MyBatis-Plus，故不选。
- **Spring Security 6 + JWT**：多套账号体系配置样板多，且无状态 JWT 实现实时冻结踢人需额外维护黑名单，不如 Sa-Token 简洁。
- **一期即引入 RocketMQ/Kafka + XXL-JOB**：显著增加部署与运维负担，在模块化单体一期属于过度设计，故暂缓。
- **数据库金额使用 `DECIMAL(18, 2)`**：虽可用，但整数「分」存储配合 `Money` 值对象在分润拆分与尾差分配计算上更不易引入隐式精度错误。

## 影响

- **正向影响**：全栈技术生态成熟且边界克制（仅 MySQL + Redis 两个有状态基础设施）；多租户拦截、多端鉴权与资金精度从底座即建立硬约束。
- **代价**：需要在项目初始化时为 MyBatis-Plus 租户拦截器、ShedLock 锁表与 Sa-Token 多账号体系做好公共封装（放在 `dms-common` / `dms-tenant-iam`）；Testcontainers 集成测试需要本地/CI 具备 Docker 环境。

## 验证方式

- 后端多模块骨架 `mvn test` 通过，包含 Testcontainers MySQL 驱动的 Flyway 迁移验证、跨租户隔离测试与 `Money` 精度计算单元测试。
- 双端前端工程 `pnpm install && pnpm build` 在无 HBuilderX 环境下可通过 CLI 正常构建。
