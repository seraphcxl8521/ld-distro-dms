-- ============================================================================
-- ld-distro-dms 最小演示种子数据
-- 物理隔离说明：本文件位于 db/demo/，严禁被 Flyway（db/migration/）自动执行；
-- 仅允许在本地/演示等非生产环境通过 make demo-up 或显式 sql.init 加载；
-- prod Profile 由 DemoSeedGuard 强制禁止加载本目录。
-- 所有手机号与密文均为演示占位值，不包含任何真实个人数据或密钥。
-- ============================================================================

-- 租户 1：演示租户
INSERT IGNORE INTO tnt_tenant (
    id, tenant_code, tenant_name, status, contact_name,
    contact_phone_encrypted, contact_phone_masked
) VALUES (
    1, 'DEMO_TENANT', '演示品牌租户', 'ACTIVE', '演示联系人',
    'demo-only-ciphertext-not-real', '138****0001'
);

-- 租户 1 业务配置：人工审核、售后期 7 天、最多 2 级分润
INSERT IGNORE INTO tnt_tenant_setting (
    id, tenant_id, auto_approve_distributor, self_purchase_commission,
    settlement_window_days, max_commission_depth, withdraw_min_amount,
    withdraw_fee_rate_bps, withdraw_auto_approve_limit
) VALUES (
    1001, 1, 0, 0, 7, 2, 1000, 0, 0
);

-- 租户 1 分润规则：演示用多级固定比例（万分比）
INSERT IGNORE INTO cms_rule (
    id, tenant_id, rule_name, version, strategy_type, rule_config_json,
    is_default, status
) VALUES (
    2001, 1, '演示多级分润规则', 1, 'MULTI_LEVEL_RATE',
    JSON_OBJECT('levels', JSON_ARRAY(JSON_OBJECT('depth', 1, 'rateBps', 500), JSON_OBJECT('depth', 2, 'rateBps', 200))),
    1, 'ACTIVE'
);

-- 租户 1 分销商等级：普通分销商 / 高级分销商
INSERT IGNORE INTO dst_tier (
    id, tenant_id, tier_code, tier_name, tier_level, upgrade_rule_json
) VALUES
    (3001, 1, 'NORMAL', '普通分销商', 1, JSON_OBJECT('minSettledSalesAmount', 0, 'minSettledOrderCount', 0, 'minDirectActiveCount', 0)),
    (3002, 1, 'SENIOR', '高级分销商', 2, JSON_OBJECT('minSettledSalesAmount', 1000000, 'minSettledOrderCount', 100, 'minDirectActiveCount', 10));

-- 租户 1 演示分销商（根节点 + 直推下级）
INSERT IGNORE INTO dst_distributor (
    id, tenant_id, distributor_no, invite_code, mobile_encrypted, mobile_hash,
    mobile_masked, nickname, parent_id, ancestor_path, depth, tier_id, tier_level, status
) VALUES
    (4001, 1, 'DST0001', 'DEMO0001', 'demo-only-ciphertext-not-real',
     '0000000000000000000000000000000000000000000000000000000000000001',
     '138****0001', '演示根分销商', 0, '/0/', 0, 3001, 1, 'ACTIVE'),
    (4002, 1, 'DST0002', 'DEMO0002', 'demo-only-ciphertext-not-real',
     '0000000000000000000000000000000000000000000000000000000000000002',
     '138****0002', '演示下级分销商', 4001, '/0/4001/', 1, 3001, 1, 'ACTIVE');

-- 租户 1 演示结算账户
INSERT IGNORE INTO stl_account (
    id, tenant_id, distributor_id, frozen_amount, withdrawable_amount,
    pending_withdraw_amount, arrears_amount, version, status
) VALUES
    (5001, 1, 4001, 460, 0, 500, 0, 0, 'NORMAL'),
    (5002, 1, 4002, 400, 2000, 3000, 0, 0, 'NORMAL');

-- 租户 1 演示渠道配置（密钥为演示占位密文，不包含真实密钥）
INSERT IGNORE INTO int_channel_config (
    id, tenant_id, channel_type, channel_code, app_key, secret_encrypted,
    status
) VALUES (
    6001, 1, 'MALL_WEBHOOK', 'DEMO_MALL', 'demo-app-key', 'demo-only-ciphertext-not-real', 'ACTIVE'
);

