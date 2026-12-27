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
    (5001, 1, 4001, 0, 0, 0, 0, 0, 'NORMAL'),
    (5002, 1, 4002, 0, 0, 0, 0, 0, 'NORMAL');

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
