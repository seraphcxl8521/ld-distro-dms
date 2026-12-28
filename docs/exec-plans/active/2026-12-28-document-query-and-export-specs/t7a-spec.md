你是阶段 3 拆细子任务 T7a 的执行智能体（分销商 ACTIVE 状态准入拦截与本地集成环境就绪）。

## 任务目标
先阅读 `docs/exec-plans/active/handoff-t7.md`（不重复调研）：
1. 在 `dms-app` 为分销商通道 `/api/distributor/v1/**`（登录/注册白名单除外）补充 `ACTIVE` 状态准入校验：当登录分销商在数据库中的状态不是 `ACTIVE`（例如 `FROZEN`、`TERMINATED`、`PENDING`、`REJECTED`）时，抛出 `BusinessException(ErrorCode.DISTRIBUTOR_NOT_ACTIVE)`（HTTP `403`）。
2. 保持完全零破坏：若改 `IamChannelInterceptor`，保留既有单参构造器（无 `DistributorStatusFacade` 时跳过），新增双参构造器（使用 `ObjectProvider<DistributorStatusFacade>` 或 `@Autowired` 注入），避免破坏任何已有单元测试。
3. 补充单元测试验证：分销商 `ACTIVE` 放行，非 `ACTIVE`（如 `FROZEN`/`TERMINATED`）抛出 `ErrorCode.DISTRIBUTOR_NOT_ACTIVE`（403）。
4. 检查本机 MySQL（3306）与 Redis（6379）及 `Makefile` 的 `verify-integration` 启动方式，确保当前分支最新 `V1__init_schema.sql` 能在本地 MySQL 正常迁移通过（如旧库 Flyway checksum 冲突，重置本地测试库即可）。
5. 运行 `JAVA_HOME=/opt/homebrew/opt/openjdk@21 PATH="/opt/homebrew/opt/openjdk@21/bin:$PATH" mvn -pl dms-app -am -Dtest=IamChannelInterceptorTest,SchemaGateTest,SourceArchitectureGuardTest -Dsurefire.failIfNoSpecifiedTests=false test` 全绿。
6. 使用中文 commit message 在当前主分支提交全部改动（不 push）。

## 允许修改的文件范围
- `dms-app/src/main/java/com/ld/dms/app/config/IamChannelInterceptor.java`（及同目录 `IamWebMvcConfig.java` 若需注入）
- `dms-app/src/test/java/com/ld/dms/app/config/**`

## 交付与汇报
完成后汇报：改动文件清单、本地 MySQL/Redis 与 `.env` 就绪状态（供 T7b 直接跑 `verify-integration`）、测试命令与通过数、commit hash。
Placement: this machine (local), the user named it.