-- 演示平台超级管理员：仅限本地演示，严禁用于生产（生产由 PlatformBootstrapRunner 按环境变量引导创建）
INSERT IGNORE INTO tnt_user (
    id, tenant_id, account_type, username, password_hash, status, delete_token
) VALUES (
    10001, 0, 'PLATFORM', 'platform_admin',
    '$2a$10$NYTIeWzSKwT6SZW9cmA0oeOuf.Br9WFN.PqrWLH2xFYW.KF170LiO',
    'ACTIVE', 0
);

-- 租户 1 内置角色：权限码与 BuiltInRoleCode 默认权限保持一致
INSERT IGNORE INTO tnt_role (
    id, tenant_id, role_code, role_name, permission_codes_json, delete_token
) VALUES
    (1101, 1, 'TENANT_ADMIN', '租户管理员',
     JSON_ARRAY('tenant:setting:read', 'tenant:setting:write', 'iam:user:read', 'iam:user:write',
                'iam:role:read', 'iam:role:write', 'distributor:read', 'distributor:audit',
                'distributor:reparent', 'distributor:tier:write', 'distributor:status:write',
                'commission:rule:read', 'commission:rule:write', 'commission:record:read',
                'order:read', 'settlement:read', 'withdrawal:approve', 'payout:retry',
                'pii:decrypt', 'export:execute'), 0),
    (1102, 1, 'OPERATOR', '运营',
     JSON_ARRAY('tenant:setting:read', 'iam:user:read', 'iam:role:read', 'distributor:read',
                'distributor:audit', 'distributor:reparent', 'distributor:tier:write',
                'distributor:status:write', 'commission:rule:read', 'commission:rule:write',
                'commission:record:read', 'order:read', 'settlement:read'), 0),
    (1103, 1, 'FINANCE', '财务',
     JSON_ARRAY('tenant:setting:read', 'commission:rule:read', 'commission:record:read',
                'order:read', 'settlement:read', 'withdrawal:approve', 'payout:retry',
                'pii:decrypt', 'export:execute'), 0);

-- 演示租户 1 管理员账号：仅限本地演示，BCrypt 哈希不对应任何真实账号
INSERT IGNORE INTO tnt_user (
    id, tenant_id, account_type, username, password_hash, status, delete_token
) VALUES (
    10002, 1, 'TENANT', 'demo_admin',
    '$2a$10$NZDu/UjbwqJm3I1c2ruZaud88shY4oQVe6UjPMRJVeHu1nZf6.1hS',
    'ACTIVE', 0
);

-- 演示租户 1 管理员角色绑定
INSERT IGNORE INTO tnt_user_role (
    id, tenant_id, user_id, role_id
) VALUES (
    1201, 1, 10002, 1101
);

-- ============================================================================
-- 以下演示业务单据覆盖订单、逆向售后、分润、结算与集成日志，供列表/详情/导出与统计联调使用。
-- 所有金额单位为分、比例为万分比；时间固定为演示静态值，保证可重复幂等导入。
-- ============================================================================

-- 额外演示分销商（待审核状态），用于运营工作台待办卡片与审核链路演示
INSERT IGNORE INTO dst_distributor (
    id, tenant_id, distributor_no, invite_code, mobile_encrypted, mobile_hash,
    mobile_masked, nickname, parent_id, ancestor_path, depth, tier_id, tier_level, status
) VALUES
    (4003, 1, 'DST0003', 'DEMO0003', 'demo-only-ciphertext-not-real',
     '0000000000000000000000000000000000000000000000000000000000000003',
     '138****0003', '演示待审核分销商', 4001, '/0/4001/', 1, 3001, 1, 'PENDING');

