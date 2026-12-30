-- ============================================================================
-- ld-distro-dms 初始化数据库结构（V1 压平基线）
-- 依据：docs/design-docs/005-database-schema-design.md 与 009-distributor-hierarchy-auth-and-upgrade.md（共 31 张核心表）
-- 约束：MySQL 8.0 / InnoDB / utf8mb4_0900_ai_ci；0 物理外键；0 自增主键；
--       金额统一 BIGINT（单位：分）；全表中文注释；软删表统一 deleted_at + delete_token。
--       未上线前仅维护本文件；上线后严禁修改，一律追加 V2+ 迁移。
-- ============================================================================

-- ----------------------------------------------------------------------------
-- 3.1 dms-common（基础设施，4 张）
-- ----------------------------------------------------------------------------

CREATE TABLE cmn_outbox_event (
    id BIGINT NOT NULL COMMENT '主键 ID（雪花算法生成）',
    tenant_id BIGINT NOT NULL COMMENT '租户 ID',
    aggregate_type VARCHAR(64) NOT NULL COMMENT '聚合类型（如 ORDER、COMMISSION、SETTLEMENT）',
    aggregate_id BIGINT NOT NULL COMMENT '聚合根 ID',
    event_type VARCHAR(128) NOT NULL COMMENT '事件类型（如 ORDER_PAID、COMMISSION_SETTLED）',
    payload_json JSON NOT NULL COMMENT '事件负载 JSON（须包含 tenant_id 以便消费者恢复上下文）',
    status VARCHAR(16) NOT NULL DEFAULT 'NEW' COMMENT '投递状态：NEW=待投递，SENT=已投递，FAILED=投递失败',
    retry_count INT NOT NULL DEFAULT 0 COMMENT '已重试次数',
    next_retry_at DATETIME(3) NULL COMMENT '下次重试时间',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    extra_json JSON NULL COMMENT '预留扩展字段 JSON',
    PRIMARY KEY (id),
    KEY idx_status_retry (status, next_retry_at),
    KEY idx_tenant_agg (tenant_id, aggregate_type, aggregate_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='本地事务事件表（Outbox，只追加不可删除）';

CREATE TABLE cmn_event_consume_log (
    id BIGINT NOT NULL COMMENT '主键 ID（雪花算法生成）',
    tenant_id BIGINT NOT NULL COMMENT '租户 ID',
    consumer_group VARCHAR(64) NOT NULL COMMENT '消费者分组标识',
    event_key VARCHAR(128) NOT NULL COMMENT '幂等事件键（如 DST_UPGRADE:orderId）',
    consumed_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '首次消费时间',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    extra_json JSON NULL COMMENT '预留扩展字段 JSON',
    PRIMARY KEY (id),
    UNIQUE KEY uk_tenant_consumer_event (tenant_id, consumer_group, event_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='通用事件消费幂等表（按租户、消费者分组与事件键唯一去重，只追加不可删除）';

CREATE TABLE cmn_audit_log (
    id BIGINT NOT NULL COMMENT '主键 ID（雪花算法生成）',
    tenant_id BIGINT NULL COMMENT '租户 ID（平台或开放接口级操作可为空）',
    channel VARCHAR(16) NOT NULL COMMENT '通道：platform/tenant/distributor/open',
    operator_id BIGINT NULL COMMENT '操作人 ID',
    action VARCHAR(64) NOT NULL COMMENT '操作动作编码',
    target_type VARCHAR(64) NOT NULL COMMENT '操作对象类型',
    target_id VARCHAR(128) NULL COMMENT '操作对象 ID',
    result VARCHAR(16) NOT NULL COMMENT '操作结果：SUCCESS/FAIL',
    client_ip VARCHAR(64) NULL COMMENT '客户端 IP',
    detail VARCHAR(1024) NULL COMMENT '操作详情（严禁包含明文 PII、密码、Token 或密钥）',
    trace_id VARCHAR(64) NULL COMMENT '链路追踪 ID',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    extra_json JSON NULL COMMENT '预留扩展字段 JSON',
    PRIMARY KEY (id),
    KEY idx_tenant_created (tenant_id, created_at),
    KEY idx_tenant_operator (tenant_id, operator_id, created_at),
    KEY idx_tenant_action (tenant_id, action, created_at),
    KEY idx_created (created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户操作审计日志表（只追加不可删除）';

CREATE TABLE shedlock (
    name VARCHAR(64) NOT NULL COMMENT '定时任务锁名称',
    lock_until TIMESTAMP(3) NOT NULL COMMENT '锁定截止时间',
    locked_at TIMESTAMP(3) NOT NULL COMMENT '加锁时间',
    locked_by VARCHAR(255) NOT NULL COMMENT '加锁实例标识',
    PRIMARY KEY (name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='ShedLock 分布式定时任务锁表（第三方框架表，豁免时间戳与扩展列约束）';

-- ----------------------------------------------------------------------------
-- 3.2 dms-tenant-iam（租户与权限，5 张）
-- ----------------------------------------------------------------------------

CREATE TABLE tnt_tenant (
    id BIGINT NOT NULL COMMENT '主键 ID（雪花算法生成）',
    tenant_code VARCHAR(64) NOT NULL COMMENT '租户编码（平台内唯一）',
    tenant_name VARCHAR(128) NOT NULL COMMENT '租户名称',
    logo_url MEDIUMTEXT NULL COMMENT '租户标志图（站内路径、外链或 data:image Base64）',
    theme_color VARCHAR(16) NULL COMMENT '租户主题色（#RRGGBB，空表示使用默认主题色）',
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' COMMENT '租户状态：ACTIVE=启用，SUSPENDED=停用',
    contact_name VARCHAR(64) NULL COMMENT '联系人姓名',
    contact_phone_encrypted VARCHAR(512) NULL COMMENT '联系人手机号（AES-GCM 密文）',
    contact_phone_masked VARCHAR(32) NULL COMMENT '联系人手机号（脱敏展示，如 138****1234）',
    deleted_at DATETIME(3) NULL COMMENT '软删除时间（NULL 表示未删除）',
    delete_token BIGINT NOT NULL DEFAULT 0 COMMENT '软删除令牌（未删为 0，软删时置为该行 ID）',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    extra_json JSON NULL COMMENT '预留扩展字段 JSON',
    PRIMARY KEY (id),
    UNIQUE KEY uk_tenant_code (tenant_code, delete_token)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='平台租户主表（平台元表，无 tenant_id，支持软删除）';

CREATE TABLE tnt_tenant_setting (
    id BIGINT NOT NULL COMMENT '主键 ID（雪花算法生成）',
    tenant_id BIGINT NOT NULL COMMENT '租户 ID',
    auto_approve_distributor TINYINT(1) NOT NULL DEFAULT 0 COMMENT '分销商入驻是否自动通过：0=人工审核，1=自动通过',
    self_purchase_commission TINYINT(1) NOT NULL DEFAULT 0 COMMENT '自购是否参与分润：0=否，1=是',
    settlement_window_days INT NOT NULL DEFAULT 7 COMMENT '售后期天数（确认收货后 T+N 天结算，范围 1-90，默认 7）',
    max_commission_depth TINYINT NOT NULL DEFAULT 2 COMMENT '最大分佣层级深度（默认 2 级）',
    withdraw_min_amount BIGINT NOT NULL DEFAULT 0 COMMENT '最低提现金额（单位：分）',
    withdraw_fee_rate_bps INT NOT NULL DEFAULT 0 COMMENT '提现手续费率（单位：万分比，默认 0）',
    withdraw_auto_approve_limit BIGINT NOT NULL DEFAULT 0 COMMENT '提现自动审批上限（单位：分，默认 0 表示关闭）',
    deleted_at DATETIME(3) NULL COMMENT '软删除时间（NULL 表示未删除）',
    delete_token BIGINT NOT NULL DEFAULT 0 COMMENT '软删除令牌（未删为 0，软删时置为该行 ID）',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    extra_json JSON NULL COMMENT '预留扩展字段 JSON',
    PRIMARY KEY (id),
    UNIQUE KEY uk_tenant (tenant_id, delete_token)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='租户业务规则总配置表（与租户 1:1，支持软删除）';

CREATE TABLE tnt_user (
    id BIGINT NOT NULL COMMENT '主键 ID（雪花算法生成）',
    tenant_id BIGINT NOT NULL DEFAULT 0 COMMENT '租户 ID（0 表示平台超级管理员）',
    account_type VARCHAR(16) NOT NULL COMMENT '账号类型：PLATFORM=平台超管，TENANT=租户运营账号',
    username VARCHAR(64) NOT NULL COMMENT '登录用户名',
    password_hash VARCHAR(255) NOT NULL COMMENT '密码哈希（严禁明文存储）',
    mobile_encrypted VARCHAR(512) NULL COMMENT '手机号（AES-GCM 密文）',
    mobile_hash CHAR(64) NULL COMMENT '手机号盲索引（带盐 HMAC-SHA256）',
    mobile_masked VARCHAR(32) NULL COMMENT '手机号（脱敏展示，如 138****1234）',
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' COMMENT '账号状态：ACTIVE=启用，DISABLED=禁用',
    token_version INT NOT NULL DEFAULT 1 COMMENT '令牌版本号（改密、停用或踢下线时自增，用于外部 Agent JWT 秒级失效）',
    deleted_at DATETIME(3) NULL COMMENT '软删除时间（NULL 表示未删除）',
    delete_token BIGINT NOT NULL DEFAULT 0 COMMENT '软删除令牌（未删为 0，软删时置为该行 ID）',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    extra_json JSON NULL COMMENT '预留扩展字段 JSON',
    PRIMARY KEY (id),
    UNIQUE KEY uk_tenant_username (tenant_id, username, delete_token),
    KEY idx_tenant_mobile_hash (tenant_id, mobile_hash)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='平台超管与租户运营账号表（支持软删除）';

CREATE TABLE tnt_role (
    id BIGINT NOT NULL COMMENT '主键 ID（雪花算法生成）',
    tenant_id BIGINT NOT NULL COMMENT '租户 ID',
    role_code VARCHAR(64) NOT NULL COMMENT '角色编码',
    role_name VARCHAR(64) NOT NULL COMMENT '角色名称',
    permission_codes_json JSON NULL COMMENT '权限编码列表 JSON',
    deleted_at DATETIME(3) NULL COMMENT '软删除时间（NULL 表示未删除）',
    delete_token BIGINT NOT NULL DEFAULT 0 COMMENT '软删除令牌（未删为 0，软删时置为该行 ID）',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    extra_json JSON NULL COMMENT '预留扩展字段 JSON',
    PRIMARY KEY (id),
    UNIQUE KEY uk_tenant_role (tenant_id, role_code, delete_token)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='RBAC 角色表（支持软删除）';

CREATE TABLE tnt_user_role (
    id BIGINT NOT NULL COMMENT '主键 ID（雪花算法生成）',
    tenant_id BIGINT NOT NULL COMMENT '租户 ID',
    user_id BIGINT NOT NULL COMMENT '账号 ID',
    role_id BIGINT NOT NULL COMMENT '角色 ID',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    extra_json JSON NULL COMMENT '预留扩展字段 JSON',
    PRIMARY KEY (id),
    UNIQUE KEY uk_tenant_user_role (tenant_id, user_id, role_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='账号与角色关联表（不可变关联记录）';

-- ----------------------------------------------------------------------------
-- 3.3 dms-distributor（分销商网络，4 张）
-- ----------------------------------------------------------------------------

CREATE TABLE dst_tier (
    id BIGINT NOT NULL COMMENT '主键 ID（雪花算法生成）',
    tenant_id BIGINT NOT NULL COMMENT '租户 ID',
    tier_code VARCHAR(64) NOT NULL COMMENT '等级编码',
    tier_name VARCHAR(64) NOT NULL COMMENT '等级名称',
    tier_level INT NOT NULL COMMENT '等级数值（越大等级越高）',
    upgrade_rule_json JSON NULL COMMENT '晋升规则 JSON（累计结算业绩、有效单数、直推人数等阈值）',
    deleted_at DATETIME(3) NULL COMMENT '软删除时间（NULL 表示未删除）',
    delete_token BIGINT NOT NULL DEFAULT 0 COMMENT '软删除令牌（未删为 0，软删时置为该行 ID）',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    extra_json JSON NULL COMMENT '预留扩展字段 JSON',
    PRIMARY KEY (id),
    UNIQUE KEY uk_tenant_tier_level (tenant_id, tier_level, delete_token),
    UNIQUE KEY uk_tenant_tier_code (tenant_id, tier_code, delete_token)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='分销商等级与晋升规则表（支持软删除）';

CREATE TABLE dst_distributor (
    id BIGINT NOT NULL COMMENT '主键 ID（雪花算法生成）',
    tenant_id BIGINT NOT NULL COMMENT '租户 ID',
    distributor_no VARCHAR(64) NOT NULL COMMENT '分销商编号',
    invite_code VARCHAR(32) NOT NULL COMMENT '推广邀请码',
    mobile_encrypted VARCHAR(512) NULL COMMENT '手机号（AES-GCM 密文）',
    mobile_hash CHAR(64) NULL COMMENT '手机号盲索引（带盐 HMAC-SHA256）',
    mobile_masked VARCHAR(32) NULL COMMENT '手机号（脱敏展示，如 138****1234）',
    password_hash VARCHAR(128) NULL COMMENT '登录密码哈希（BCrypt，可为空以兼容后续微信/外部导入）',
    wx_openid VARCHAR(128) NULL COMMENT '微信 OpenID',
    nickname VARCHAR(64) NULL COMMENT '昵称',
    parent_id BIGINT NOT NULL DEFAULT 0 COMMENT '上级分销商 ID（0 表示根节点）',
    ancestor_path VARCHAR(1024) NOT NULL DEFAULT '/0/' COMMENT '物化路径（如 /0/101/205/）',
    depth INT NOT NULL DEFAULT 0 COMMENT '层级深度（根节点为 0）',
    tier_id BIGINT NULL COMMENT '当前等级 ID',
    tier_level INT NOT NULL DEFAULT 0 COMMENT '当前等级数值',
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT '分销商状态：PENDING=待审核，ACTIVE=正常，REJECTED=已拒绝，FROZEN=已冻结，TERMINATED=已清退',
    settled_sales_amount BIGINT NOT NULL DEFAULT 0 COMMENT '累计结算业绩（单位：分）',
    settled_order_count INT NOT NULL DEFAULT 0 COMMENT '累计有效结算订单数',
    direct_active_count INT NOT NULL DEFAULT 0 COMMENT '直推有效分销商数',
    deleted_at DATETIME(3) NULL COMMENT '软删除时间（NULL 表示未删除）',
    delete_token BIGINT NOT NULL DEFAULT 0 COMMENT '软删除令牌（未删为 0，软删时置为该行 ID）',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    extra_json JSON NULL COMMENT '预留扩展字段 JSON',
    PRIMARY KEY (id),
    UNIQUE KEY uk_tenant_distributor_no (tenant_id, distributor_no, delete_token),
    UNIQUE KEY uk_tenant_invite (tenant_id, invite_code, delete_token),
    UNIQUE KEY uk_tenant_mobile_hash (tenant_id, mobile_hash, delete_token),
    KEY idx_tenant_parent (tenant_id, parent_id),
    KEY idx_tenant_path (tenant_id, ancestor_path(255))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='分销商主表与物化路径层级树（支持软删除）';

CREATE TABLE dst_reparent_log (
    id BIGINT NOT NULL COMMENT '主键 ID（雪花算法生成）',
    tenant_id BIGINT NOT NULL COMMENT '租户 ID',
    distributor_id BIGINT NOT NULL COMMENT '被移线分销商 ID',
    old_parent_id BIGINT NOT NULL COMMENT '原上级分销商 ID',
    new_parent_id BIGINT NOT NULL COMMENT '新上级分销商 ID',
    old_ancestor_path VARCHAR(1024) NOT NULL COMMENT '原物化路径',
    new_ancestor_path VARCHAR(1024) NOT NULL COMMENT '新物化路径',
    affected_subtree_count INT NOT NULL DEFAULT 0 COMMENT '受影响子树节点数',
    reason VARCHAR(512) NULL COMMENT '移线原因',
    operator_id BIGINT NOT NULL COMMENT '操作人 ID',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    extra_json JSON NULL COMMENT '预留扩展字段 JSON',
    PRIMARY KEY (id),
    KEY idx_tenant_dist (tenant_id, distributor_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='分销商移线审计日志表（只追加，不可删除）';

CREATE TABLE dst_tier_change_log (
    id BIGINT NOT NULL COMMENT '主键 ID（雪花算法生成）',
    tenant_id BIGINT NOT NULL COMMENT '租户 ID',
    distributor_id BIGINT NOT NULL COMMENT '分销商 ID',
    old_tier_id BIGINT NULL COMMENT '原等级 ID',
    new_tier_id BIGINT NOT NULL COMMENT '新等级 ID',
    change_type VARCHAR(32) NOT NULL COMMENT '变更类型：AUTO_UPGRADE=自动晋升，MANUAL_ADJUST=人工调级',
    trigger_order_id BIGINT NULL COMMENT '触发晋升的订单 ID',
    reason VARCHAR(512) NULL COMMENT '变更原因',
    operator_id BIGINT NULL COMMENT '操作人 ID（自动晋升为空）',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    extra_json JSON NULL COMMENT '预留扩展字段 JSON',
    PRIMARY KEY (id),
    KEY idx_tenant_dist (tenant_id, distributor_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='分销商晋升与人工调级日志表（只追加，不可删除）';

-- ----------------------------------------------------------------------------
-- 3.4 dms-order（正逆向分销订单，4 张）
-- ----------------------------------------------------------------------------

CREATE TABLE ord_distribution_order (
    id BIGINT NOT NULL COMMENT '主键 ID（雪花算法生成）',
    tenant_id BIGINT NOT NULL COMMENT '租户 ID',
    order_no VARCHAR(64) NOT NULL COMMENT '系统分销订单号',
    external_order_no VARCHAR(128) NOT NULL COMMENT '外部商城订单号',
    channel_code VARCHAR(64) NOT NULL COMMENT '来源渠道编码',
    distributor_id BIGINT NOT NULL COMMENT '归因直推分销商 ID',
    buyer_external_id VARCHAR(128) NULL COMMENT '外部买家标识',
    is_self_purchase TINYINT(1) NOT NULL DEFAULT 0 COMMENT '是否自购：0=否，1=是',
    total_paid_amount BIGINT NOT NULL DEFAULT 0 COMMENT '订单实付总额（单位：分）',
    freight_amount BIGINT NOT NULL DEFAULT 0 COMMENT '运费金额（单位：分，不参与分润）',
    commissionable_amount BIGINT NOT NULL DEFAULT 0 COMMENT '可参与分润金额（不含运费，单位：分）',
    refunded_amount BIGINT NOT NULL DEFAULT 0 COMMENT '累计已退金额（单位：分）',
    order_status VARCHAR(16) NOT NULL DEFAULT 'PAID' COMMENT '订单状态：PAID=已支付，SHIPPED=已发货，RECEIVED=已收货，SETTLED=已结算，CLOSED=已关闭',
    settlement_hold TINYINT(1) NOT NULL DEFAULT 0 COMMENT '结算挂起标识：0=正常，1=挂起',
    paid_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '支付时间',
    shipped_at DATETIME(3) NULL COMMENT '发货时间',
    received_at DATETIME(3) NULL COMMENT '确认收货时间',
    expected_settle_at DATETIME(3) NULL COMMENT '预计可结算时间（received_at + T+N 天）',
    settled_at DATETIME(3) NULL COMMENT '实际结算时间',
    closed_at DATETIME(3) NULL COMMENT '关闭时间',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    extra_json JSON NULL COMMENT '预留扩展字段 JSON',
    PRIMARY KEY (id),
    UNIQUE KEY uk_tenant_ext_order (tenant_id, channel_code, external_order_no),
    UNIQUE KEY uk_tenant_order_no (tenant_id, order_no),
    KEY idx_tenant_dist_time (tenant_id, distributor_id, created_at),
    KEY idx_tenant_paid_at (tenant_id, paid_at),
    KEY idx_tenant_settled_at (tenant_id, settled_at),
    KEY idx_settle_scan (order_status, settlement_hold, expected_settle_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='正向分销订单主表（不可变单据，不设软删除）';

CREATE TABLE ord_order_item (
    id BIGINT NOT NULL COMMENT '主键 ID（雪花算法生成）',
    tenant_id BIGINT NOT NULL COMMENT '租户 ID',
    order_id BIGINT NOT NULL COMMENT '正向分销订单 ID',
    external_item_id VARCHAR(128) NOT NULL COMMENT '外部订单行 ID',
    external_sku_id VARCHAR(128) NOT NULL COMMENT '外部 SKU ID',
    external_category_id VARCHAR(128) NULL COMMENT '外部类目 ID',
    sku_name VARCHAR(255) NOT NULL COMMENT 'SKU 名称',
    quantity INT NOT NULL DEFAULT 0 COMMENT '购买数量',
    paid_amount BIGINT NOT NULL DEFAULT 0 COMMENT '订单行实付金额（扣除优惠，不含运费，单位：分）',
    commissionable_amount BIGINT NOT NULL DEFAULT 0 COMMENT '订单行分润基数（单位：分）',
    refunded_quantity INT NOT NULL DEFAULT 0 COMMENT '累计已退数量',
    refunded_amount BIGINT NOT NULL DEFAULT 0 COMMENT '累计已退金额（单位：分）',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    extra_json JSON NULL COMMENT '预留扩展字段 JSON',
    PRIMARY KEY (id),
    UNIQUE KEY uk_tenant_order_ext_item (tenant_id, order_id, external_item_id),
    KEY idx_tenant_order (tenant_id, order_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='分销订单行 SKU 明细表（不可变单据，不设软删除）';

CREATE TABLE ord_attribution_snapshot (
    id BIGINT NOT NULL COMMENT '主键 ID（雪花算法生成）',
    tenant_id BIGINT NOT NULL COMMENT '租户 ID',
    order_id BIGINT NOT NULL COMMENT '正向分销订单 ID',
    direct_distributor_id BIGINT NOT NULL COMMENT '直推分销商 ID',
    self_purchase_enabled TINYINT(1) NOT NULL DEFAULT 0 COMMENT '下单时租户自购分润开关：0=关闭，1=开启',
    rule_version VARCHAR(64) NULL COMMENT '下单时使用的分润规则版本',
    chain_json JSON NOT NULL COMMENT '有序上级链快照 JSON：[{distributorId, level, tierId, tierLevel}]',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    extra_json JSON NULL COMMENT '预留扩展字段 JSON',
    PRIMARY KEY (id),
    UNIQUE KEY uk_tenant_order (tenant_id, order_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='下单时刻归因快照表（与订单 1:1，不可变，不设软删除）';

CREATE TABLE ord_reverse_order (
    id BIGINT NOT NULL COMMENT '主键 ID（雪花算法生成）',
    tenant_id BIGINT NOT NULL COMMENT '租户 ID',
    reverse_no VARCHAR(64) NOT NULL COMMENT '系统逆向单号',
    external_reverse_no VARCHAR(128) NOT NULL COMMENT '外部售后单号',
    order_id BIGINT NOT NULL COMMENT '关联正向分销订单 ID',
    reverse_type VARCHAR(32) NOT NULL COMMENT '逆向类型：REFUND_ONLY=仅退款，RETURN_REFUND=退货退款',
    status VARCHAR(16) NOT NULL DEFAULT 'PROCESSING' COMMENT '逆向状态：PROCESSING=处理中，REFUNDED=已退款，CLOSED=已关闭',
    refund_amount BIGINT NOT NULL DEFAULT 0 COMMENT '退款金额（单位：分）',
    has_item_detail TINYINT(1) NOT NULL DEFAULT 0 COMMENT '是否带订单行明细：0=无明细按实付占比分摊，1=带明细精准冲正',
    items_json JSON NULL COMMENT '订单行退款明细 JSON（含 order_item_id、行退款额与数量）',
    applied_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '售后申请时间',
    refunded_at DATETIME(3) NULL COMMENT '退款完成时间',
    closed_at DATETIME(3) NULL COMMENT '关闭时间',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    extra_json JSON NULL COMMENT '预留扩展字段 JSON',
    PRIMARY KEY (id),
    UNIQUE KEY uk_tenant_ext_reverse (tenant_id, external_reverse_no),
    UNIQUE KEY uk_tenant_reverse_no (tenant_id, reverse_no),
    KEY idx_tenant_order_status (tenant_id, order_id, status),
    KEY idx_tenant_applied_at (tenant_id, applied_at),
    KEY idx_tenant_refunded_at (tenant_id, refunded_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='逆向售后单表（三态流转，不设软删除）';

-- ----------------------------------------------------------------------------
-- 3.5 dms-commission（分润规则与核算，4 张）
-- ----------------------------------------------------------------------------

CREATE TABLE cms_rule (
    id BIGINT NOT NULL COMMENT '主键 ID（雪花算法生成）',
    tenant_id BIGINT NOT NULL COMMENT '租户 ID',
    rule_name VARCHAR(128) NOT NULL COMMENT '分润规则名称',
    version INT NOT NULL DEFAULT 1 COMMENT '规则版本号',
    strategy_type VARCHAR(32) NOT NULL COMMENT '分润策略：MULTI_LEVEL_RATE=多级固定比例，TIER_DIFF=等级极差，HYBRID=混合策略',
    rule_config_json JSON NOT NULL COMMENT '规则配置 JSON（各层级比例与各等级极差费率，单位：万分比）',
    is_default TINYINT(1) NOT NULL DEFAULT 0 COMMENT '是否默认规则：0=否，1=是',
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' COMMENT '规则状态：ACTIVE=生效，INACTIVE=停用',
    deleted_at DATETIME(3) NULL COMMENT '软删除时间（NULL 表示未删除）',
    delete_token BIGINT NOT NULL DEFAULT 0 COMMENT '软删除令牌（未删为 0，软删时置为该行 ID）',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    extra_json JSON NULL COMMENT '预留扩展字段 JSON',
    PRIMARY KEY (id),
    KEY idx_tenant_status (tenant_id, status, delete_token)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='租户分润规则方案表（支持软删除）';

CREATE TABLE cms_rule_item_override (
    id BIGINT NOT NULL COMMENT '主键 ID（雪花算法生成）',
    tenant_id BIGINT NOT NULL COMMENT '租户 ID',
    rule_id BIGINT NOT NULL COMMENT '分润规则 ID',
    scope_type VARCHAR(16) NOT NULL COMMENT '覆盖维度：SKU=外部 SKU，CATEGORY=外部类目',
    external_target_id VARCHAR(128) NOT NULL COMMENT '外部目标 ID（SKU ID 或类目 ID）',
    participate TINYINT(1) NOT NULL DEFAULT 1 COMMENT '是否参与分润：0=不参与，1=参与',
    override_config_json JSON NULL COMMENT '覆盖配置 JSON（费率或固定金额，单位：万分比/分）',
    deleted_at DATETIME(3) NULL COMMENT '软删除时间（NULL 表示未删除）',
    delete_token BIGINT NOT NULL DEFAULT 0 COMMENT '软删除令牌（未删为 0，软删时置为该行 ID）',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    extra_json JSON NULL COMMENT '预留扩展字段 JSON',
    PRIMARY KEY (id),
    UNIQUE KEY uk_tenant_rule_target (tenant_id, rule_id, scope_type, external_target_id, delete_token)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='外部 SKU/类目分润覆盖规则表（支持软删除）';

CREATE TABLE cms_commission_record (
    id BIGINT NOT NULL COMMENT '主键 ID（雪花算法生成）',
    tenant_id BIGINT NOT NULL COMMENT '租户 ID',
    order_id BIGINT NOT NULL COMMENT '正向分销订单 ID',
    order_item_id BIGINT NOT NULL COMMENT '订单行 ID',
    beneficiary_distributor_id BIGINT NOT NULL COMMENT '受益分销商 ID',
    commission_type VARCHAR(16) NOT NULL COMMENT '分润类型：DIRECT=直推，INDIRECT=间推，TIER_DIFF=等级极差',
    depth_level INT NOT NULL DEFAULT 1 COMMENT '分润层级深度',
    commissionable_amount BIGINT NOT NULL DEFAULT 0 COMMENT '分润基数（单位：分）',
    rate_bps INT NOT NULL DEFAULT 0 COMMENT '分润比例（单位：万分比）',
    commission_amount BIGINT NOT NULL DEFAULT 0 COMMENT '分润金额（单位：分）',
    reversed_amount BIGINT NOT NULL DEFAULT 0 COMMENT '累计已冲正金额（单位：分）',
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT '分润状态：PENDING=待结算，SETTLED=已结算，FULLY_REVERSED=已全额冲正',
    settled_at DATETIME(3) NULL COMMENT '结算完成时间',
    reversed_at DATETIME(3) NULL COMMENT '全额冲正时间',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    extra_json JSON NULL COMMENT '预留扩展字段 JSON',
    PRIMARY KEY (id),
    UNIQUE KEY uk_idempotent_item_ben (tenant_id, order_item_id, beneficiary_distributor_id, commission_type),
    KEY idx_tenant_ben_status (tenant_id, beneficiary_distributor_id, status),
    KEY idx_tenant_order (tenant_id, order_id),
    KEY idx_tenant_settled_at (tenant_id, settled_at),
    KEY idx_tenant_created_at (tenant_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='正向分润明细表（幂等唯一键，不设软删除）';

CREATE TABLE cms_commission_reversal (
    id BIGINT NOT NULL COMMENT '主键 ID（雪花算法生成）',
    tenant_id BIGINT NOT NULL COMMENT '租户 ID',
    reverse_order_id BIGINT NOT NULL COMMENT '逆向订单 ID',
    order_id BIGINT NOT NULL COMMENT '正向分销订单 ID',
    order_item_id BIGINT NOT NULL COMMENT '订单行 ID',
    commission_record_id BIGINT NOT NULL COMMENT '被冲正的分润明细 ID',
    beneficiary_distributor_id BIGINT NOT NULL COMMENT '受益分销商 ID',
    reversal_amount BIGINT NOT NULL DEFAULT 0 COMMENT '冲正金额（单位：分）',
    source_status VARCHAR(16) NOT NULL COMMENT '冲正来源状态：FROZEN=扣减冻结余额，SETTLED=扣减可提现余额',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    extra_json JSON NULL COMMENT '预留扩展字段 JSON',
    PRIMARY KEY (id),
    UNIQUE KEY uk_idempotent_rev (tenant_id, reverse_order_id, commission_record_id),
    KEY idx_tenant_order (tenant_id, order_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='分润冲正流水表（Append-Only，不设软删除）';

-- ----------------------------------------------------------------------------
-- 3.6 dms-settlement（结算账户与打款，4 张）
-- ----------------------------------------------------------------------------

CREATE TABLE stl_account (
    id BIGINT NOT NULL COMMENT '主键 ID（雪花算法生成）',
    tenant_id BIGINT NOT NULL COMMENT '租户 ID',
    distributor_id BIGINT NOT NULL COMMENT '分销商 ID',
    frozen_amount BIGINT NOT NULL DEFAULT 0 COMMENT '冻结余额（单位：分，>=0）',
    withdrawable_amount BIGINT NOT NULL DEFAULT 0 COMMENT '可提现余额（单位：分，>=0）',
    pending_withdraw_amount BIGINT NOT NULL DEFAULT 0 COMMENT '提现处理中金额（单位：分，>=0）',
    arrears_amount BIGINT NOT NULL DEFAULT 0 COMMENT '待抵扣欠款（单位：分，>=0）',
    version INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
    status VARCHAR(16) NOT NULL DEFAULT 'NORMAL' COMMENT '账户状态：NORMAL=正常，FROZEN=冻结',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    extra_json JSON NULL COMMENT '预留扩展字段 JSON',
    PRIMARY KEY (id),
    UNIQUE KEY uk_tenant_dist (tenant_id, distributor_id),
    CONSTRAINT chk_stl_account_balance_non_negative CHECK (
        frozen_amount >= 0 AND withdrawable_amount >= 0
        AND pending_withdraw_amount >= 0 AND arrears_amount >= 0
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='分销商结算账户表（四余额列非负，乐观锁，不设软删除）';

CREATE TABLE stl_ledger_entry (
    id BIGINT NOT NULL COMMENT '主键 ID（雪花算法生成）',
    tenant_id BIGINT NOT NULL COMMENT '租户 ID',
    account_id BIGINT NOT NULL COMMENT '结算账户 ID',
    distributor_id BIGINT NOT NULL COMMENT '分销商 ID',
    idempotency_key VARCHAR(128) NOT NULL COMMENT '幂等键（同租户唯一）',
    biz_type VARCHAR(32) NOT NULL COMMENT '业务类型：COMM_FREEZE=分润冻结，COMM_SETTLE=分润结算，ARREARS_OFFSET=欠款抵扣，REV_DEDUCT_FROZEN=逆向扣冻结，REV_DEDUCT_WITHDRAWABLE=逆向扣可提现，REV_TO_ARREARS=逆向转欠款，WITHDRAW_FREEZE=提现冻结，WITHDRAW_SUCCESS=提现成功，WITHDRAW_REFUND=提现退回，MANUAL_CLEARANCE=人工核销',
    biz_no VARCHAR(64) NOT NULL COMMENT '业务单号',
    bucket VARCHAR(32) NOT NULL COMMENT '资金桶：FROZEN=冻结，WITHDRAWABLE=可提现，PENDING_WITHDRAW=提现处理中，ARREARS=待抵扣欠款',
    delta_amount BIGINT NOT NULL DEFAULT 0 COMMENT '变动金额（有符号，单位：分）',
    balance_before BIGINT NOT NULL DEFAULT 0 COMMENT '变动前余额（单位：分）',
    balance_after BIGINT NOT NULL DEFAULT 0 COMMENT '变动后余额（单位：分）',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    extra_json JSON NULL COMMENT '预留扩展字段 JSON',
    PRIMARY KEY (id),
    UNIQUE KEY uk_tenant_idem (tenant_id, idempotency_key),
    KEY idx_tenant_dist_time (tenant_id, distributor_id, created_at),
    KEY idx_tenant_biz (tenant_id, biz_type, biz_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='资金流水账本表（Append-Only，不设软删除，严禁篡改金额）';

CREATE TABLE stl_withdrawal_request (
    id BIGINT NOT NULL COMMENT '主键 ID（雪花算法生成）',
    tenant_id BIGINT NOT NULL COMMENT '租户 ID',
    withdraw_no VARCHAR(64) NOT NULL COMMENT '提现申请单号',
    distributor_id BIGINT NOT NULL COMMENT '分销商 ID',
    account_id BIGINT NOT NULL COMMENT '结算账户 ID',
    apply_amount BIGINT NOT NULL DEFAULT 0 COMMENT '申请提现金额（单位：分）',
    fee_amount BIGINT NOT NULL DEFAULT 0 COMMENT '手续费金额（单位：分）',
    actual_amount BIGINT NOT NULL DEFAULT 0 COMMENT '实际到账金额（单位：分）',
    payout_channel VARCHAR(16) NOT NULL COMMENT '打款渠道：WECHAT=微信，ALIPAY=支付宝，BANK=银行卡',
    payee_info_encrypted VARCHAR(2048) NOT NULL COMMENT '收款信息（AES-GCM 密文）',
    payee_info_masked VARCHAR(512) NULL COMMENT '收款信息（脱敏展示）',
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING_REVIEW' COMMENT '提现状态：PENDING_REVIEW=待审核，APPROVED=已通过，REJECTED=已驳回，PAYING=打款中，PAID=已打款，PAY_FAILED=打款失败，TERMINATED=已终止',
    reviewer_id BIGINT NULL COMMENT '审核人 ID',
    reviewed_at DATETIME(3) NULL COMMENT '审核时间',
    paid_at DATETIME(3) NULL COMMENT '打款成功时间',
    terminated_at DATETIME(3) NULL COMMENT '终止时间',
    reject_or_terminate_reason VARCHAR(512) NULL COMMENT '驳回或终止原因',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    extra_json JSON NULL COMMENT '预留扩展字段 JSON',
    PRIMARY KEY (id),
    UNIQUE KEY uk_tenant_withdraw_no (tenant_id, withdraw_no),
    KEY idx_tenant_dist_status (tenant_id, distributor_id, status),
    KEY idx_tenant_reviewed_at (tenant_id, reviewed_at),
    KEY idx_tenant_paid_at (tenant_id, paid_at),
    KEY idx_tenant_created_at (tenant_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='提现申请单表（不设软删除）';

CREATE TABLE stl_payout_order (
    id BIGINT NOT NULL COMMENT '主键 ID（雪花算法生成）',
    tenant_id BIGINT NOT NULL COMMENT '租户 ID',
    payout_no VARCHAR(64) NOT NULL COMMENT '打款执行单号',
    withdrawal_id BIGINT NOT NULL COMMENT '提现申请单 ID',
    attempt_no INT NOT NULL DEFAULT 1 COMMENT '第几次打款尝试',
    payout_channel VARCHAR(16) NOT NULL COMMENT '打款渠道：WECHAT=微信，ALIPAY=支付宝，BANK=银行卡',
    amount BIGINT NOT NULL DEFAULT 0 COMMENT '打款金额（单位：分）',
    channel_trade_no VARCHAR(128) NULL COMMENT '通道交易流水号',
    status VARCHAR(16) NOT NULL DEFAULT 'INIT' COMMENT '打款状态：INIT=初始化，PAYING=打款中，PAID=已打款，PAY_FAILED=打款失败',
    fail_code VARCHAR(64) NULL COMMENT '失败错误码',
    fail_message VARCHAR(512) NULL COMMENT '失败原因',
    next_query_at DATETIME(3) NULL COMMENT '超时查单时间',
    paid_at DATETIME(3) NULL COMMENT '打款成功时间',
    failed_at DATETIME(3) NULL COMMENT '打款失败时间',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    extra_json JSON NULL COMMENT '预留扩展字段 JSON',
    PRIMARY KEY (id),
    UNIQUE KEY uk_tenant_payout_no (tenant_id, payout_no),
    UNIQUE KEY uk_withdraw_attempt (tenant_id, withdrawal_id, attempt_no),
    KEY idx_paying_query (status, next_query_at),
    KEY idx_tenant_created_at (tenant_id, created_at),
    KEY idx_tenant_paid_at (tenant_id, paid_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='打款执行单表（支持失败重试，不设软删除）';

-- ----------------------------------------------------------------------------
-- 3.7 dms-integration（外部集成防腐层，2 张）
-- ----------------------------------------------------------------------------

CREATE TABLE int_channel_config (
    id BIGINT NOT NULL COMMENT '主键 ID（雪花算法生成）',
    tenant_id BIGINT NOT NULL COMMENT '租户 ID',
    channel_type VARCHAR(32) NOT NULL COMMENT '渠道类型：MALL_WEBHOOK=商城回调，PAYOUT_WECHAT=微信打款，PAYOUT_ALIPAY=支付宝打款，PAYOUT_BANK=银行卡打款',
    channel_code VARCHAR(64) NOT NULL COMMENT '渠道编码',
    app_key VARCHAR(128) NOT NULL COMMENT '开放接口 AppKey',
    secret_encrypted VARCHAR(512) NOT NULL COMMENT '渠道密钥（AES-GCM 密文，严禁明文落库）',
    extra_config_json JSON NULL COMMENT '渠道扩展配置 JSON',
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' COMMENT '渠道状态：ACTIVE=启用，INACTIVE=停用',
    deleted_at DATETIME(3) NULL COMMENT '软删除时间（NULL 表示未删除）',
    delete_token BIGINT NOT NULL DEFAULT 0 COMMENT '软删除令牌（未删为 0，软删时置为该行 ID）',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    extra_json JSON NULL COMMENT '预留扩展字段 JSON',
    PRIMARY KEY (id),
    UNIQUE KEY uk_tenant_channel (tenant_id, channel_type, channel_code, delete_token),
    UNIQUE KEY uk_channel_app_key (channel_type, app_key, delete_token)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='外部商城与打款通道配置表（支持软删除）';

CREATE TABLE int_callback_log (
    id BIGINT NOT NULL COMMENT '主键 ID（雪花算法生成）',
    tenant_id BIGINT NOT NULL COMMENT '租户 ID',
    channel_code VARCHAR(64) NOT NULL COMMENT '回调渠道编码',
    event_id VARCHAR(128) NOT NULL COMMENT '外部事件唯一号（幂等防重）',
    event_type VARCHAR(64) NOT NULL COMMENT '事件类型',
    payload_json JSON NULL COMMENT '脱敏后的回调原文 JSON',
    process_status VARCHAR(16) NOT NULL DEFAULT 'RECEIVED' COMMENT '处理状态：RECEIVED=已接收，PROCESSED=已处理，FAILED=处理失败',
    error_message VARCHAR(512) NULL COMMENT '处理失败原因',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    extra_json JSON NULL COMMENT '预留扩展字段 JSON',
    PRIMARY KEY (id),
    UNIQUE KEY uk_tenant_event (tenant_id, channel_code, event_id),
    KEY idx_status_time (process_status, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='外部回调原始日志与防重表（只追加，不设软删除）';

-- ----------------------------------------------------------------------------
-- 3.8 AI 助手与 Agent 适配（4 张）
-- ----------------------------------------------------------------------------

CREATE TABLE ai_assistant_session (
    id BIGINT NOT NULL COMMENT '主键 ID（雪花算法生成）',
    tenant_id BIGINT NOT NULL COMMENT '租户 ID',
    user_id BIGINT NOT NULL COMMENT '用户 ID',
    audience VARCHAR(32) NOT NULL DEFAULT 'DEFAULT' COMMENT '通道/受众标识',
    title VARCHAR(128) NOT NULL COMMENT '会话标题',
    last_page_path VARCHAR(256) NULL COMMENT '最近页面路径',
    message_count INT NOT NULL DEFAULT 0 COMMENT '消息总数',
    deleted_at DATETIME(3) NULL COMMENT '软删除时间（NULL 表示未删除）',
    delete_token BIGINT NOT NULL DEFAULT 0 COMMENT '软删除令牌（未删为 0，软删时置为该行 ID）',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    extra_json JSON NULL COMMENT '预留扩展字段 JSON',
    PRIMARY KEY (id),
    KEY idx_ai_session_owner (tenant_id, user_id, audience, delete_token, updated_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='AI 帮助助手会话表（支持软删除）';

CREATE TABLE ai_assistant_message (
    id BIGINT NOT NULL COMMENT '主键 ID（雪花算法生成）',
    tenant_id BIGINT NOT NULL COMMENT '租户 ID',
    session_id BIGINT NOT NULL COMMENT '会话 ID',
    user_id BIGINT NOT NULL COMMENT '归属用户 ID',
    role VARCHAR(16) NOT NULL COMMENT '消息角色：USER/ASSISTANT',
    content MEDIUMTEXT NOT NULL COMMENT '消息正文',
    page_path VARCHAR(256) NULL COMMENT '提问所在页面路径',
    references_json JSON NULL COMMENT '命中知识引用 JSON',
    routes_json JSON NULL COMMENT '授权站内路由 JSON',
    model VARCHAR(128) NULL COMMENT '模型名称',
    prompt_tokens INT NOT NULL DEFAULT 0 COMMENT '输入 Token 数',
    completion_tokens INT NOT NULL DEFAULT 0 COMMENT '输出 Token 数',
    latency_ms INT NOT NULL DEFAULT 0 COMMENT '响应耗时（毫秒）',
    fallback_mode VARCHAR(32) NOT NULL DEFAULT 'LLM' COMMENT '模式：LLM/OFFLINE_SEARCH/LLM_ERROR',
    feedback VARCHAR(16) NULL COMMENT '反馈：UP/DOWN',
    feedback_reason VARCHAR(256) NULL COMMENT '点踩原因',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    extra_json JSON NULL COMMENT '预留扩展字段 JSON',
    PRIMARY KEY (id),
    KEY idx_ai_msg_session (tenant_id, session_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='AI 帮助助手消息表（不设软删除）';

CREATE TABLE agt_oauth_client (
    id BIGINT NOT NULL COMMENT '主键 ID（雪花算法生成）',
    tenant_id BIGINT NULL COMMENT '租户 ID（NULL 表示全局客户端）',
    client_id VARCHAR(128) NOT NULL COMMENT 'OAuth 客户端 ID',
    client_name VARCHAR(128) NOT NULL COMMENT '客户端名称',
    redirect_uris_json JSON NOT NULL COMMENT '允许回调 URI 列表',
    allowed_scopes_json JSON NOT NULL COMMENT '允许申请的 Scope 列表',
    dcr_registered TINYINT(1) NOT NULL DEFAULT 0 COMMENT '是否 DCR 动态注册：0=否，1=是',
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE' COMMENT '状态：ACTIVE=启用，DISABLED=停用',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    extra_json JSON NULL COMMENT '预留扩展字段 JSON',
    PRIMARY KEY (id),
    UNIQUE KEY uk_agt_oauth_client_id (client_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='外部 Agent OAuth 客户端表（支持全局客户端）';

CREATE TABLE agt_oauth_grant (
    id BIGINT NOT NULL COMMENT '主键 ID（雪花算法生成）',
    tenant_id BIGINT NOT NULL COMMENT '租户 ID',
    user_id BIGINT NOT NULL COMMENT '授权用户 ID',
    client_id VARCHAR(128) NOT NULL COMMENT 'OAuth 客户端 ID',
    scopes_json JSON NOT NULL COMMENT '已授权 Scope 列表',
    resource_scopes_json JSON NULL COMMENT '委托资源子集 JSON（如 shop/warehouse/store）',
    refresh_token_hash VARCHAR(128) NOT NULL COMMENT 'Refresh Token 哈希（SHA-256，严禁明文存储）',
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE' COMMENT '状态：ACTIVE=有效，REVOKED=已撤销',
    expires_at DATETIME(3) NOT NULL COMMENT '过期时间',
    last_used_at DATETIME(3) NULL COMMENT '最近使用时间',
    revoked_at DATETIME(3) NULL COMMENT '撤销时间',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    extra_json JSON NULL COMMENT '预留扩展字段 JSON',
    PRIMARY KEY (id),
    UNIQUE KEY uk_agt_grant_refresh_hash (refresh_token_hash),
    KEY idx_agt_grant_owner (tenant_id, user_id, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='外部 Agent OAuth 授权记录表';
