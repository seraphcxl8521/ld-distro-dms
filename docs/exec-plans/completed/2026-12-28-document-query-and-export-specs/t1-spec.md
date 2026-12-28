你是阶段 1 子任务 T1 的执行智能体（Schema 补齐与快照生成）。

## 任务目标
按照 `docs/design-docs/013-document-query-time-fields-and-controlled-export.md` 第 2 节与 GitHub Issue #9，补齐核心业务单据表的业务时间字段及配套索引，同步更新演示种子与自动生成 `docs/generated/db-schema.md`。

## 允许修改的文件范围（严禁修改范围外的 Java 业务代码）
- `dms-app/src/main/resources/db/migration/V1__init_schema.sql`
- `dms-app/src/main/resources/db/demo/demo_seed.sql`（若涉及新增非空列 `paid_at` / `applied_at` 的 INSERT 语句）
- `docs/generated/db-schema.md`（必须由 `make generate-db-schema` 自动生成，禁止手改）
- `dms-app/src/test/java/...` 中仅与 Schema 门禁相关的测试（仅当现有测试硬编码了列数/SHA-256 需要同步时）

## 具体变更要求
1. 在 `V1__init_schema.sql` 中补齐以下 `DATETIME(3)` 业务时间列：
   - `ord_distribution_order`：新增 `paid_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '支付时间'`、`shipped_at DATETIME(3) NULL COMMENT '发货时间'`、`closed_at DATETIME(3) NULL COMMENT '关闭时间'`（放在 `received_at` 之前或时间列区域，保持风格一致）；补充租户维度时间索引（如 `idx_tenant_paid_at (tenant_id, paid_at)`、`idx_tenant_settled_at (tenant_id, settled_at)`）。
   - `ord_reverse_order`：新增 `applied_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '售后申请时间'`、`closed_at DATETIME(3) NULL COMMENT '关闭时间'`；补充索引 `idx_tenant_applied_at (tenant_id, applied_at)`、`idx_tenant_refunded_at (tenant_id, refunded_at)`。
   - `cms_commission_record`：新增 `reversed_at DATETIME(3) NULL COMMENT '全额冲正时间'`；补充索引 `idx_tenant_settled_at (tenant_id, settled_at)`、`idx_tenant_created_at (tenant_id, created_at)`。
   - `stl_withdrawal_request`：新增 `paid_at DATETIME(3) NULL COMMENT '打款成功时间'`、`terminated_at DATETIME(3) NULL COMMENT '终止时间'`；补充索引 `idx_tenant_reviewed_at (tenant_id, reviewed_at)`、`idx_tenant_paid_at (tenant_id, paid_at)`、`idx_tenant_created_at (tenant_id, created_at)`。
   - `stl_payout_order`：新增 `failed_at DATETIME(3) NULL COMMENT '打款失败时间'`；补充索引 `idx_tenant_created_at (tenant_id, created_at)`、`idx_tenant_paid_at (tenant_id, paid_at)`。
   - 注：保留所有物理约束（0 物理外键、0 自增主键、InnoDB / utf8mb4 / utf8mb4_0900_ai_ci）。
2. 检查并适配 `dms-app/src/main/resources/db/demo/demo_seed.sql`（若显式列举列或需给演示数据补充合理时间值）。
3. 运行 `make generate-db-schema` 更新 `docs/generated/db-schema.md`。
4. 运行 Schema 门禁单元测试验证无漂移（如 `mvn -pl dms-app -Dtest=*Schema* test` 或同类门禁测试）。
5. 使用中文 commit message 在当前子分支提交全部改动（不 push）。

## 交付与汇报
完成后汇报：改动文件清单、新生成的迁移脚本 SHA-256、执行的验证命令与通过结果、commit hash。
Placement: this machine (local), the user named it.