-- 正向分销订单 1：已结算订单（UNIQUE: tenant_id + order_no；tenant_id + channel_code + external_order_no）
INSERT IGNORE INTO ord_distribution_order (
    id, tenant_id, order_no, external_order_no, channel_code, distributor_id, buyer_external_id,
    is_self_purchase, total_paid_amount, freight_amount, commissionable_amount, refunded_amount,
    order_status, settlement_hold, paid_at, shipped_at, received_at, expected_settle_at,
    settled_at, closed_at, created_at, updated_at
) VALUES (
    7001, 1, 'DMO20260001', 'EXT-DEMO-0001', 'DEMO_MALL', 4002, 'demo-buyer-0001',
    0, 100000, 0, 100000, 0,
    'SETTLED', 0, '2026-12-20 10:00:00', '2026-12-20 12:00:00', '2026-12-21 09:00:00',
    '2026-12-28 09:00:00', '2026-12-28 09:30:00', NULL,
    '2026-12-20 10:00:00', '2026-12-28 09:30:00'
);

-- 正向分销订单 2：已收货待结算（可被工作台“待结算/挂起分销订单”统计）
INSERT IGNORE INTO ord_distribution_order (
    id, tenant_id, order_no, external_order_no, channel_code, distributor_id, buyer_external_id,
    is_self_purchase, total_paid_amount, freight_amount, commissionable_amount, refunded_amount,
    order_status, settlement_hold, paid_at, shipped_at, received_at, expected_settle_at,
    settled_at, closed_at, created_at, updated_at
) VALUES (
    7002, 1, 'DMO20260002', 'EXT-DEMO-0002', 'DEMO_MALL', 4002, 'demo-buyer-0002',
    0, 8000, 0, 8000, 0,
    'RECEIVED', 0, '2026-12-22 11:00:00', '2026-12-22 15:00:00', '2026-12-23 10:00:00',
    '2026-12-30 10:00:00', NULL, NULL,
    '2026-12-22 11:00:00', '2026-12-23 10:00:00'
);

-- 正向分销订单 3：结算挂起订单（工作台待办统计演示）
INSERT IGNORE INTO ord_distribution_order (
    id, tenant_id, order_no, external_order_no, channel_code, distributor_id, buyer_external_id,
    is_self_purchase, total_paid_amount, freight_amount, commissionable_amount, refunded_amount,
    order_status, settlement_hold, paid_at, shipped_at, received_at, expected_settle_at,
    settled_at, closed_at, created_at, updated_at
) VALUES (
    7003, 1, 'DMO20260003', 'EXT-DEMO-0003', 'DEMO_MALL', 4001, 'demo-buyer-0003',
    0, 6000, 0, 6000, 0,
    'RECEIVED', 1, '2026-12-23 09:00:00', '2026-12-23 12:00:00', '2026-12-24 09:00:00',
    '2026-12-31 09:00:00', NULL, NULL,
    '2026-12-23 09:00:00', '2026-12-24 09:00:00'
);

-- 正向分销订单 4：已关闭（全额退款终态演示）
INSERT IGNORE INTO ord_distribution_order (
    id, tenant_id, order_no, external_order_no, channel_code, distributor_id, buyer_external_id,
    is_self_purchase, total_paid_amount, freight_amount, commissionable_amount, refunded_amount,
    order_status, settlement_hold, paid_at, shipped_at, received_at, expected_settle_at,
    settled_at, closed_at, created_at, updated_at
) VALUES (
    7004, 1, 'DMO20260004', 'EXT-DEMO-0004', 'DEMO_MALL', 4001, 'demo-buyer-0004',
    0, 20000, 0, 20000, 20000,
    'CLOSED', 0, '2026-12-18 14:00:00', NULL, NULL, NULL,
    NULL, '2026-12-19 14:00:00',
    '2026-12-18 14:00:00', '2026-12-19 14:00:00'
);

-- 订单行明细（订单 7001：2 行；订单 7002：1 行；订单 7003：1 行；订单 7004：1 行）
INSERT IGNORE INTO ord_order_item (
    id, tenant_id, order_id, external_item_id, external_sku_id, external_category_id,
    sku_name, quantity, paid_amount, commissionable_amount, refunded_quantity, refunded_amount,
    created_at, updated_at
) VALUES
    (7101, 1, 7001, 'EXT-ITEM-0001', 'SKU-DEMO-001', 'CAT-DEMO-001',
     '演示商品·轻量保温杯', 2, 60000, 60000, 0, 0,
     '2026-12-20 10:00:00', '2026-12-20 10:00:00'),
    (7102, 1, 7001, 'EXT-ITEM-0002', 'SKU-DEMO-002', 'CAT-DEMO-001',
     '演示商品·便携帆布包', 1, 40000, 40000, 0, 0,
     '2026-12-20 10:00:00', '2026-12-20 10:00:00'),
    (7103, 1, 7002, 'EXT-ITEM-0003', 'SKU-DEMO-003', 'CAT-DEMO-002',
     '演示商品·桌面收纳盒', 2, 8000, 8000, 0, 0,
     '2026-12-22 11:00:00', '2026-12-22 11:00:00'),
    (7104, 1, 7003, 'EXT-ITEM-0004', 'SKU-DEMO-004', 'CAT-DEMO-002',
     '演示商品·舒缓香薰', 1, 6000, 6000, 0, 0,
     '2026-12-23 09:00:00', '2026-12-23 09:00:00'),
    (7105, 1, 7004, 'EXT-ITEM-0005', 'SKU-DEMO-005', 'CAT-DEMO-003',
     '演示商品·旅行眼罩', 1, 20000, 20000, 1, 20000,
     '2026-12-18 14:00:00', '2026-12-19 14:00:00');

-- 归因快照（与订单 1:1）：链上包含直推分销商与上级根分销商
INSERT IGNORE INTO ord_attribution_snapshot (
    id, tenant_id, order_id, direct_distributor_id, self_purchase_enabled,
    rule_version, chain_json, created_at, updated_at
) VALUES
    (7201, 1, 7001, 4002, 0, 'v1',
     JSON_ARRAY(
         JSON_OBJECT('distributorId', 4002, 'level', 0, 'tierId', 3001, 'tierLevel', 1, 'status', 'ACTIVE'),
         JSON_OBJECT('distributorId', 4001, 'level', 1, 'tierId', 3001, 'tierLevel', 1, 'status', 'ACTIVE')
     ),
     '2026-12-20 10:00:00', '2026-12-20 10:00:00'),
    (7202, 1, 7002, 4002, 0, 'v1',
     JSON_ARRAY(
         JSON_OBJECT('distributorId', 4002, 'level', 0, 'tierId', 3001, 'tierLevel', 1, 'status', 'ACTIVE'),
         JSON_OBJECT('distributorId', 4001, 'level', 1, 'tierId', 3001, 'tierLevel', 1, 'status', 'ACTIVE')
     ),
     '2026-12-22 11:00:00', '2026-12-22 11:00:00'),
    (7203, 1, 7003, 4001, 0, 'v1',
     JSON_ARRAY(
         JSON_OBJECT('distributorId', 4001, 'level', 0, 'tierId', 3001, 'tierLevel', 1, 'status', 'ACTIVE')
     ),
     '2026-12-23 09:00:00', '2026-12-23 09:00:00'),
    (7204, 1, 7004, 4001, 0, 'v1',
     JSON_ARRAY(
         JSON_OBJECT('distributorId', 4001, 'level', 0, 'tierId', 3001, 'tierLevel', 1, 'status', 'ACTIVE')
     ),
     '2026-12-18 14:00:00', '2026-12-18 14:00:00');

-- 逆向订单：订单 7004 已全额退款关闭（逆向单状态 CLOSED，订单状态 CLOSED）
INSERT IGNORE INTO ord_reverse_order (
    id, tenant_id, reverse_no, external_reverse_no, order_id, reverse_type, status,
    refund_amount, has_item_detail, items_json, applied_at, refunded_at, closed_at,
    created_at, updated_at
) VALUES (
    7301, 1, 'REV20260001', 'EXT-REV-0001', 7004, 'RETURN_REFUND', 'CLOSED',
    20000, 1,
    JSON_ARRAY(JSON_OBJECT('orderItemId', 7105, 'refundAmount', 20000, 'refundQuantity', 1)),
    '2026-12-19 10:00:00', '2026-12-19 13:00:00', '2026-12-19 14:00:00',
    '2026-12-19 10:00:00', '2026-12-19 14:00:00'
);

-- 分润明细：
-- 1) 订单 7001 已结算直推/间推分润；ORDER 7001 已完成全额结算。
-- 2) 订单 7004 因全额退款而全额冲正（FULLY_REVERSED + reversed_at）。
INSERT IGNORE INTO cms_commission_record (
    id, tenant_id, order_id, order_item_id, beneficiary_distributor_id,
    commission_type, depth_level, commissionable_amount, rate_bps,
    commission_amount, reversed_amount, status, settled_at, reversed_at,
    created_at, updated_at
) VALUES
    (7401, 1, 7001, 7101, 4002, 'DIRECT', 1, 60000, 500, 3000, 0, 'SETTLED',
     '2026-12-28 09:30:00', NULL, '2026-12-20 10:00:00', '2026-12-28 09:30:00'),
    (7402, 1, 7001, 7101, 4001, 'INDIRECT', 2, 60000, 200, 1200, 0, 'SETTLED',
     '2026-12-28 09:30:00', NULL, '2026-12-20 10:00:00', '2026-12-28 09:30:00'),
    (7403, 1, 7001, 7102, 4002, 'DIRECT', 1, 40000, 500, 2000, 0, 'SETTLED',
     '2026-12-28 09:30:00', NULL, '2026-12-20 10:00:00', '2026-12-28 09:30:00'),
    (7404, 1, 7001, 7102, 4001, 'INDIRECT', 2, 40000, 200, 800, 0, 'SETTLED',
     '2026-12-28 09:30:00', NULL, '2026-12-20 10:00:00', '2026-12-28 09:30:00'),
    (7405, 1, 7004, 7105, 4001, 'DIRECT', 1, 20000, 500, 1000, 1000, 'FULLY_REVERSED',
     NULL, '2026-12-19 13:00:00', '2026-12-18 14:00:00', '2026-12-19 13:00:00'),
    (7406, 1, 7002, 7103, 4002, 'DIRECT', 1, 8000, 500, 400, 0, 'PENDING',
     NULL, NULL, '2026-12-22 11:00:00', '2026-12-22 11:00:00'),
    (7407, 1, 7002, 7103, 4001, 'INDIRECT', 2, 8000, 200, 160, 0, 'PENDING',
     NULL, NULL, '2026-12-22 11:00:00', '2026-12-22 11:00:00'),
    (7408, 1, 7003, 7104, 4001, 'DIRECT', 1, 6000, 500, 300, 0, 'PENDING',
     NULL, NULL, '2026-12-23 09:00:00', '2026-12-23 09:00:00');

-- 分润冲正流水：针对订单 7004 的全额冲正记录
INSERT IGNORE INTO cms_commission_reversal (
    id, tenant_id, reverse_order_id, order_id, order_item_id,
    commission_record_id, beneficiary_distributor_id, reversal_amount,
    source_status, created_at, updated_at
) VALUES (
    7501, 1, 7301, 7004, 7105, 7405, 4001, 1000, 'FROZEN',
    '2026-12-19 13:00:00', '2026-12-19 13:00:00'
);

-- 资金流水：按真实业务时间线逐笔记录，与 5001（460/0/500/0）和 5002（400/2000/3000/0）余额严格自洽
INSERT IGNORE INTO stl_ledger_entry (
    id, tenant_id, account_id, distributor_id, idempotency_key, biz_type, biz_no,
    bucket, delta_amount, balance_before, balance_after, created_at, updated_at
) VALUES
    (7601, 1, 5001, 4001, 'DEMO:COMM_FREEZE:7004:4001', 'COMM_FREEZE', 'DMO20260004',
     'FROZEN', 1000, 0, 1000, '2026-12-18 14:00:00', '2026-12-18 14:00:00'),
    (7602, 1, 5001, 4001, 'DEMO:REV_DEDUCT_FROZEN:7004:4001', 'REV_DEDUCT_FROZEN', 'REV20260001',
     'FROZEN', -1000, 1000, 0, '2026-12-19 13:00:00', '2026-12-19 13:00:00'),
    (7603, 1, 5001, 4001, 'DEMO:COMM_FREEZE:7001:4001', 'COMM_FREEZE', 'DMO20260001',
     'FROZEN', 2000, 0, 2000, '2026-12-20 10:00:00', '2026-12-20 10:00:00'),
    (7604, 1, 5001, 4001, 'DEMO:COMM_FREEZE:7002:4001', 'COMM_FREEZE', 'DMO20260002',
     'FROZEN', 160, 2000, 2160, '2026-12-22 11:00:00', '2026-12-22 11:00:00'),
    (7605, 1, 5001, 4001, 'DEMO:COMM_FREEZE:7003:4001', 'COMM_FREEZE', 'DMO20260003',
     'FROZEN', 300, 2160, 2460, '2026-12-23 09:00:00', '2026-12-23 09:00:00'),
    (7606, 1, 5001, 4001, 'DEMO:COMM_SETTLE:7001:4001:FROZEN', 'COMM_SETTLE', 'DMO20260001',
     'FROZEN', -2000, 2460, 460, '2026-12-28 09:30:00', '2026-12-28 09:30:00'),
    (7607, 1, 5001, 4001, 'DEMO:COMM_SETTLE:7001:4001:WITHDRAWABLE', 'COMM_SETTLE', 'DMO20260001',
     'WITHDRAWABLE', 2000, 0, 2000, '2026-12-28 09:30:00', '2026-12-28 09:30:00'),
    (7608, 1, 5001, 4001, 'DEMO:WITHDRAW_FREEZE:WD20260001:WITHDRAWABLE', 'WITHDRAW_FREEZE', 'WD20260001',
     'WITHDRAWABLE', -1500, 2000, 500, '2026-12-28 09:50:00', '2026-12-28 09:50:00'),
    (7609, 1, 5001, 4001, 'DEMO:WITHDRAW_FREEZE:WD20260001:PENDING', 'WITHDRAW_FREEZE', 'WD20260001',
     'PENDING_WITHDRAW', 1500, 0, 1500, '2026-12-28 09:50:00', '2026-12-28 09:50:00'),
    (7610, 1, 5001, 4001, 'DEMO:WITHDRAW_SUCCESS:WD20260001', 'WITHDRAW_SUCCESS', 'WD20260001',
     'PENDING_WITHDRAW', -1500, 1500, 0, '2026-12-28 10:05:00', '2026-12-28 10:05:00'),
    (7611, 1, 5001, 4001, 'DEMO:WITHDRAW_FREEZE:WD20260002:WITHDRAWABLE', 'WITHDRAW_FREEZE', 'WD20260002',
     'WITHDRAWABLE', -500, 500, 0, '2026-12-29 09:00:00', '2026-12-29 09:00:00'),
    (7612, 1, 5001, 4001, 'DEMO:WITHDRAW_FREEZE:WD20260002:PENDING', 'WITHDRAW_FREEZE', 'WD20260002',
     'PENDING_WITHDRAW', 500, 0, 500, '2026-12-29 09:00:00', '2026-12-29 09:00:00'),
    (7613, 1, 5002, 4002, 'DEMO:COMM_FREEZE:7001:4002', 'COMM_FREEZE', 'DMO20260001',
     'FROZEN', 5000, 0, 5000, '2026-12-20 10:00:00', '2026-12-20 10:00:00'),
    (7614, 1, 5002, 4002, 'DEMO:COMM_FREEZE:7002:4002', 'COMM_FREEZE', 'DMO20260002',
     'FROZEN', 400, 5000, 5400, '2026-12-22 11:00:00', '2026-12-22 11:00:00'),
    (7615, 1, 5002, 4002, 'DEMO:COMM_SETTLE:7001:4002:FROZEN', 'COMM_SETTLE', 'DMO20260001',
     'FROZEN', -5000, 5400, 400, '2026-12-28 09:30:00', '2026-12-28 09:30:00'),
    (7616, 1, 5002, 4002, 'DEMO:COMM_SETTLE:7001:4002:WITHDRAWABLE', 'COMM_SETTLE', 'DMO20260001',
     'WITHDRAWABLE', 5000, 0, 5000, '2026-12-28 09:30:00', '2026-12-28 09:30:00'),
    (7617, 1, 5002, 4002, 'DEMO:WITHDRAW_FREEZE:WD20260003:WITHDRAWABLE', 'WITHDRAW_FREEZE', 'WD20260003',
     'WITHDRAWABLE', -3000, 5000, 2000, '2026-12-28 10:40:00', '2026-12-28 10:40:00'),
    (7618, 1, 5002, 4002, 'DEMO:WITHDRAW_FREEZE:WD20260003:PENDING', 'WITHDRAW_FREEZE', 'WD20260003',
     'PENDING_WITHDRAW', 3000, 0, 3000, '2026-12-28 10:40:00', '2026-12-28 10:40:00');

-- 提现申请：状态覆盖 待审核 / 已通过打款成功 / 打款失败（供审批、明细与导出演示）
-- 收款密文为演示占位，不可解密，仅用于列表展示脱敏值与状态流转演示。
INSERT IGNORE INTO stl_withdrawal_request (
    id, tenant_id, withdraw_no, distributor_id, account_id, apply_amount, fee_amount,
    actual_amount, payout_channel, payee_info_encrypted, payee_info_masked,
    status, reviewer_id, reviewed_at, paid_at, terminated_at,
    reject_or_terminate_reason, created_at, updated_at
) VALUES
    (7701, 1, 'WD20260001', 4001, 5001, 1500, 0, 1500, 'ALIPAY',
     'demo-only-ciphertext-not-real', 'demo***@example.com',
     'PAID', 10002, '2026-12-28 10:00:00', '2026-12-28 10:05:00', NULL,
     NULL, '2026-12-28 09:50:00', '2026-12-28 10:05:00'),
    (7702, 1, 'WD20260002', 4001, 5001, 500, 0, 500, 'WECHAT',
     'demo-only-ciphertext-not-real', 'wx_demo***payee',
     'PENDING_REVIEW', NULL, NULL, NULL, NULL,
     NULL, '2026-12-29 09:00:00', '2026-12-29 09:00:00'),
    (7703, 1, 'WD20260003', 4002, 5002, 3000, 0, 3000, 'BANK',
     'demo-only-ciphertext-not-real', 'demo***卡号 6222',
     'PAY_FAILED', 10002, '2026-12-28 11:00:00', NULL, NULL,
     NULL, '2026-12-28 10:40:00', '2026-12-28 11:02:00');

-- 打款执行单：覆盖 成功(PAID) / 失败(PAY_FAILED，待重试) 状态
INSERT IGNORE INTO stl_payout_order (
    id, tenant_id, payout_no, withdrawal_id, attempt_no, payout_channel, amount,
    channel_trade_no, status, fail_code, fail_message, next_query_at, paid_at, failed_at,
    created_at, updated_at
) VALUES
    (7801, 1, 'PO20260001', 7701, 1, 'ALIPAY', 1500,
     'ALI-DEMO-20260001', 'PAID', NULL, NULL, NULL,
     '2026-12-28 10:05:00', NULL, '2026-12-28 10:01:00', '2026-12-28 10:05:00'),
    (7802, 1, 'PO20260002', 7703, 1, 'BANK', 3000,
     NULL, 'PAY_FAILED', 'BANK_TIMEOUT', '演示打款通道超时，可重试',
     '2026-12-28 11:05:00', NULL, '2026-12-28 11:02:00',
     '2026-12-28 11:00:00', '2026-12-28 11:02:00');

-- 外部回调日志：覆盖 PROCESSED / FAILED，供回调日志列表与详情抽屉演示
INSERT IGNORE INTO int_callback_log (
    id, tenant_id, channel_code, event_id, event_type, payload_json,
    process_status, error_message, created_at, updated_at
) VALUES
    (7901, 1, 'DEMO_MALL', 'evt-demo-0001', 'ORDER_PAID',
     JSON_OBJECT('orderNo', 'DMO20260001', 'externalOrderNo', 'EXT-DEMO-0001', 'amount', 10000),
     'PROCESSED', NULL, '2026-12-20 10:00:00', '2026-12-20 10:00:00'),
    (7902, 1, 'DEMO_MALL', 'evt-demo-0002', 'ORDER_PAID',
     JSON_OBJECT('orderNo', 'DMO20260005', 'externalOrderNo', 'EXT-DEMO-0005', 'amount', 5000),
     'FAILED', '演示回调失败：签名校验未通过', '2026-12-21 10:00:00', '2026-12-21 10:00:00');
