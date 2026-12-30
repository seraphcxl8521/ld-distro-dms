#!/usr/bin/env node
/**
 * 演示种子数据生成器（确定性）：生成 dms-app/src/main/resources/db/demo/demo_seed.sql。
 *
 * 约束：
 * 1) 固定随机种子与固定日期区间，重复生成结果完全一致；
 * 2) 全量使用 INSERT IGNORE 与固定 ID 段，保证重复导入幂等；
 * 3) 复刻后端关键算法（分润 floor、逆向冲正取整与尾差、提现 HALF_UP、规则覆盖优先级、
 *    PII AES-GCM 密文与手机号 HMAC 盲索引），保证账户/流水/单据自洽；
 * 4) 两个租户的业务数据（商品、分销商、规则、单号、时间、金额、数量）互不重复。
 */
import fs from 'node:fs';
import path from 'node:path';
import crypto from 'node:crypto';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const REPO_ROOT = path.resolve(__dirname, '..');
const OUTPUT = path.join(REPO_ROOT, 'dms-app/src/main/resources/db/demo/demo_seed.sql');

const DEMO_PII_MASTER_KEY = 'replace_with_base64_encoded_32_byte_key';
const DEMO_HMAC_SALT = 'replace_with_random_hmac_salt';
const DEMO_BCRYPT = '$2a$10$J8fPyHjC7plDCK/RUPm2VucbmFdKlQyl/3nnCxnEV8JQcAbjNES6K';

// ---------------------------------------------------------------------------
// 通用工具：随机、日期、金额取整
// ---------------------------------------------------------------------------

function fnv1a(str) {
  let h = 2166136261;
  for (let i = 0; i < str.length; i++) {
    h ^= str.charCodeAt(i);
    h = Math.imul(h, 16777619);
  }
  return h >>> 0;
}

function mulberry32(seed) {
  let a = seed >>> 0;
  return function next() {
    a |= 0;
    a = (a + 0x6d2b79f5) | 0;
    let t = Math.imul(a ^ (a >>> 15), 1 | a);
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

function createRng(label) {
  const next = mulberry32(fnv1a(label));
  return {
    next,
    int(min, max) {
      return min + Math.floor(next() * (max - min + 1));
    },
    pick(arr) {
      return arr[Math.floor(next() * arr.length)];
    },
    chance(p) {
      return next() < p;
    },
    shuffle(arr) {
      const out = arr.slice();
      for (let i = out.length - 1; i > 0; i--) {
        const j = Math.floor(next() * (i + 1));
        [out[i], out[j]] = [out[j], out[i]];
      }
      return out;
    },
    weighted(items, weights) {
      const total = weights.reduce((a, b) => a + b, 0);
      let r = next() * total;
      for (let i = 0; i < items.length; i++) {
        r -= weights[i];
        if (r < 0) return items[i];
      }
      return items[items.length - 1];
    },
  };
}

function parseTs(str) {
  const [d, t = '00:00:00'] = str.split(' ');
  const [y, m, dd] = d.split('-').map(Number);
  const [hh, mm, ss = 0] = t.split(':').map(Number);
  return Date.UTC(y, m - 1, dd, hh, mm, ss);
}

function fmt(ts) {
  const d = new Date(ts);
  const p = (n) => String(n).padStart(2, '0');
  return `${d.getUTCFullYear()}-${p(d.getUTCMonth() + 1)}-${p(d.getUTCDate())} `
    + `${p(d.getUTCHours())}:${p(d.getUTCMinutes())}:${p(d.getUTCSeconds())}`;
}

const MINUTE = 60 * 1000;
const HOUR = 60 * MINUTE;
const DAY = 24 * HOUR;

function randTs(rng, from, to) {
  const span = Math.max(1, to - from);
  return from + Math.floor(rng.next() * span);
}

function roundToMinute(ts) {
  return Math.floor(ts / MINUTE) * MINUTE;
}

function mulDivFloor(a, b, divisor) {
  return Number((BigInt(a) * BigInt(b)) / BigInt(divisor));
}

function feeHalfUp(applyAmount, feeBps) {
  const num = BigInt(applyAmount) * BigInt(feeBps);
  const den = 10000n;
  return Number((num + den / 2n) / den);
}

// ---------------------------------------------------------------------------
// PII 加密（与 PiiCryptoService 一致：AES-256-GCM，key=SHA-256(masterKey)，v1:Base64(iv||ct||tag)）
// ---------------------------------------------------------------------------

const AES_KEY = crypto.createHash('sha256').update(DEMO_PII_MASTER_KEY, 'utf8').digest();
const HMAC_KEY = crypto.createHash('sha256').update(DEMO_HMAC_SALT, 'utf8').digest();

function encryptPii(plaintext, ivSeed) {
  const iv = crypto.createHash('sha256').update(`demo-iv:${ivSeed}`).digest().subarray(0, 12);
  const cipher = crypto.createCipheriv('aes-256-gcm', AES_KEY, iv);
  const ciphertext = Buffer.concat([cipher.update(plaintext, 'utf8'), cipher.final()]);
  const tag = cipher.getAuthTag();
  return `v1:${Buffer.concat([iv, ciphertext, tag]).toString('base64')}`;
}

function blindIndex(plaintext) {
  return crypto.createHmac('sha256', HMAC_KEY).update(plaintext, 'utf8').digest('hex');
}

function maskPhone(phone) {
  return `${phone.slice(0, 3)}****${phone.slice(-4)}`;
}

function maskName(name) {
  if (!name) return '';
  const v = name.trim();
  if (v.length === 1) return '*';
  if (v.length === 2) return `*${v[1]}`;
  return `${v[0]}*${v[v.length - 1]}`;
}

function maskOpenId(openId) {
  if (!openId) return '';
  const v = openId.trim();
  if (v.length > 8) return `${v.slice(0, 4)}****${v.slice(-4)}`;
  if (v.length >= 2) return `${v[0]}****${v[v.length - 1]}`;
  return '****';
}

function maskAccount(account) {
  if (!account) return '';
  const v = account.trim();
  const at = v.indexOf('@');
  if (at > 0) {
    const local = v.slice(0, at);
    const maskedLocal = local.length <= 1 ? '*' : `${local[0]}***`;
    return maskedLocal + v.slice(at);
  }
  if (v.length >= 6) return `${v.slice(0, 2)}****${v.slice(-2)}`;
  if (v.length >= 3) return `${v[0]}****${v[v.length - 1]}`;
  if (v.length === 2) return `${v[0]}*`;
  return '*';
}

// ---------------------------------------------------------------------------
// SQL 输出
// ---------------------------------------------------------------------------

const TABLE_COLS = {
  tnt_tenant: ['id', 'tenant_code', 'tenant_name', 'logo_url', 'theme_color', 'status', 'contact_name',
    'contact_phone_encrypted', 'contact_phone_masked', 'delete_token', 'created_at', 'updated_at'],
  tnt_tenant_setting: ['id', 'tenant_id', 'auto_approve_distributor', 'self_purchase_commission',
    'settlement_window_days', 'max_commission_depth', 'withdraw_min_amount', 'withdraw_fee_rate_bps',
    'withdraw_auto_approve_limit', 'delete_token', 'created_at', 'updated_at'],
  tnt_user: ['id', 'tenant_id', 'account_type', 'username', 'password_hash', 'status', 'delete_token',
    'created_at', 'updated_at'],
  tnt_role: ['id', 'tenant_id', 'role_code', 'role_name', 'permission_codes_json', 'delete_token',
    'created_at', 'updated_at'],
  tnt_user_role: ['id', 'tenant_id', 'user_id', 'role_id', 'created_at', 'updated_at'],
  dst_tier: ['id', 'tenant_id', 'tier_code', 'tier_name', 'tier_level', 'upgrade_rule_json', 'delete_token',
    'created_at', 'updated_at'],
  dst_distributor: ['id', 'tenant_id', 'distributor_no', 'invite_code', 'mobile_encrypted', 'mobile_hash',
    'mobile_masked', 'password_hash', 'wx_openid', 'nickname', 'parent_id', 'ancestor_path', 'depth', 'tier_id',
    'tier_level', 'status', 'settled_sales_amount', 'settled_order_count', 'direct_active_count', 'delete_token',
    'created_at', 'updated_at'],
  dst_reparent_log: ['id', 'tenant_id', 'distributor_id', 'old_parent_id', 'new_parent_id', 'old_ancestor_path',
    'new_ancestor_path', 'affected_subtree_count', 'reason', 'operator_id', 'created_at', 'updated_at'],
  dst_tier_change_log: ['id', 'tenant_id', 'distributor_id', 'old_tier_id', 'new_tier_id', 'change_type',
    'trigger_order_id', 'reason', 'operator_id', 'created_at', 'updated_at'],
  ord_distribution_order: ['id', 'tenant_id', 'order_no', 'external_order_no', 'channel_code', 'distributor_id',
    'buyer_external_id', 'is_self_purchase', 'total_paid_amount', 'freight_amount', 'commissionable_amount',
    'refunded_amount', 'order_status', 'settlement_hold', 'paid_at', 'shipped_at', 'received_at',
    'expected_settle_at', 'settled_at', 'closed_at', 'created_at', 'updated_at'],
  ord_order_item: ['id', 'tenant_id', 'order_id', 'external_item_id', 'external_sku_id', 'external_category_id',
    'sku_name', 'quantity', 'paid_amount', 'commissionable_amount', 'refunded_quantity', 'refunded_amount',
    'created_at', 'updated_at'],
  ord_attribution_snapshot: ['id', 'tenant_id', 'order_id', 'direct_distributor_id', 'self_purchase_enabled',
    'rule_version', 'chain_json', 'created_at', 'updated_at'],
  ord_reverse_order: ['id', 'tenant_id', 'reverse_no', 'external_reverse_no', 'order_id', 'reverse_type', 'status',
    'refund_amount', 'has_item_detail', 'items_json', 'applied_at', 'refunded_at', 'closed_at', 'created_at',
    'updated_at'],
  cms_rule: ['id', 'tenant_id', 'rule_name', 'version', 'strategy_type', 'rule_config_json', 'is_default',
    'status', 'delete_token', 'created_at', 'updated_at'],
  cms_rule_item_override: ['id', 'tenant_id', 'rule_id', 'scope_type', 'external_target_id', 'participate',
    'override_config_json', 'delete_token', 'created_at', 'updated_at'],
  cms_commission_record: ['id', 'tenant_id', 'order_id', 'order_item_id', 'beneficiary_distributor_id',
    'commission_type', 'depth_level', 'commissionable_amount', 'rate_bps', 'commission_amount', 'reversed_amount',
    'status', 'settled_at', 'reversed_at', 'created_at', 'updated_at'],
  cms_commission_reversal: ['id', 'tenant_id', 'reverse_order_id', 'order_id', 'order_item_id',
    'commission_record_id', 'beneficiary_distributor_id', 'reversal_amount', 'source_status', 'created_at',
    'updated_at'],
  stl_account: ['id', 'tenant_id', 'distributor_id', 'frozen_amount', 'withdrawable_amount',
    'pending_withdraw_amount', 'arrears_amount', 'version', 'status', 'created_at', 'updated_at'],
  stl_ledger_entry: ['id', 'tenant_id', 'account_id', 'distributor_id', 'idempotency_key', 'biz_type', 'biz_no',
    'bucket', 'delta_amount', 'balance_before', 'balance_after', 'created_at', 'updated_at'],
  stl_withdrawal_request: ['id', 'tenant_id', 'withdraw_no', 'distributor_id', 'account_id', 'apply_amount',
    'fee_amount', 'actual_amount', 'payout_channel', 'payee_info_encrypted', 'payee_info_masked', 'status',
    'reviewer_id', 'reviewed_at', 'paid_at', 'terminated_at', 'reject_or_terminate_reason', 'created_at',
    'updated_at'],
  stl_payout_order: ['id', 'tenant_id', 'payout_no', 'withdrawal_id', 'attempt_no', 'payout_channel', 'amount',
    'channel_trade_no', 'status', 'fail_code', 'fail_message', 'next_query_at', 'paid_at', 'failed_at',
    'created_at', 'updated_at'],
  int_channel_config: ['id', 'tenant_id', 'channel_type', 'channel_code', 'app_key', 'secret_encrypted', 'status',
    'delete_token', 'created_at', 'updated_at'],
  int_callback_log: ['id', 'tenant_id', 'channel_code', 'event_id', 'event_type', 'payload_json', 'process_status',
    'error_message', 'created_at', 'updated_at'],
};

const tables = new Map();

function addRow(table, row) {
  if (!TABLE_COLS[table]) throw new Error(`Unknown table: ${table}`);
  if (!tables.has(table)) tables.set(table, []);
  tables.get(table).push(row);
}

function sqlValue(v) {
  if (v === null || v === undefined) return 'NULL';
  if (typeof v === 'number') return String(v);
  if (typeof v === 'boolean') return v ? '1' : '0';
  if (typeof v === 'object') return sqlValue(JSON.stringify(v));
  return `'${String(v).replace(/\\/g, '\\\\').replace(/'/g, "\\'")}'`;
}

function emitSql() {
  const lines = [];
  lines.push('-- ============================================================================');
  lines.push('-- ld-distro-dms 演示种子数据（自动生成，请勿手工修改）');
  lines.push('-- 生成器：node scripts/generate-demo-seed.mjs');
  lines.push('-- 重新生成：make generate-demo-seed；一致性校验：make verify-demo-seed');
  lines.push('-- 物理隔离说明：本文件位于 db/demo/，严禁被 Flyway（db/migration/）自动执行；');
  lines.push('-- 仅允许在本地/演示等非生产环境通过 make demo-up 或显式 sql.init 加载；');
  lines.push('-- prod Profile 由 DemoSeedGuard 强制禁止加载本目录。');
  lines.push('-- 所有手机号与密文均为演示占位值，不包含任何真实个人数据或密钥。');
  lines.push('-- 覆盖租户 1（领克，2 级分销，480 单）与租户 2（极氪，3 级分销，560 单），商品为领克/极氪 4S 店目录；');
  lines.push('-- 订单时间范围 2026-07 ~ 2026-12，两租户业务数据互不重复，全部 INSERT IGNORE 幂等写入。');
  lines.push('-- ============================================================================');
  lines.push('');
  for (const [table, rows] of tables.entries()) {
    const cols = TABLE_COLS[table];
    const chunkSize = table === 'stl_ledger_entry' || table === 'cms_commission_record' ? 120 : 100;
    lines.push(`-- ${table}：${rows.length} 行`);
    for (let i = 0; i < rows.length; i += chunkSize) {
      const chunk = rows.slice(i, i + chunkSize);
      lines.push(`INSERT IGNORE INTO ${table} (${cols.join(', ')}) VALUES`);
      for (let j = 0; j < chunk.length; j++) {
        const row = chunk[j];
        const values = cols.map((c) => sqlValue(row[c]));
        lines.push(`    (${values.join(', ')})${j === chunk.length - 1 ? ';' : ','}`);
      }
    }
    lines.push('');
  }
  return lines.join('\n');
}

// ---------------------------------------------------------------------------
// 租户配置
// ---------------------------------------------------------------------------

const PERMISSIONS = {
  TENANT_ADMIN: ['tenant:setting:read', 'tenant:setting:write', 'iam:user:read', 'iam:user:write',
    'iam:role:read', 'iam:role:write', 'audit:read', 'distributor:read', 'distributor:audit', 'distributor:reparent',
    'distributor:tier:write', 'distributor:status:write', 'commission:rule:read', 'commission:rule:write',
    'commission:record:read', 'order:read', 'settlement:read', 'withdrawal:approve', 'payout:retry',
    'pii:decrypt', 'export:execute'],
  OPERATOR: ['tenant:setting:read', 'iam:user:read', 'iam:role:read', 'distributor:read', 'distributor:audit',
    'distributor:reparent', 'distributor:tier:write', 'distributor:status:write', 'commission:rule:read',
    'commission:rule:write', 'commission:record:read', 'order:read', 'settlement:read'],
  FINANCE: ['tenant:setting:read', 'commission:rule:read', 'commission:record:read', 'order:read',
    'settlement:read', 'withdrawal:approve', 'payout:retry', 'pii:decrypt', 'export:execute'],
};

const TENANTS = [
  {
    key: 'T1',
    seedLabel: 'demo-seed-tenant-1',
    tenantId: 1,
    tenantCode: 'DEMO_TENANT',
    tenantName: '领克汽车示范4S店',
    logoUrl: '/tenant-logos/tenant-1.svg',
    themeColor: '#0f766e',
    contactName: '演示联系人甲',
    contactPhone: '13800000000',
    settingId: 1001,
    autoApproveDistributor: 0,
    selfPurchaseCommission: 0,
    settlementWindowDays: 7,
    maxCommissionDepth: 2,
    withdrawMinAmount: 1000,
    withdrawFeeRateBps: 0,
    withdrawAutoApproveLimit: 0,
    start: '2026-07-01 08:00:00',
    end: '2026-12-27 22:00:00',
    receivedMin: '2026-12-24 00:00:00',
    channelCode: 'DEMO_MALL',
    tierDefs: [
      { id: 3001, code: 'T1_NORMAL', name: '普通分销商', level: 1,
        upgrade: { minSettledSalesAmount: 0, minSettledOrderCount: 0, minDirectActiveCount: 0 } },
      { id: 3002, code: 'T1_SENIOR', name: '高级分销商', level: 2,
        upgrade: { minSettledSalesAmount: 2000000, minSettledOrderCount: 5, minDirectActiveCount: 1 } },
    ],
    roleIds: { TENANT_ADMIN: 1101, OPERATOR: 1102, FINANCE: 1103 },
    roleNames: { TENANT_ADMIN: '租户管理员', OPERATOR: '运营', FINANCE: '财务' },
    users: [
      { id: 10002, username: 'demo_admin', role: 'TENANT_ADMIN', status: 'ACTIVE' },
      { id: 10003, username: 'demo_operator', role: 'OPERATOR', status: 'ACTIVE' },
      { id: 10004, username: 'demo_finance', role: 'FINANCE', status: 'ACTIVE' },
      { id: 10005, username: 'demo_disabled', role: 'OPERATOR', status: 'DISABLED' },
    ],
    userRoleBase: 1201,
    distributorSpecs: [
      { status: 'ACTIVE', parent: 0, tier: 2 },
      { status: 'ACTIVE', parent: 0, tier: 2 },
      { status: 'ACTIVE', parent: 0, tier: 1 },
      { status: 'ACTIVE', parent: 1, tier: 2 },
      { status: 'ACTIVE', parent: 1, tier: 1 },
      { status: 'ACTIVE', parent: 1, tier: 1 },
      { status: 'ACTIVE', parent: 2, tier: 2 },
      { status: 'ACTIVE', parent: 2, tier: 1 },
      { status: 'ACTIVE', parent: 2, tier: 1 },
      { status: 'ACTIVE', parent: 3, tier: 1 },
      { status: 'ACTIVE', parent: 3, tier: 2 },
      { status: 'ACTIVE', parent: 3, tier: 1 },
      { status: 'PENDING', parent: 1, tier: 1 },
      { status: 'PENDING', parent: 2, tier: 1 },
      { status: 'REJECTED', parent: 1, tier: 1 },
      { status: 'REJECTED', parent: 3, tier: 1 },
      { status: 'FROZEN', parent: 2, tier: 1 },
      { status: 'FROZEN', parent: 0, tier: 2 },
      { status: 'TERMINATED', parent: 1, tier: 1 },
      { status: 'TERMINATED', parent: 2, tier: 2 },
    ],
    distributorIdBase: 4001,
    reparentLogBase: 4201,
    tierChangeLogBase: 4301,
    ruleIdBase: 2001,
    overrideIdBase: 2101,
    orderIdBase: 100001,
    orderItemIdBase: 300001,
    snapshotIdBase: 500001,
    reverseIdBase: 700001,
    commissionIdBase: 800001,
    reversalIdBase: 1000001,
    accountIdBase: 1200001,
    ledgerIdBase: 1300001,
    withdrawalIdBase: 1500001,
    payoutIdBase: 1600001,
    callbackIdBase: 1700001,
    channelIds: { MALL_WEBHOOK: 6001, PAYOUT_WECHAT: 6002, PAYOUT_ALIPAY: 6003, PAYOUT_BANK: 6004 },
    appKeyPrefix: 'demo-app-key-t1',
    distributorNamePrefix: '领克',
    storeNames: ['城东店', '城西店', '高新区店', '南湖店', '北岸店'],
    givenNames: ['张伟', '李娜', '王强', '赵敏', '刘洋', '陈静', '杨帆', '黄磊', '周婷', '吴昊',
      '徐欣', '孙悦', '马超', '朱琳', '胡军', '郭燕', '何涛', '高峰', '林雪', '罗宇'],
    phonePrefix: '138',
    phoneSeqStart: 1,
    orderCount: 480,
    statusCounts: { SETTLED: 288, RECEIVED_BASE: 98, SHIPPED: 43, PAID: 51 },
    reverseCounts: { FULL: 14, PARTIAL_RECEIVED: 3, PARTIAL_SETTLED: 2, CLOSED: 3, PROCESSING: 2 },
    zeroOrderDistributorIndex: 12,
    frozenDistributorIndices: [17, 18],
    terminatedDistributorIndices: [19, 20],
    terminatedAt: '2026-12-22 15:00:00',
    ruleDefs: [
      { id: 2001, name: 'T1多级分润规则', strategy: 'MULTI_LEVEL_RATE', isDefault: 1, status: 'ACTIVE',
        config: { strategyType: 'MULTI_LEVEL_RATE', calculationMode: 'RATE_BPS', levelRates: { 1: 500, 2: 200 } } },
      { id: 2002, name: 'T1等级极差规则', strategy: 'TIER_DIFF', isDefault: 0, status: 'ACTIVE',
        config: { strategyType: 'TIER_DIFF', calculationMode: 'RATE_BPS', tierDiffRates: { 1: 300, 2: 800 } } },
      { id: 2003, name: 'T1混合策略规则', strategy: 'HYBRID', isDefault: 0, status: 'INACTIVE',
        config: { strategyType: 'HYBRID', calculationMode: 'RATE_BPS', levelRates: { 1: 400, 2: 150 },
          tierDiffRates: { 1: 200, 2: 500 } } },
    ],
    defaultRuleId: 2001,
    overrideDefs: [
      { id: 2101, scopeType: 'SKU', target: 'T1-SKU-ACC-002', participate: 1,
        config: { strategyType: 'MULTI_LEVEL_RATE', calculationMode: 'RATE_BPS', levelRates: { 1: 800, 2: 300 } } },
      { id: 2102, scopeType: 'SKU', target: 'T1-SKU-SVC-003', participate: 0, config: null },
      { id: 2103, scopeType: 'CATEGORY', target: 'T1-CAT-SVC', participate: 1,
        config: { strategyType: 'MULTI_LEVEL_RATE', calculationMode: 'RATE_BPS', levelRates: { 1: 300, 2: 100 } } },
    ],
    catalog: [
      { skuId: 'T1-SKU-LYNK-001', name: '领克08 EM-P 2026款 245km 四驱版', categoryId: 'T1-CAT-LYNK', price: 21880000, kind: 'vehicle' },
      { skuId: 'T1-SKU-LYNK-002', name: '领克03+ 2026款 2.0T 性能版', categoryId: 'T1-CAT-LYNK', price: 17680000, kind: 'vehicle' },
      { skuId: 'T1-SKU-LYNK-003', name: '领克Z20 2026款 长续航版', categoryId: 'T1-CAT-LYNK', price: 15280000, kind: 'vehicle' },
      { skuId: 'T1-SKU-LYNK-004', name: '领克09 EM-P 2026款 2.0T 远航版', categoryId: 'T1-CAT-LYNK', price: 24680000, kind: 'vehicle' },
      { skuId: 'T1-SKU-ACC-001', name: '领克原厂全包围脚垫', categoryId: 'T1-CAT-ACC', price: 39900, kind: 'accessory' },
      { skuId: 'T1-SKU-ACC-002', name: '领克定制车衣车膜套餐', categoryId: 'T1-CAT-ACC', price: 398000, kind: 'accessory' },
      { skuId: 'T1-SKU-ACC-003', name: '4S店通用行车记录仪', categoryId: 'T1-CAT-ACC', price: 69900, kind: 'accessory' },
      { skuId: 'T1-SKU-SVC-001', name: '领克专属保养套餐（机油机滤）', categoryId: 'T1-CAT-SVC', price: 59900, kind: 'service' },
      { skuId: 'T1-SKU-SVC-002', name: '整车延保服务 2 年', categoryId: 'T1-CAT-SVC', price: 599000, kind: 'service' },
      { skuId: 'T1-SKU-SVC-003', name: '上门取送车服务年卡', categoryId: 'T1-CAT-SVC', price: 129900, kind: 'service' },
      { skuId: 'T1-SKU-SVC-004', name: '新车漆面镀晶服务', categoryId: 'T1-CAT-SVC', price: 199000, kind: 'service' },
    ],
    withdrawalPlanStatuses: ['PENDING_REVIEW', 'PENDING_REVIEW', 'APPROVED', 'REJECTED', 'REJECTED',
      'PAYING_INIT', 'PAYING_RETRY', 'PAID', 'PAID', 'PAY_FAILED', 'TERMINATED'],
    withdrawalWindowStart: '2026-10-05 10:00:00',
    withdrawalWindowEnd: '2026-12-18 18:00:00',
    arrearsReserve: 500,
  },
  {
    key: 'T2',
    seedLabel: 'demo-seed-tenant-2',
    tenantId: 2,
    tenantCode: 'DEMO_TENANT_B',
    tenantName: '极氪汽车旗舰4S店',
    logoUrl: '/tenant-logos/tenant-2.svg',
    themeColor: '#0061ff',
    contactName: '演示联系人乙',
    contactPhone: '13900001000',
    settingId: 2001,
    autoApproveDistributor: 1,
    selfPurchaseCommission: 1,
    settlementWindowDays: 10,
    maxCommissionDepth: 3,
    withdrawMinAmount: 5000,
    withdrawFeeRateBps: 50,
    withdrawAutoApproveLimit: 20000,
    start: '2026-07-06 08:00:00',
    end: '2026-12-29 22:00:00',
    receivedMin: '2026-12-21 00:00:00',
    channelCode: 'DEMO_MALL_B',
    tierDefs: [
      { id: 3101, code: 'T2_STAR', name: '星级分销商', level: 1,
        upgrade: { minSettledSalesAmount: 0, minSettledOrderCount: 0, minDirectActiveCount: 0 } },
      { id: 3102, code: 'T2_GOLD', name: '金牌分销商', level: 2,
        upgrade: { minSettledSalesAmount: 5000000, minSettledOrderCount: 10, minDirectActiveCount: 2 } },
      { id: 3103, code: 'T2_PLATINUM', name: '铂金分销商', level: 3,
        upgrade: { minSettledSalesAmount: 20000000, minSettledOrderCount: 30, minDirectActiveCount: 5 } },
    ],
    roleIds: { TENANT_ADMIN: 2101, OPERATOR: 2102, FINANCE: 2103 },
    roleNames: { TENANT_ADMIN: '旗舰店管理员', OPERATOR: '旗舰店运营', FINANCE: '旗舰店财务' },
    users: [
      { id: 20001, username: 'demo_admin_b', role: 'TENANT_ADMIN', status: 'ACTIVE' },
      { id: 20002, username: 'demo_operator_b', role: 'OPERATOR', status: 'ACTIVE' },
      { id: 20003, username: 'demo_finance_b', role: 'FINANCE', status: 'ACTIVE' },
    ],
    userRoleBase: 2201,
    distributorSpecs: [
      { status: 'ACTIVE', parent: 0, tier: 3 },
      { status: 'ACTIVE', parent: 0, tier: 2 },
      { status: 'ACTIVE', parent: 0, tier: 2 },
      { status: 'ACTIVE', parent: 1, tier: 2 },
      { status: 'ACTIVE', parent: 1, tier: 2 },
      { status: 'ACTIVE', parent: 1, tier: 1 },
      { status: 'ACTIVE', parent: 2, tier: 2 },
      { status: 'ACTIVE', parent: 2, tier: 1 },
      { status: 'ACTIVE', parent: 2, tier: 1 },
      { status: 'ACTIVE', parent: 3, tier: 1 },
      { status: 'ACTIVE', parent: 3, tier: 1 },
      { status: 'ACTIVE', parent: 3, tier: 1 },
      { status: 'ACTIVE', parent: 4, tier: 2 },
      { status: 'ACTIVE', parent: 5, tier: 1 },
      { status: 'ACTIVE', parent: 6, tier: 1 },
      { status: 'ACTIVE', parent: 7, tier: 1 },
      { status: 'ACTIVE', parent: 8, tier: 1 },
      { status: 'PENDING', parent: 4, tier: 1 },
      { status: 'PENDING', parent: 9, tier: 1 },
      { status: 'PENDING', parent: 9, tier: 1 },
      { status: 'REJECTED', parent: 5, tier: 1 },
      { status: 'REJECTED', parent: 10, tier: 1 },
      { status: 'REJECTED', parent: 3, tier: 1 },
      { status: 'FROZEN', parent: 6, tier: 1 },
      { status: 'FROZEN', parent: 5, tier: 2 },
      { status: 'FROZEN', parent: 0, tier: 2 },
      { status: 'TERMINATED', parent: 7, tier: 1 },
      { status: 'TERMINATED', parent: 11, tier: 2 },
      { status: 'TERMINATED', parent: 7, tier: 1 },
    ],
    distributorIdBase: 4101,
    reparentLogBase: 4211,
    tierChangeLogBase: 4311,
    ruleIdBase: 2011,
    overrideIdBase: 2111,
    orderIdBase: 200001,
    orderItemIdBase: 400001,
    snapshotIdBase: 600001,
    reverseIdBase: 710001,
    commissionIdBase: 900001,
    reversalIdBase: 1100001,
    accountIdBase: 1210001,
    ledgerIdBase: 1400001,
    withdrawalIdBase: 1510001,
    payoutIdBase: 1610001,
    callbackIdBase: 1710001,
    channelIds: { MALL_WEBHOOK: 6101, PAYOUT_WECHAT: 6102, PAYOUT_ALIPAY: 6103, PAYOUT_BANK: 6104 },
    appKeyPrefix: 'demo-app-key-t2',
    distributorNamePrefix: '极氪',
    storeNames: ['浦东店', '徐汇店', '虹桥店', '前滩店', '临港店'],
    givenNames: ['陈晨', '刘洋', '周杰', '吴敏', '郑凯', '王芳', '冯涛', '蒋琳', '沈鹏', '韩雪',
      '杨帆', '朱婷', '秦朗', '尤佳', '许诺', '何欢', '吕鑫', '施雨', '张弛', '孔明',
      '曹阳', '严雪', '华磊', '金鑫', '魏然', '陶然', '姜涛', '戚薇'],
    phonePrefix: '139',
    phoneSeqStart: 1001,
    orderCount: 560,
    statusCounts: { SETTLED: 336, RECEIVED_BASE: 128, SHIPPED: 50, PAID: 46 },
    reverseCounts: { FULL: 16, PARTIAL_RECEIVED: 4, PARTIAL_SETTLED: 2, CLOSED: 3, PROCESSING: 3 },
    zeroOrderDistributorIndex: 16,
    frozenDistributorIndices: [24, 25, 26],
    terminatedDistributorIndices: [27, 28, 29],
    terminatedAt: '2026-12-24 15:00:00',
    ruleDefs: [
      { id: 2011, name: 'T2三级分润规则', strategy: 'MULTI_LEVEL_RATE', isDefault: 1, status: 'ACTIVE',
        config: { strategyType: 'MULTI_LEVEL_RATE', calculationMode: 'RATE_BPS',
          levelRates: { 1: 600, 2: 250, 3: 120 } } },
      { id: 2012, name: 'T2等级极差规则', strategy: 'TIER_DIFF', isDefault: 0, status: 'ACTIVE',
        config: { strategyType: 'TIER_DIFF', calculationMode: 'RATE_BPS',
          tierDiffRates: { 1: 250, 2: 700, 3: 1100 } } },
      { id: 2013, name: 'T2混合策略规则', strategy: 'HYBRID', isDefault: 0, status: 'INACTIVE',
        config: { strategyType: 'HYBRID', calculationMode: 'RATE_BPS',
          levelRates: { 1: 450, 2: 180, 3: 90 }, tierDiffRates: { 1: 180, 2: 450, 3: 850 } } },
    ],
    defaultRuleId: 2011,
    overrideDefs: [
      { id: 2111, scopeType: 'SKU', target: 'T2-SKU-ACC-003', participate: 1,
        config: { strategyType: 'MULTI_LEVEL_RATE', calculationMode: 'RATE_BPS',
          levelRates: { 1: 800, 2: 300, 3: 150 } } },
      { id: 2112, scopeType: 'SKU', target: 'T2-SKU-SVC-003', participate: 0, config: null },
      { id: 2113, scopeType: 'CATEGORY', target: 'T2-CAT-SVC', participate: 1,
        config: { strategyType: 'MULTI_LEVEL_RATE', calculationMode: 'RATE_BPS',
          levelRates: { 1: 300, 2: 100, 3: 50 } } },
      { id: 2114, scopeType: 'CATEGORY', target: 'T2-CAT-ACC', participate: 0, config: null },
    ],
    catalog: [
      { skuId: 'T2-SKU-ZEEKR-001', name: '极氪001 2026款 WE版 100kWh', categoryId: 'T2-CAT-ZEEKR', price: 26900000, kind: 'vehicle' },
      { skuId: 'T2-SKU-ZEEKR-002', name: '极氪7X 2026款 长续航后驱版', categoryId: 'T2-CAT-ZEEKR', price: 23490000, kind: 'vehicle' },
      { skuId: 'T2-SKU-ZEEKR-003', name: '极氪007 2026款 后驱智驾版', categoryId: 'T2-CAT-ZEEKR', price: 20990000, kind: 'vehicle' },
      { skuId: 'T2-SKU-ZEEKR-004', name: '极氪009 2026款 行政版', categoryId: 'T2-CAT-ZEEKR', price: 43900000, kind: 'vehicle' },
      { skuId: 'T2-SKU-ZEEKR-005', name: '极氪MIX 2026款 长续航版', categoryId: 'T2-CAT-ZEEKR', price: 27990000, kind: 'vehicle' },
      { skuId: 'T2-SKU-ACC-001', name: '极氪家用充电桩 7kW', categoryId: 'T2-CAT-ACC', price: 499000, kind: 'accessory' },
      { skuId: 'T2-SKU-ACC-002', name: '极氪原厂脚垫', categoryId: 'T2-CAT-ACC', price: 45900, kind: 'accessory' },
      { skuId: 'T2-SKU-ACC-003', name: '极氪定制车衣车膜套餐', categoryId: 'T2-CAT-ACC', price: 428000, kind: 'accessory' },
      { skuId: 'T2-SKU-ACC-004', name: '隐藏式行车记录仪', categoryId: 'T2-CAT-ACC', price: 79900, kind: 'accessory' },
      { skuId: 'T2-SKU-SVC-001', name: '极氪专属保养套餐', categoryId: 'T2-CAT-SVC', price: 66900, kind: 'service' },
      { skuId: 'T2-SKU-SVC-002', name: '三电延保服务 3 年', categoryId: 'T2-CAT-SVC', price: 699000, kind: 'service' },
      { skuId: 'T2-SKU-SVC-003', name: '极氪上门取送车服务季卡', categoryId: 'T2-CAT-SVC', price: 69900, kind: 'service' },
      { skuId: 'T2-SKU-SVC-004', name: '全车贴膜施工服务', categoryId: 'T2-CAT-SVC', price: 159900, kind: 'service' },
    ],
    withdrawalPlanStatuses: ['PENDING_REVIEW', 'PENDING_REVIEW', 'APPROVED', 'APPROVED', 'REJECTED', 'REJECTED',
      'PAYING_INIT', 'PAYING_RETRY', 'PAID', 'PAID', 'PAID', 'PAID', 'PAY_FAILED', 'TERMINATED'],
    withdrawalWindowStart: '2026-10-10 10:00:00',
    withdrawalWindowEnd: '2026-12-22 18:00:00',
    arrearsReserve: 1000,
  },
];

// ---------------------------------------------------------------------------
// 单租户生成
// ---------------------------------------------------------------------------

function generateTenant(cfg) {
  const rng = createRng(cfg.seedLabel);
  const startTs = parseTs(cfg.start);
  const endTs = parseTs(cfg.end);
  const receivedMinTs = parseTs(cfg.receivedMin);
  const terminatedTs = parseTs(cfg.terminatedAt);
  const tenantCreatedTs = startTs;

  const tierByLevel = new Map(cfg.tierDefs.map((t) => [t.level, t]));
  const defaultRule = cfg.ruleDefs.find((r) => r.id === cfg.defaultRuleId);
  const defaultLevelRates = defaultRule.config.levelRates;
  const overrides = cfg.overrideDefs;
  const catalog = cfg.catalog;
  const vehicles = catalog.filter((c) => c.kind === 'vehicle');
  const accessories = catalog.filter((c) => c.kind === 'accessory');
  const services = catalog.filter((c) => c.kind === 'service');
  const financeUserId = cfg.users.find((u) => u.role === 'FINANCE').id;
  const operatorUserId = cfg.users.find((u) => u.role === 'OPERATOR').id;
  const adminUserId = cfg.users.find((u) => u.role === 'TENANT_ADMIN').id;

  // --- 租户、配置、账号、角色、等级、规则、覆盖、渠道 ---
  addRow('tnt_tenant', {
    id: cfg.tenantId, tenant_code: cfg.tenantCode, tenant_name: cfg.tenantName,
    logo_url: cfg.logoUrl, theme_color: cfg.themeColor, status: 'ACTIVE',
    contact_name: cfg.contactName,
    contact_phone_encrypted: encryptPii(cfg.contactPhone, `${cfg.key}-tenant-contact`),
    contact_phone_masked: maskPhone(cfg.contactPhone), delete_token: 0,
    created_at: fmt(tenantCreatedTs), updated_at: fmt(tenantCreatedTs),
  });
  addRow('tnt_tenant_setting', {
    id: cfg.settingId, tenant_id: cfg.tenantId,
    auto_approve_distributor: cfg.autoApproveDistributor,
    self_purchase_commission: cfg.selfPurchaseCommission,
    settlement_window_days: cfg.settlementWindowDays,
    max_commission_depth: cfg.maxCommissionDepth,
    withdraw_min_amount: cfg.withdrawMinAmount,
    withdraw_fee_rate_bps: cfg.withdrawFeeRateBps,
    withdraw_auto_approve_limit: cfg.withdrawAutoApproveLimit,
    delete_token: 0, created_at: fmt(tenantCreatedTs), updated_at: fmt(tenantCreatedTs),
  });

  cfg.users.forEach((u) => {
    addRow('tnt_user', {
      id: u.id, tenant_id: cfg.tenantId, account_type: 'TENANT', username: u.username,
      password_hash: DEMO_BCRYPT, status: u.status, delete_token: 0,
      created_at: fmt(tenantCreatedTs), updated_at: fmt(tenantCreatedTs),
    });
  });

  const roleIdByCode = cfg.roleIds;
  Object.entries(roleIdByCode).forEach(([roleCode, roleId]) => {
    addRow('tnt_role', {
      id: roleId, tenant_id: cfg.tenantId, role_code: roleCode, role_name: cfg.roleNames[roleCode],
      permission_codes_json: PERMISSIONS[roleCode], delete_token: 0,
      created_at: fmt(tenantCreatedTs), updated_at: fmt(tenantCreatedTs),
    });
  });
  cfg.users.forEach((u, idx) => {
    addRow('tnt_user_role', {
      id: cfg.userRoleBase + idx, tenant_id: cfg.tenantId, user_id: u.id, role_id: roleIdByCode[u.role],
      created_at: fmt(tenantCreatedTs), updated_at: fmt(tenantCreatedTs),
    });
  });

  cfg.tierDefs.forEach((t) => {
    addRow('dst_tier', {
      id: t.id, tenant_id: cfg.tenantId, tier_code: t.code, tier_name: t.name, tier_level: t.level,
      upgrade_rule_json: t.upgrade, delete_token: 0,
      created_at: fmt(tenantCreatedTs), updated_at: fmt(tenantCreatedTs),
    });
  });

  cfg.ruleDefs.forEach((r) => {
    addRow('cms_rule', {
      id: r.id, tenant_id: cfg.tenantId, rule_name: r.name, version: 1, strategy_type: r.strategy,
      rule_config_json: r.config, is_default: r.isDefault, status: r.status, delete_token: 0,
      created_at: fmt(tenantCreatedTs), updated_at: fmt(tenantCreatedTs),
    });
  });
  cfg.overrideDefs.forEach((o) => {
    addRow('cms_rule_item_override', {
      id: o.id, tenant_id: cfg.tenantId, rule_id: cfg.defaultRuleId, scope_type: o.scopeType,
      external_target_id: o.target, participate: o.participate, override_config_json: o.config,
      delete_token: 0, created_at: fmt(tenantCreatedTs), updated_at: fmt(tenantCreatedTs),
    });
  });

  const channelDefs = [
    { type: 'MALL_WEBHOOK', code: cfg.channelCode, secret: `demo-${cfg.key.toLowerCase()}-mall-secret` },
    { type: 'PAYOUT_WECHAT', code: 'WECHAT', secret: `demo-${cfg.key.toLowerCase()}-wechat-secret` },
    { type: 'PAYOUT_ALIPAY', code: 'ALIPAY', secret: `demo-${cfg.key.toLowerCase()}-alipay-secret` },
    { type: 'PAYOUT_BANK', code: 'BANK', secret: `demo-${cfg.key.toLowerCase()}-bank-secret` },
  ];
  channelDefs.forEach((c) => {
    const id = cfg.channelIds[c.type];
    addRow('int_channel_config', {
      id, tenant_id: cfg.tenantId, channel_type: c.type, channel_code: c.code,
      app_key: `${cfg.appKeyPrefix}-${c.code.toLowerCase()}`,
      secret_encrypted: encryptPii(c.secret, `${cfg.key}-channel-${id}`), status: 'ACTIVE', delete_token: 0,
      created_at: fmt(tenantCreatedTs), updated_at: fmt(tenantCreatedTs),
    });
  });

  // --- 分销商 ---
  const distributors = [];
  cfg.distributorSpecs.forEach((spec, idx) => {
    const id = cfg.distributorIdBase + idx;
    const parent = spec.parent === 0 ? null : distributors[spec.parent - 1];
    const depth = parent ? parent.depth + 1 : 0;
    const ancestorPath = parent ? `${parent.ancestorPath}${parent.id}/` : '/0/';
    const tier = tierByLevel.get(spec.tier);
    const phone = `${cfg.phonePrefix}0000${String(cfg.phoneSeqStart + idx).padStart(4, '0')}`;
    const createdAt = tenantCreatedTs + idx * 7 * HOUR + (idx % 5) * 13 * MINUTE;
    const nickname = `${cfg.distributorNamePrefix}-${cfg.storeNames[idx % cfg.storeNames.length]}-${cfg.givenNames[idx]}`;
    const dist = {
      index: idx + 1,
      id,
      tenantId: cfg.tenantId,
      distributorNo: `${cfg.key}-D${String(idx + 1).padStart(4, '0')}`,
      inviteCode: `${cfg.key}A${String(idx + 1).padStart(3, '0')}`,
      mobile: phone,
      mobileEncrypted: encryptPii(phone, `${cfg.key}-dist-${id}`),
      mobileHash: blindIndex(phone),
      mobileMasked: maskPhone(phone),
      nickname,
      parent,
      parentId: parent ? parent.id : 0,
      ancestorPath,
      depth,
      tier,
      tierId: tier.id,
      tierLevel: tier.level,
      status: spec.status,
      createdAt,
      updatedAt: createdAt,
      orders: [],
      settledSalesAmount: 0,
      settledOrderCount: 0,
      directActiveCount: 0,
    };
    distributors.push(dist);
  });
  distributors.forEach((d) => {
    d.directActiveCount = distributors.filter((c) => c.parentId === d.id && c.status === 'ACTIVE').length;
  });

  const activeDistributors = distributors.filter((d) => d.status === 'ACTIVE');
  const zeroOrderDist = distributors[cfg.zeroOrderDistributorIndex - 1];
  const frozenSet = new Set(cfg.frozenDistributorIndices.map((i) => distributors[i - 1].id));
  const terminatedSet = new Set(cfg.terminatedDistributorIndices.map((i) => distributors[i - 1].id));
  const orderEligible = distributors.filter((d) => d.status === 'ACTIVE'
    || d.status === 'FROZEN' || d.status === 'TERMINATED');
  const weightedEligible = orderEligible.filter((d) => d.id !== zeroOrderDist.id);

  // --- 订单、订单行、归因快照 ---
  const orderStatuses = [];
  for (const [status, count] of Object.entries(cfg.statusCounts)) {
    for (let i = 0; i < count; i++) orderStatuses.push(status);
  }
  if (orderStatuses.length !== cfg.orderCount) {
    throw new Error(`${cfg.key} status counts mismatch: ${orderStatuses.length} vs ${cfg.orderCount}`);
  }
  const shuffledStatuses = rng.shuffle(orderStatuses);

  const nonActiveOrderDists = orderEligible.filter((d) => d.status !== 'ACTIVE');
  const activeOrderDists = weightedEligible.filter((d) => d.status === 'ACTIVE');
  const activeWeights = activeOrderDists.map((d) => {
    if (d.depth === 0) return 2;
    if (cfg.maxCommissionDepth === 3 && d.depth === 2) return 8;
    return 5;
  });
  const orderDistributors = new Array(cfg.orderCount).fill(null);
  const usedOrderSlots = new Set();
  const settledSlots = shuffledStatuses
    .map((status, idx) => (status === 'SETTLED' ? idx : -1))
    .filter((idx) => idx >= 0);
  let settledCursor = 0;
  nonActiveOrderDists.forEach((d) => {
    for (let k = 0; k < 2; k++) {
      while (settledCursor < settledSlots.length && usedOrderSlots.has(settledSlots[settledCursor])) {
        settledCursor++;
      }
      if (settledCursor >= settledSlots.length) {
        throw new Error(`${cfg.key} not enough SETTLED slots for non-active distributors`);
      }
      const slot = settledSlots[settledCursor++];
      orderDistributors[slot] = d;
      usedOrderSlots.add(slot);
    }
  });
  const freeSlots = [];
  for (let i = 0; i < cfg.orderCount; i++) {
    if (!usedOrderSlots.has(i)) freeSlots.push(i);
  }
  if (freeSlots.length < activeOrderDists.length) {
    throw new Error(`${cfg.key} not enough order slots for active distributors`);
  }
  let freeCursor = 0;
  activeOrderDists.forEach((d) => {
    orderDistributors[freeSlots[freeCursor++]] = d;
  });
  while (freeCursor < freeSlots.length) {
    orderDistributors[freeSlots[freeCursor++]] = rng.weighted(activeOrderDists, activeWeights);
  }

  const orders = [];
  let orderItemSeq = 0;

  function buildOrderItems(order, itemsSpec) {
    const items = [];
    itemsSpec.forEach((spec, idx) => {
      const sku = spec.sku;
      const qty = spec.qty;
      const item = {
        id: cfg.orderItemIdBase + orderItemSeq++,
        tenantId: cfg.tenantId,
        orderId: order.id,
        externalItemId: `${cfg.key}-O${String(order.seq).padStart(4, '0')}-I${idx + 1}`,
        sku,
        quantity: qty,
        paidAmount: sku.price * qty,
        commissionableAmount: sku.price * qty,
        refundedQuantity: 0,
        refundedAmount: 0,
        createdAt: order.paidAt,
        updatedAt: order.paidAt,
      };
      items.push(item);
    });
    return items;
  }

  function pickItems() {
    const roll = rng.next();
    const chosen = [];
    if (roll < 0.70) {
      chosen.push({ sku: rng.pick(vehicles), qty: 1 });
      const addRoll = rng.next();
      if (addRoll < 0.28) {
        chosen.push({ sku: rng.pick(accessories), qty: rng.chance(0.25) ? 2 : 1 });
      } else if (addRoll < 0.45) {
        chosen.push({ sku: rng.pick(accessories), qty: 1 });
        chosen.push({ sku: rng.pick(services), qty: 1 });
      }
    } else if (roll < 0.90) {
      const pool = rng.shuffle(accessories);
      const n = rng.chance(0.35) ? 2 : 1;
      for (let i = 0; i < n; i++) chosen.push({ sku: pool[i], qty: rng.chance(0.25) ? 2 : 1 });
    } else {
      const pool = rng.shuffle(services);
      const n = rng.chance(0.4) ? 2 : 1;
      for (let i = 0; i < n; i++) chosen.push({ sku: pool[i], qty: rng.chance(0.3) ? 2 : 1 });
    }
    return chosen;
  }

  for (let i = 0; i < cfg.orderCount; i++) {
    const seq = i + 1;
    const direct = orderDistributors[i];
    const baseStatus = shuffledStatuses[i];
    const itemsSpec = pickItems();
    const items = [];
    const freight = itemsSpec.some((s) => s.sku.kind === 'vehicle') ? 0
      : (rng.chance(0.15) ? rng.pick([1500, 2000, 2500, 3000]) : 0);
    const isSelfPurchase = rng.chance(0.05) ? 1 : 0;

    const order = {
      seq,
      id: cfg.orderIdBase + i,
      tenantId: cfg.tenantId,
      orderNo: `DMO${cfg.tenantId}-${String(seq).padStart(4, '0')}`,
      externalOrderNo: `EXT-${cfg.key}-${String(seq).padStart(4, '0')}`,
      channelCode: cfg.channelCode,
      distributorId: direct.id,
      buyerExternalId: `${cfg.key}-BUYER-${String(seq).padStart(4, '0')}`,
      isSelfPurchase,
      freightAmount: freight,
      baseStatus,
      orderStatus: baseStatus === 'RECEIVED_BASE' ? 'RECEIVED' : baseStatus,
      settlementHold: 0,
      refundedAmount: 0,
      items,
      itemsSpec,
      direct,
      reverse: null,
      commissionRecords: [],
      paidAt: 0,
      shippedAt: null,
      receivedAt: null,
      expectedSettleAt: null,
      settledAt: null,
      closedAt: null,
      updatedAt: 0,
      createdAt: 0,
    };
    order.paidAt = 0;
    orders.push(order);
  }

  // 反向单分配：按 baseStatus 选出目标订单
  const receivedBaseOrders = orders.filter((o) => o.baseStatus === 'RECEIVED_BASE' && o.direct.status === 'ACTIVE');
  const settledOrdersForReverse = orders.filter((o) => o.baseStatus === 'SETTLED' && o.direct.status === 'ACTIVE');
  if (receivedBaseOrders.length < cfg.reverseCounts.FULL + cfg.reverseCounts.PARTIAL_RECEIVED
      + cfg.reverseCounts.CLOSED + cfg.reverseCounts.PROCESSING) {
    throw new Error(`${cfg.key} not enough RECEIVED orders for reverses`);
  }
  let cursor = 0;
  const fullOrders = receivedBaseOrders.slice(cursor, cursor += cfg.reverseCounts.FULL);
  const fullIds = new Set(fullOrders.map((o) => o.id));
  const remainingReceived = receivedBaseOrders.filter((o) => !fullIds.has(o.id));
  const partialReceivedOrders = remainingReceived
    .filter((o) => o.itemsSpec.length >= 2)
    .slice(0, cfg.reverseCounts.PARTIAL_RECEIVED);
  const usedReceivedIds = new Set([...fullIds, ...partialReceivedOrders.map((o) => o.id)]);
  const restReceived = remainingReceived.filter((o) => !usedReceivedIds.has(o.id));
  const closedReverseOrders = restReceived.slice(0, cfg.reverseCounts.CLOSED);
  const processingOrders = restReceived.slice(cfg.reverseCounts.CLOSED,
    cfg.reverseCounts.CLOSED + cfg.reverseCounts.PROCESSING);
  if (partialReceivedOrders.length < cfg.reverseCounts.PARTIAL_RECEIVED
      || processingOrders.length < cfg.reverseCounts.PROCESSING) {
    throw new Error(`${cfg.key} not enough RECEIVED orders for reverse allocation`);
  }

  // 已结算部分退款订单：优先选多 SKU 且含整车的订单，便于制造较大冲正与欠款场景
  const partialSettledCandidates = settledOrdersForReverse
    .filter((o) => o.itemsSpec.length >= 2 && o.itemsSpec.some((s) => s.sku.kind === 'vehicle'));
  const partialSettledOrders = partialSettledCandidates.slice(0, cfg.reverseCounts.PARTIAL_SETTLED);
  if (partialSettledOrders.length < cfg.reverseCounts.PARTIAL_SETTLED) {
    throw new Error(`${cfg.key} not enough multi-SKU settled orders for partial refunds`);
  }

  const fullSet = new Set(fullOrders.map((o) => o.id));
  const partialReceivedSet = new Set(partialReceivedOrders.map((o) => o.id));
  const closedReverseSet = new Set(closedReverseOrders.map((o) => o.id));
  const processingSet = new Set(processingOrders.map((o) => o.id));
  const partialSettledSet = new Set(partialSettledOrders.map((o) => o.id));

  // 为每个订单分配时间线
  orders.forEach((order) => {
    const earlyOnly = order.direct.status !== 'ACTIVE';
    let paidAt;
    let shippedAt = null;
    let receivedAt = null;
    let expectedSettleAt = null;
    let settledAt = null;
    let closedAt = null;

    if (fullSet.has(order.id)) {
      // 未结算全额退款 → 最终 CLOSED
      const receiveUpper = endTs - 30 * DAY;
      receivedAt = roundToMinute(randTs(rng, startTs + 20 * DAY, receiveUpper));
      shippedAt = receivedAt - rng.int(1, 3) * DAY;
      paidAt = shippedAt - rng.int(1, 2) * DAY - rng.int(0, 600) * MINUTE;
      expectedSettleAt = receivedAt + cfg.settlementWindowDays * DAY;
    } else if (partialReceivedSet.has(order.id)) {
      receivedAt = roundToMinute(randTs(rng, receivedMinTs, endTs - 2 * DAY));
      shippedAt = receivedAt - rng.int(1, 2) * DAY;
      paidAt = shippedAt - rng.int(1, 2) * DAY - rng.int(0, 600) * MINUTE;
      expectedSettleAt = receivedAt + cfg.settlementWindowDays * DAY;
    } else if (closedReverseSet.has(order.id)) {
      receivedAt = roundToMinute(randTs(rng, receivedMinTs, endTs - 2 * DAY));
      shippedAt = receivedAt - rng.int(1, 2) * DAY;
      paidAt = shippedAt - rng.int(1, 2) * DAY - rng.int(0, 600) * MINUTE;
      expectedSettleAt = receivedAt + cfg.settlementWindowDays * DAY;
    } else if (processingSet.has(order.id)) {
      receivedAt = roundToMinute(randTs(rng, receivedMinTs, endTs - 1 * DAY));
      shippedAt = receivedAt - rng.int(1, 2) * DAY;
      paidAt = shippedAt - rng.int(1, 2) * DAY - rng.int(0, 600) * MINUTE;
      expectedSettleAt = receivedAt + cfg.settlementWindowDays * DAY;
    } else if (partialSettledSet.has(order.id)) {
      const paidMax = endTs - (cfg.settlementWindowDays + 25) * DAY;
      paidAt = roundToMinute(randTs(rng, startTs + 5 * DAY, paidMax));
      shippedAt = paidAt + rng.int(1, 2) * DAY + rng.int(0, 600) * MINUTE;
      receivedAt = shippedAt + rng.int(1, 3) * DAY + rng.int(0, 600) * MINUTE;
      expectedSettleAt = receivedAt + cfg.settlementWindowDays * DAY;
      settledAt = expectedSettleAt + rng.int(0, 240) * MINUTE;
    } else if (order.baseStatus === 'SETTLED') {
      const paidMax = endTs - (cfg.settlementWindowDays + 12) * DAY;
      if (earlyOnly) {
        paidAt = roundToMinute(randTs(rng, startTs + 5 * DAY, startTs + 45 * DAY));
      } else {
        paidAt = roundToMinute(randTs(rng, startTs, paidMax));
      }
      shippedAt = paidAt + rng.int(1, 2) * DAY + rng.int(0, 600) * MINUTE;
      receivedAt = shippedAt + rng.int(1, 3) * DAY + rng.int(0, 600) * MINUTE;
      expectedSettleAt = receivedAt + cfg.settlementWindowDays * DAY;
      settledAt = expectedSettleAt + rng.int(0, 240) * MINUTE;
      if (settledAt > endTs) settledAt = endTs - rng.int(1, 60) * MINUTE;
    } else if (order.baseStatus === 'RECEIVED_BASE') {
      receivedAt = roundToMinute(randTs(rng, receivedMinTs, endTs - 6 * HOUR));
      shippedAt = receivedAt - rng.int(1, 2) * DAY;
      paidAt = shippedAt - rng.int(1, 2) * DAY - rng.int(0, 600) * MINUTE;
      expectedSettleAt = receivedAt + cfg.settlementWindowDays * DAY;
    } else if (order.baseStatus === 'SHIPPED') {
      paidAt = roundToMinute(randTs(rng, endTs - 12 * DAY, endTs - 4 * DAY));
      shippedAt = paidAt + rng.int(1, 2) * DAY + rng.int(0, 600) * MINUTE;
      if (shippedAt > endTs - HOUR) shippedAt = endTs - 2 * HOUR;
    } else if (order.baseStatus === 'PAID') {
      paidAt = roundToMinute(randTs(rng, endTs - 8 * DAY, endTs - 12 * HOUR));
    } else {
      throw new Error(`Unknown base status: ${order.baseStatus}`);
    }
    if (earlyOnly && paidAt > startTs + 75 * DAY) {
      paidAt = roundToMinute(randTs(rng, startTs + 2 * DAY, startTs + 60 * DAY));
      if (shippedAt !== null) {
        shippedAt = paidAt + rng.int(1, 2) * DAY;
        receivedAt = shippedAt + rng.int(1, 3) * DAY;
        expectedSettleAt = receivedAt + cfg.settlementWindowDays * DAY;
        settledAt = expectedSettleAt + rng.int(0, 120) * MINUTE;
      }
    }

    order.paidAt = paidAt;
    order.shippedAt = shippedAt;
    order.receivedAt = receivedAt;
    order.expectedSettleAt = expectedSettleAt;
    order.settledAt = settledAt;
    order.closedAt = closedAt;
    order.createdAt = paidAt;
    order.updatedAt = settledAt || receivedAt || shippedAt || paidAt;

    order.items = buildOrderItems(order, order.itemsSpec);
    const commissionable = order.items.reduce((sum, it) => sum + it.commissionableAmount, 0);
    order.totalPaidAmount = commissionable + order.freightAmount;
    order.commissionableAmount = commissionable;

    // 归因链：直推 level 0，逐级向上
    const chain = [];
    let node = order.direct;
    let level = 0;
    while (node) {
      chain.push({
        distributorId: node.id,
        level,
        tierId: node.tierId,
        tierLevel: node.tierLevel,
        status: 'ACTIVE',
      });
      node = node.parent;
      level++;
    }
    order.chain = chain;
    order.directDistributor = order.direct;
  });

  // --- 分润记录 ---
  let commissionSeq = 0;
  const commissionRecords = [];
  const recordsByItem = new Map();
  const recordsByOrder = new Map();

  function resolveRatesForItem(item) {
    const skuOverride = overrides.find((o) => o.scopeType === 'SKU' && o.target === item.sku.skuId);
    if (skuOverride) {
      if (!skuOverride.participate) return null;
      return skuOverride.config.levelRates;
    }
    const catOverride = overrides.find((o) => o.scopeType === 'CATEGORY' && o.target === item.sku.categoryId);
    if (catOverride) {
      if (!catOverride.participate) return null;
      return catOverride.config.levelRates;
    }
    return defaultLevelRates;
  }

  orders.forEach((order) => {
    const orderRecords = [];
    order.items.forEach((item) => {
      const rates = resolveRatesForItem(item);
      if (!rates) return;
      const startIndex = (order.isSelfPurchase && !cfg.selfPurchaseCommission) ? 1 : 0;
      if (startIndex >= order.chain.length) return;
      const endIndex = Math.min(order.chain.length, startIndex + cfg.maxCommissionDepth);
      for (let i = startIndex; i < endIndex; i++) {
        const node = order.chain[i];
        const depth = i - startIndex + 1;
        const rate = rates[depth] || 0;
        const amount = mulDivFloor(item.commissionableAmount, rate, 10000);
        if (amount <= 0) continue;
        const record = {
          id: cfg.commissionIdBase + commissionSeq++,
          tenantId: cfg.tenantId,
          orderId: order.id,
          orderItemId: item.id,
          beneficiaryId: node.distributorId,
          commissionType: depth === 1 ? 'DIRECT' : 'INDIRECT',
          depthLevel: depth,
          commissionableAmount: item.commissionableAmount,
          rateBps: rate,
          commissionAmount: amount,
          reversedAmount: 0,
          status: 'PENDING',
          settledAt: null,
          reversedAt: null,
          createdAt: order.paidAt,
          updatedAt: order.paidAt,
          order,
          item,
        };
        commissionRecords.push(record);
        orderRecords.push(record);
        if (!recordsByItem.has(item.id)) recordsByItem.set(item.id, []);
        recordsByItem.get(item.id).push(record);
      }
    });
    recordsByOrder.set(order.id, orderRecords);
  });

  // --- 逆向单 ---
  const reverses = [];
  let reverseSeq = 0;
  let reversalSeq = 0;
  const reversals = [];

  function allocateWholeOrder(order, totalRefund) {
    const candidates = order.items
      .map((it) => ({ item: it, remaining: it.commissionableAmount - it.refundedAmount }))
      .filter((c) => c.remaining > 0)
      .sort((a, b) => a.item.id - b.item.id);
    const totalRemaining = candidates.reduce((s, c) => s + c.remaining, 0);
    if (totalRefund > totalRemaining) throw new Error('refund exceeds remaining');
    const allocated = candidates.map((c) => Math.floor((totalRefund * c.remaining) / totalRemaining));
    let delta = totalRefund - allocated.reduce((s, v) => s + v, 0);
    const tailOrder = candidates.map((c, i) => i).sort((a, b) => {
      const diff = candidates[b].remaining - candidates[a].remaining;
      if (diff !== 0) return diff;
      return candidates[a].item.id - candidates[b].item.id;
    });
    for (const idx of tailOrder) {
      if (delta === 0) break;
      const space = candidates[idx].remaining - allocated[idx];
      const extra = Math.min(delta, space);
      allocated[idx] += extra;
      delta -= extra;
    }
    if (delta !== 0) throw new Error('allocation failed to conserve total');
    return candidates
      .map((c, i) => ({ item: c.item, refundAmount: allocated[i], refundQuantity: 0 }))
      .filter((a) => a.refundAmount > 0)
      .map((a) => ({
        orderItemId: a.item.id,
        refundAmount: a.refundAmount,
        refundQuantity: 0,
        cumRefundedAmount: a.item.refundedAmount + a.refundAmount,
        itemCommissionableAmount: a.item.commissionableAmount,
      }));
  }

  function buildAllocations(order, reverseKind) {
    if (reverseKind === 'FULL') {
      const total = order.commissionableAmount;
      const hasDetail = reverseSeq % 2 === 0;
      if (hasDetail) {
        return {
          hasItemDetail: 1,
          refundAmount: total,
          allocations: order.items.map((it) => ({
            orderItemId: it.id,
            refundAmount: it.commissionableAmount,
            refundQuantity: it.quantity,
            cumRefundedAmount: it.refundedAmount + it.commissionableAmount,
            itemCommissionableAmount: it.commissionableAmount,
          })),
          requested: order.items.map((it) => ({
            orderItemId: it.id, refundAmount: it.commissionableAmount, refundQuantity: it.quantity,
          })),
        };
      }
      const allocations = allocateWholeOrder(order, total);
      return { hasItemDetail: 0, refundAmount: total, allocations, requested: null };
    }
    if (reverseKind === 'PARTIAL') {
      const hasDetail = reverseSeq % 2 === 1;
      if (hasDetail) {
        // 选一个订单行退款：优先非整车行，其次首个订单行
        const target = order.items.find((it) => it.sku.kind !== 'vehicle') || order.items[0];
        const fully = reverseSeq % 4 === 3;
        const refundAmount = fully ? target.commissionableAmount : mulDivFloor(target.commissionableAmount, 40, 100);
        const refundQuantity = fully ? target.quantity : 1;
        return {
          hasItemDetail: 1,
          refundAmount,
          allocations: [{
            orderItemId: target.id,
            refundAmount,
            refundQuantity,
            cumRefundedAmount: target.refundedAmount + refundAmount,
            itemCommissionableAmount: target.commissionableAmount,
          }],
          requested: [{ orderItemId: target.id, refundAmount, refundQuantity }],
        };
      }
      // 无明细：整单按比例退款（30%/50%），确保至少退到某个订单行
      const pct = reverseSeq % 4 === 0 ? 30 : 50;
      const total = mulDivFloor(order.commissionableAmount, pct, 100);
      const allocations = allocateWholeOrder(order, total);
      return { hasItemDetail: 0, refundAmount: total, allocations, requested: null };
    }
    return null;
  }

  function applyReverse(order, reverseKind) {
    reverseSeq++;
    const reverseId = cfg.reverseIdBase + reverseSeq - 1;
    const reverseNo = `REV${cfg.tenantId}-${String(reverseSeq).padStart(4, '0')}`;
    const externalReverseNo = `EXT-REV${cfg.key}-${String(reverseSeq).padStart(4, '0')}`;
    const reverseType = reverseSeq % 2 === 0 ? 'REFUND_ONLY' : 'RETURN_REFUND';

    let appliedAt;
    let refundedAt = null;
    let closedAt = null;
    let status;
    let hasItemDetail = 0;
    let itemsJson = null;
    let refundAmount = 0;
    let allocations = [];

    if (reverseKind === 'FULL') {
      const built = buildAllocations(order, 'FULL');
      appliedAt = order.receivedAt + rng.int(4, 30) * HOUR;
      refundedAt = appliedAt + rng.int(2, 20) * HOUR;
      if (refundedAt > endTs) refundedAt = endTs - HOUR;
      status = 'REFUNDED';
      hasItemDetail = built.hasItemDetail;
      refundAmount = built.refundAmount;
      allocations = built.allocations;
      itemsJson = allocations;
    } else if (reverseKind === 'PARTIAL') {
      const built = buildAllocations(order, 'PARTIAL');
      if (order.settledAt) {
        appliedAt = order.settledAt + rng.int(15, 40) * DAY;
        if (appliedAt > endTs - 2 * DAY) appliedAt = endTs - 3 * DAY;
      } else {
        appliedAt = order.receivedAt + rng.int(6, 24) * HOUR;
        if (appliedAt > endTs - 2 * HOUR) appliedAt = endTs - 3 * HOUR;
      }
      refundedAt = appliedAt + rng.int(2, 16) * HOUR;
      if (refundedAt > endTs) refundedAt = endTs - 30 * MINUTE;
      status = 'REFUNDED';
      hasItemDetail = built.hasItemDetail;
      refundAmount = built.refundAmount;
      allocations = built.allocations;
      itemsJson = allocations;
    } else if (reverseKind === 'CLOSED') {
      appliedAt = order.receivedAt + rng.int(4, 20) * HOUR;
      closedAt = appliedAt + rng.int(6, 30) * HOUR;
      if (closedAt > endTs) closedAt = endTs - HOUR;
      status = 'CLOSED';
      hasItemDetail = reverseSeq % 2 === 0 ? 1 : 0;
      refundAmount = mulDivFloor(order.commissionableAmount, 25, 100);
      if (hasItemDetail) {
        const target = order.items[0];
        itemsJson = [{ orderItemId: target.id, refundAmount, refundQuantity: 0 }];
      }
    } else if (reverseKind === 'PROCESSING') {
      appliedAt = endTs - rng.int(2, 20) * HOUR;
      status = 'PROCESSING';
      hasItemDetail = reverseSeq % 2 === 0 ? 1 : 0;
      refundAmount = mulDivFloor(order.commissionableAmount, 35, 100);
      if (hasItemDetail) {
        const target = order.items[0];
        itemsJson = [{ orderItemId: target.id, refundAmount, refundQuantity: 0 }];
      }
      order.settlementHold = 1;
    }

    const reverse = {
      id: reverseId,
      tenantId: cfg.tenantId,
      reverseNo,
      externalReverseNo,
      orderId: order.id,
      reverseType,
      status,
      refundAmount,
      hasItemDetail,
      itemsJson,
      appliedAt,
      refundedAt,
      closedAt,
      createdAt: appliedAt,
      updatedAt: closedAt || refundedAt || appliedAt,
      kind: reverseKind,
      order,
      allocations,
    };
    reverses.push(reverse);
    order.reverse = reverse;

    if (status === 'REFUNDED') {
      // 更新订单行与订单
      allocations.forEach((alloc) => {
        const item = order.items.find((it) => it.id === alloc.orderItemId);
        item.refundedAmount += alloc.refundAmount;
        if (hasItemDetail && alloc.refundQuantity > 0) {
          item.refundedQuantity += alloc.refundQuantity;
        }
        item.updatedAt = Math.max(item.updatedAt, refundedAt);
      });
      order.refundedAmount += refundAmount;

      // 冲正计算（复刻 CommissionReversalCalculator）
      allocations.forEach((alloc) => {
        const item = order.items.find((it) => it.id === alloc.orderItemId);
        const fullyRefunded = alloc.cumRefundedAmount === item.commissionableAmount;
        const itemRecords = recordsByItem.get(item.id) || [];
        itemRecords.forEach((record) => {
          if (record.status === 'FULLY_REVERSED') return;
          const remaining = record.commissionAmount - record.reversedAmount;
          if (remaining <= 0) return;
          const reversal = fullyRefunded
            ? remaining
            : Math.min(mulDivFloor(record.commissionAmount, alloc.refundAmount, item.commissionableAmount), remaining);
          if (reversal <= 0) return;
          const sourceStatus = record.status === 'PENDING' ? 'FROZEN' : 'SETTLED';
          const reversalRow = {
            id: cfg.reversalIdBase + reversalSeq++,
            tenantId: cfg.tenantId,
            reverseOrderId: reverse.id,
            orderId: order.id,
            orderItemId: item.id,
            commissionRecordId: record.id,
            beneficiaryDistributorId: record.beneficiaryId,
            reversalAmount: reversal,
            sourceStatus,
            createdAt: refundedAt,
            updatedAt: refundedAt,
            reverse,
          };
          reversals.push(reversalRow);
          record.reversedAmount += reversal;
          record.updatedAt = refundedAt;
          if (record.reversedAmount >= record.commissionAmount) {
            record.status = 'FULLY_REVERSED';
            record.reversedAt = refundedAt;
          }
        });
      });

      // 订单状态推进
      if (order.orderStatus === 'RECEIVED') {
        order.settlementHold = 0;
        if (order.refundedAmount === order.commissionableAmount) {
          order.orderStatus = 'CLOSED';
          order.closedAt = refundedAt;
        }
      }
      order.updatedAt = Math.max(order.updatedAt, refundedAt);
    } else if (status === 'CLOSED') {
      if (order.orderStatus === 'RECEIVED') order.settlementHold = 0;
      order.updatedAt = Math.max(order.updatedAt, closedAt);
    } else if (status === 'PROCESSING') {
      order.updatedAt = Math.max(order.updatedAt, appliedAt);
    }
  }

  fullOrders.forEach((o) => applyReverse(o, 'FULL'));
  partialReceivedOrders.forEach((o) => applyReverse(o, 'PARTIAL'));
  closedReverseOrders.forEach((o) => applyReverse(o, 'CLOSED'));
  processingOrders.forEach((o) => applyReverse(o, 'PROCESSING'));

  // 先结算 SETTLED 订单的 PENDING 分润（结算发生在订单 settled_at 时刻）
  commissionRecords.forEach((record) => {
    const order = record.order;
    if (order.orderStatus !== 'SETTLED') return;
    if (record.status !== 'PENDING') {
      throw new Error(`${cfg.key} settled order record is not PENDING before settle: ${record.id}`);
    }
    record.settledEventAmount = record.commissionAmount;
    record.status = 'SETTLED';
    record.settledAt = order.settledAt;
    record.updatedAt = Math.max(record.updatedAt, order.settledAt);
  });
  // 已结算订单的部分退款发生在结算之后，冲正来源为 SETTLED
  partialSettledOrders.forEach((o) => applyReverse(o, 'PARTIAL'));

  // 写订单/订单行/快照/逆向单/分润/冲正
  orders.forEach((order) => {
    addRow('ord_distribution_order', {
      id: order.id, tenant_id: cfg.tenantId, order_no: order.orderNo,
      external_order_no: order.externalOrderNo, channel_code: order.channelCode,
      distributor_id: order.distributorId, buyer_external_id: order.buyerExternalId,
      is_self_purchase: order.isSelfPurchase, total_paid_amount: order.totalPaidAmount,
      freight_amount: order.freightAmount, commissionable_amount: order.commissionableAmount,
      refunded_amount: order.refundedAmount, order_status: order.orderStatus,
      settlement_hold: order.settlementHold, paid_at: fmt(order.paidAt),
      shipped_at: order.shippedAt ? fmt(order.shippedAt) : null,
      received_at: order.receivedAt ? fmt(order.receivedAt) : null,
      expected_settle_at: order.expectedSettleAt ? fmt(order.expectedSettleAt) : null,
      settled_at: order.settledAt ? fmt(order.settledAt) : null,
      closed_at: order.closedAt ? fmt(order.closedAt) : null,
      created_at: fmt(order.createdAt), updated_at: fmt(order.updatedAt),
    });
    order.items.forEach((item) => {
      addRow('ord_order_item', {
        id: item.id, tenant_id: cfg.tenantId, order_id: order.id, external_item_id: item.externalItemId,
        external_sku_id: item.sku.skuId, external_category_id: item.sku.categoryId, sku_name: item.sku.name,
        quantity: item.quantity, paid_amount: item.paidAmount,
        commissionable_amount: item.commissionableAmount, refunded_quantity: item.refundedQuantity,
        refunded_amount: item.refundedAmount, created_at: fmt(item.createdAt), updated_at: fmt(item.updatedAt),
      });
    });
    addRow('ord_attribution_snapshot', {
      id: cfg.snapshotIdBase + (order.seq - 1), tenant_id: cfg.tenantId, order_id: order.id,
      direct_distributor_id: order.distributorId,
      self_purchase_enabled: cfg.selfPurchaseCommission,
      rule_version: `R${cfg.defaultRuleId}-v1`,
      chain_json: order.chain, created_at: fmt(order.paidAt), updated_at: fmt(order.paidAt),
    });
  });

  reverses.forEach((r) => {
    addRow('ord_reverse_order', {
      id: r.id, tenant_id: cfg.tenantId, reverse_no: r.reverseNo, external_reverse_no: r.externalReverseNo,
      order_id: r.orderId, reverse_type: r.reverseType, status: r.status, refund_amount: r.refundAmount,
      has_item_detail: r.hasItemDetail, items_json: r.itemsJson, applied_at: fmt(r.appliedAt),
      refunded_at: r.refundedAt ? fmt(r.refundedAt) : null,
      closed_at: r.closedAt ? fmt(r.closedAt) : null, created_at: fmt(r.createdAt), updated_at: fmt(r.updatedAt),
    });
  });

  commissionRecords.forEach((record) => {
    addRow('cms_commission_record', {
      id: record.id, tenant_id: cfg.tenantId, order_id: record.orderId, order_item_id: record.orderItemId,
      beneficiary_distributor_id: record.beneficiaryId, commission_type: record.commissionType,
      depth_level: record.depthLevel, commissionable_amount: record.commissionableAmount,
      rate_bps: record.rateBps, commission_amount: record.commissionAmount,
      reversed_amount: record.reversedAmount, status: record.status,
      settled_at: record.settledAt ? fmt(record.settledAt) : null,
      reversed_at: record.reversedAt ? fmt(record.reversedAt) : null,
      created_at: fmt(record.createdAt), updated_at: fmt(record.updatedAt),
    });
  });
  reversals.forEach((rv) => {
    addRow('cms_commission_reversal', {
      id: rv.id, tenant_id: cfg.tenantId, reverse_order_id: rv.reverseOrderId, order_id: rv.orderId,
      order_item_id: rv.orderItemId, commission_record_id: rv.commissionRecordId,
      beneficiary_distributor_id: rv.beneficiaryDistributorId, reversal_amount: rv.reversalAmount,
      source_status: rv.sourceStatus, created_at: fmt(rv.createdAt), updated_at: fmt(rv.updatedAt),
    });
  });

  // --- 结算事件与提现规划 ---
  const eventsByDistributor = new Map();
  function pushEvent(distributorId, event) {
    if (!eventsByDistributor.has(distributorId)) eventsByDistributor.set(distributorId, []);
    eventsByDistributor.get(distributorId).push(event);
  }

  // 分润冻结
  commissionRecords.forEach((record) => {
    pushEvent(record.beneficiaryId, {
      type: 'COMM_FREEZE', time: record.createdAt, seq: record.id,
      amount: record.commissionAmount, bizNo: record.order.orderNo,
      bizKey: `COMM_CALC:${record.id}`, record,
    });
  });
  // 分润结算（订单 SETTLED 时净额 = commissionAmount - 结算前已冲正；本种子无结算前冲正）
  commissionRecords.forEach((record) => {
    if (record.settledEventAmount == null) return;
    pushEvent(record.beneficiaryId, {
      type: 'COMM_SETTLE', time: record.settledAt, seq: record.id,
      amount: record.settledEventAmount, bizNo: record.order.orderNo,
      bizKey: `COMM_SETTLE:${record.id}`, record,
    });
  });
  // 分润冲正
  reversals.forEach((rv) => {
    pushEvent(rv.beneficiaryDistributorId, {
      type: rv.sourceStatus === 'FROZEN' ? 'COMM_REV_FROZEN' : 'COMM_REV_SETTLED',
      time: rv.createdAt, seq: rv.id, amount: rv.reversalAmount, bizNo: rv.reverse.reverseNo,
      bizKey: `COMM_REV:${rv.id}`, reversal: rv,
    });
  });

  // 账户与事件时间线（先不含提现）
  function buildTimeline(distributorId, events) {
    const sorted = events.slice().sort((a, b) => (a.time - b.time) || (a.seq - b.seq));
    const balances = { FROZEN: 0, WITHDRAWABLE: 0, PENDING_WITHDRAW: 0, ARREARS: 0 };
    const timeline = [];
    sorted.forEach((ev) => {
      if (ev.type === 'COMM_FREEZE') {
        balances.FROZEN += ev.amount;
      } else if (ev.type === 'COMM_SETTLE') {
        balances.FROZEN -= ev.amount;
        const offset = Math.min(balances.ARREARS, ev.amount);
        balances.ARREARS -= offset;
        balances.WITHDRAWABLE += ev.amount - offset;
      } else if (ev.type === 'COMM_REV_FROZEN') {
        balances.FROZEN -= ev.amount;
      } else if (ev.type === 'COMM_REV_SETTLED') {
        const deduct = Math.min(balances.WITHDRAWABLE, ev.amount);
        balances.WITHDRAWABLE -= deduct;
        balances.ARREARS += ev.amount - deduct;
      }
      timeline.push({
        time: ev.time, seq: ev.seq,
        withdrawable: balances.WITHDRAWABLE,
        frozen: balances.FROZEN,
        arrears: balances.ARREARS,
      });
    });
    return timeline;
  }

  function balanceAt(timeline, time) {
    let result = 0;
    for (const snap of timeline) {
      if (snap.time <= time) result = snap.withdrawable;
      else break;
    }
    return result;
  }

  // 选取可提现的 ACTIVE 分销商（有订单）
  const usableActive = activeDistributors
    .filter((d) => d.id !== zeroOrderDist.id)
    .sort((a, b) => a.id - b.id);

  // 欠款场景：选一个已结算部分退款订单，找其受益分销商 + 后续结算事件
  const arrearsReverse = reverses.find((r) => r.kind === 'PARTIAL' && r.order.settledAt
    && r.refundedAt && r.allocations.some((a) => {
      const item = r.order.items.find((it) => it.id === a.orderItemId);
      return item && item.sku.kind === 'vehicle';
    }));
  if (!arrearsReverse) throw new Error(`${cfg.key} no suitable partial settled reverse for arrears scenario`);
  const arrearsCandidates = reversals
    .filter((rv) => rv.reverseOrderId === arrearsReverse.id)
    .map((rv) => rv.beneficiaryDistributorId)
    .filter((id, idx, arr) => arr.indexOf(id) === idx)
    .map((id) => distributors.find((d) => d.id === id))
    .filter((d) => d && d.status === 'ACTIVE' && d.id !== zeroOrderDist.id);
  let arrearsDist = null;
  for (const cand of arrearsCandidates) {
    const events = eventsByDistributor.get(cand.id) || [];
    const laterSettle = events.some((ev) => ev.type === 'COMM_SETTLE' && ev.time > arrearsReverse.refundedAt);
    if (laterSettle) {
      arrearsDist = cand;
      break;
    }
  }
  if (!arrearsDist) throw new Error(`${cfg.key} no arrears beneficiary with later settlement`);
  const arrearsReversalAmount = reversals
    .filter((rv) => rv.reverseOrderId === arrearsReverse.id && rv.beneficiaryDistributorId === arrearsDist.id)
    .reduce((s, rv) => s + rv.reversalAmount, 0);

  // 规划提现（普通计划 + 欠款抽干计划）
  const plans = [];
  const planDists = usableActive.slice();
  if (!planDists.includes(arrearsDist)) {
    throw new Error(`${cfg.key} arrears distributor not in usable active set`);
  }
  // 欠款分销商优先占一个 PAID 计划名额
  const remainingDists = planDists.filter((d) => d.id !== arrearsDist.id);
  const statuses = cfg.withdrawalPlanStatuses.slice();
  const firstPaidIdx = statuses.indexOf('PAID');
  if (firstPaidIdx < 0) throw new Error(`${cfg.key} withdrawal plans require a PAID plan`);
  const distList = new Array(statuses.length).fill(null);
  distList[firstPaidIdx] = arrearsDist;
  let distCursor = 0;
  for (let i = 0; i < statuses.length; i++) {
    if (i === firstPaidIdx) continue;
    distList[i] = remainingDists[distCursor++];
  }
  if (distCursor > remainingDists.length) {
    throw new Error(`${cfg.key} not enough distributors for withdrawal plans`);
  }
  const planStart = parseTs(cfg.withdrawalWindowStart);
  const planEnd = parseTs(cfg.withdrawalWindowEnd);
  statuses.forEach((status, idx) => {
    const dist = distList[idx];
    const t = roundToMinute(randTs(rng, planStart, planEnd));
    plans.push({ status, dist, applyTime: t, seq: idx + 1 });
  });
  // 欠款分销商的 PAID 计划必须在冲正前完成
  const arrearsPlan = plans.find((p) => p.dist.id === arrearsDist.id);
  if (arrearsPlan.applyTime > arrearsReverse.refundedAt - 5 * DAY) {
    arrearsPlan.applyTime = arrearsReverse.refundedAt - 10 * DAY;
  }
  // 抽干提现：冲正前 1 分钟，PAID，把可提现压到 reserve
  plans.push({
    status: 'PAID', dist: arrearsDist, applyTime: arrearsReverse.refundedAt - MINUTE,
    seq: plans.length + 1, drain: true,
  });
  plans.sort((a, b) => (a.applyTime - b.applyTime) || (a.seq - b.seq));

  // 预计算每个账户非提现时间线
  const baseTimeline = new Map();
  usableActive.forEach((d) => {
    baseTimeline.set(d.id, buildTimeline(d.id, eventsByDistributor.get(d.id) || []));
  });

  // 为每个计划计算提现金额与时间线
  const plannedWithdrawals = [];
  const priorApplies = new Map(); // distributorId -> [{applyTime, refundTime|null, amount}]

  function availableWithdrawable(distributorId, time) {
    let avail = balanceAt(baseTimeline.get(distributorId), time);
    const list = priorApplies.get(distributorId) || [];
    for (const p of list) {
      if (p.applyTime <= time && (p.refundTime === null || p.refundTime > time)) {
        avail -= p.amount;
      }
    }
    return avail;
  }

  plans.forEach((plan) => {
    const { status, dist, applyTime } = plan;
    let applyAmount;
    if (plan.drain) {
      const avail = availableWithdrawable(dist.id, applyTime);
      applyAmount = avail - cfg.arrearsReserve;
      if (applyAmount < cfg.withdrawMinAmount) {
        throw new Error(`${cfg.key} drain withdrawal insufficient available=${avail}`);
      }
    } else if (cfg.withdrawAutoApproveLimit > 0 && status === 'APPROVED') {
      // 自动审批金额必须 <= autoApproveLimit
      const upper = cfg.withdrawAutoApproveLimit;
      const lower = Math.max(cfg.withdrawMinAmount, Math.floor(upper * 0.6));
      applyAmount = rng.int(lower, upper);
      if (availableWithdrawable(dist.id, applyTime) < applyAmount) {
        throw new Error(`${cfg.key} auto-approved withdrawal insufficient balance`);
      }
    } else if (cfg.withdrawAutoApproveLimit > 0 && status === 'PENDING_REVIEW') {
      // 待审核金额必须 > autoApproveLimit，避免被自动审批
      const avail = availableWithdrawable(dist.id, applyTime);
      const lower = cfg.withdrawAutoApproveLimit + 1000;
      const target = Math.min(avail - Math.max(cfg.withdrawMinAmount, 1000),
        Math.floor(avail * rng.int(20, 45) / 100));
      applyAmount = Math.max(lower, Math.min(target, Math.floor(avail * 50 / 100)));
      if (applyAmount <= cfg.withdrawAutoApproveLimit || applyAmount > avail || applyAmount < cfg.withdrawMinAmount) {
        throw new Error(`${cfg.key} pending withdrawal amount invalid: apply=${applyAmount} avail=${avail}`);
      }
    } else {
      const avail = availableWithdrawable(dist.id, applyTime);
      const pct = rng.int(15, 40);
      applyAmount = Math.min(avail - Math.max(cfg.withdrawMinAmount, 500), Math.floor(avail * pct / 100));
      if (applyAmount < cfg.withdrawMinAmount) {
        throw new Error(`${cfg.key} withdrawal insufficient available=${avail} at ${fmt(applyTime)}`);
      }
      // 取整到 100 分，便于展示
      applyAmount = Math.floor(applyAmount / 100) * 100;
      if (applyAmount < cfg.withdrawMinAmount) applyAmount = cfg.withdrawMinAmount;
      if (applyAmount > avail) applyAmount = Math.floor(avail / 100) * 100;
    }
    const feeAmount = feeHalfUp(applyAmount, cfg.withdrawFeeRateBps);
    const actualAmount = applyAmount - feeAmount;
    const planned = {
      ...plan,
      applyAmount,
      feeAmount,
      actualAmount,
      id: cfg.withdrawalIdBase + plannedWithdrawals.length,
      withdrawNo: `WD${cfg.tenantId}-${String(plannedWithdrawals.length + 1).padStart(4, '0')}`,
      refundTime: null,
    };
    // 计算退款时间（驳回/终止时退回可提现）
    if (status === 'REJECTED') {
      planned.reviewedAt = planned.applyTime + rng.int(1, 6) * HOUR;
      planned.refundTime = planned.reviewedAt;
    } else if (status === 'TERMINATED') {
      const reviewedAt = planned.applyTime + rng.int(1, 4) * HOUR;
      const failedAt = reviewedAt + rng.int(30, 90) * MINUTE;
      planned.reviewedAt = reviewedAt;
      planned.failedAt = failedAt;
      planned.terminatedAt = failedAt + rng.int(6, 24) * HOUR;
      planned.refundTime = planned.terminatedAt;
    }
    plannedWithdrawals.push(planned);
    if (!priorApplies.has(dist.id)) priorApplies.set(dist.id, []);
    priorApplies.get(dist.id).push({
      applyTime: planned.applyTime,
      refundTime: planned.refundTime,
      amount: applyAmount,
    });
  });

  // 生成提现/打款行并注入资金事件
  let payoutSeq = 0;
  const payouts = [];
  const withdrawals = [];
  const payoutChannelPool = ['WECHAT', 'ALIPAY', 'BANK'];
  const bankNames = cfg.key === 'T1' ? ['招商银行', '建设银行', '工商银行'] : ['交通银行', '浦发银行', '中国银行'];

  plannedWithdrawals.forEach((p, idx) => {
    const channel = payoutChannelPool[idx % payoutChannelPool.length];
    const realName = cfg.givenNames[(idx * 3 + 1) % cfg.givenNames.length];
    let payeeObj;
    let masked;
    if (channel === 'WECHAT') {
      const openId = `o_demo_${cfg.key.toLowerCase()}_${String(idx + 1).padStart(4, '0')}`;
      payeeObj = { openId, realName };
      masked = `${maskOpenId(openId)} (${maskName(realName)})`;
    } else if (channel === 'ALIPAY') {
      const account = `demo_${cfg.key.toLowerCase()}_${String(idx + 1).padStart(4, '0')}@example.com`;
      payeeObj = { account, realName };
      masked = `${maskAccount(account)} (${maskName(realName)})`;
    } else {
      const bankName = bankNames[idx % bankNames.length];
      const cardNo = `622588000000${String(1000 + idx).padStart(4, '0')}`;
      payeeObj = { bankName, cardNo, accountName: realName };
      masked = `${bankName} ${cardNo.slice(0, 4)}****${cardNo.slice(-4)} (${maskName(realName)})`;
    }
    const encrypted = encryptPii(JSON.stringify(payeeObj), `${cfg.key}-payee-${p.id}`);
    const reviewerId = p.status === 'PENDING_REVIEW' || (cfg.autoApproveDistributor === 1 && p.status === 'APPROVED')
      ? null : financeUserId;

    const w = {
      id: p.id,
      tenantId: cfg.tenantId,
      withdrawNo: p.withdrawNo,
      distributorId: p.dist.id,
      accountId: null,
      applyAmount: p.applyAmount,
      feeAmount: p.feeAmount,
      actualAmount: p.actualAmount,
      payoutChannel: channel,
      payeeInfoEncrypted: encrypted,
      payeeInfoMasked: masked,
      status: p.status,
      reviewerId,
      reviewedAt: p.reviewedAt ? fmt(p.reviewedAt) : null,
      paidAt: null,
      terminatedAt: null,
      reason: null,
      createdAt: fmt(p.applyTime),
      updatedAt: fmt(p.applyTime),
      plan: p,
    };

    const mkPayout = (attemptNo, status, createdAt, extra = {}) => {
      const payout = {
        id: cfg.payoutIdBase + payoutSeq,
        tenantId: cfg.tenantId,
        payoutNo: `PO${cfg.tenantId}-${String(payoutSeq + 1).padStart(4, '0')}`,
        withdrawalId: p.id,
        attemptNo,
        payoutChannel: channel,
        amount: p.actualAmount,
        channelTradeNo: null,
        status,
        failCode: null,
        failMessage: null,
        nextQueryAt: null,
        paidAt: null,
        failedAt: null,
        createdAt: fmt(createdAt),
        updatedAt: fmt(createdAt),
        ...extra,
      };
      payoutSeq++;
      payouts.push(payout);
      return payout;
    };

    if (p.status === 'PENDING_REVIEW') {
      w.updatedAt = w.createdAt;
    } else if (p.status === 'APPROVED') {
      if (reviewerId !== null) {
        w.reviewedAt = fmt(p.applyTime + rng.int(1, 5) * HOUR);
        w.updatedAt = w.reviewedAt;
      } else {
        w.reviewedAt = null;
        w.updatedAt = w.createdAt;
      }
    } else if (p.status === 'REJECTED') {
      w.reviewedAt = fmt(p.reviewedAt);
      w.reason = '演示驳回：收款信息与实名不一致';
      w.updatedAt = w.reviewedAt;
    } else if (p.status === 'PAYING_INIT') {
      w.reviewedAt = fmt(p.applyTime + rng.int(1, 5) * HOUR);
      const created = p.applyTime + rng.int(2, 5) * HOUR;
      mkPayout(1, 'INIT', created, { nextQueryAt: '2027-01-05 10:00:00', updatedAt: fmt(created) });
      w.status = 'PAYING';
      w.updatedAt = fmt(created);
    } else if (p.status === 'PAYING_RETRY') {
      w.reviewedAt = fmt(p.applyTime + rng.int(1, 5) * HOUR);
      const created = p.applyTime + rng.int(2, 5) * HOUR;
      const failed = created + rng.int(20, 60) * MINUTE;
      mkPayout(1, 'PAY_FAILED', created, {
        failCode: 'CHANNEL_TIMEOUT', failMessage: '演示打款通道超时', failedAt: fmt(failed), updatedAt: fmt(failed),
      });
      const retryAt = failed + rng.int(1, 4) * HOUR;
      mkPayout(2, 'PAYING', retryAt, { nextQueryAt: '2027-01-05 10:00:00', updatedAt: fmt(retryAt) });
      w.status = 'PAYING';
      w.updatedAt = fmt(retryAt);
    } else if (p.status === 'PAID') {
      w.reviewedAt = fmt(p.applyTime + rng.int(1, 5) * HOUR);
      const created = p.applyTime + rng.int(2, 5) * HOUR;
      const paidAt = created + rng.int(20, 90) * MINUTE;
      mkPayout(1, 'PAID', created, {
        channelTradeNo: `TX-${cfg.key}-${String(w.id).slice(-6)}`, paidAt: fmt(paidAt), updatedAt: fmt(paidAt),
      });
      w.paidAt = fmt(paidAt);
      w.updatedAt = fmt(paidAt);
      p.paidTs = paidAt;
    } else if (p.status === 'PAY_FAILED') {
      w.reviewedAt = fmt(p.applyTime + rng.int(1, 5) * HOUR);
      const created = p.applyTime + rng.int(2, 5) * HOUR;
      const failed = created + rng.int(20, 60) * MINUTE;
      mkPayout(1, 'PAY_FAILED', created, {
        failCode: 'BANK_REJECTED', failMessage: '演示打款失败：银行卡信息校验未通过',
        failedAt: fmt(failed), updatedAt: fmt(failed),
      });
      w.status = 'PAY_FAILED';
      w.updatedAt = fmt(failed);
    } else if (p.status === 'TERMINATED') {
      w.reviewedAt = fmt(p.applyTime + rng.int(1, 4) * HOUR);
      const created = p.applyTime + rng.int(2, 4) * HOUR;
      const failed = created + rng.int(20, 60) * MINUTE;
      mkPayout(1, 'PAY_FAILED', created, {
        failCode: 'BANK_REJECTED', failMessage: '演示打款失败：银行卡信息校验未通过',
        failedAt: fmt(failed), updatedAt: fmt(failed),
      });
      const terminatedAt = failed + rng.int(6, 24) * HOUR;
      w.status = 'TERMINATED';
      w.reviewerId = operatorUserId;
      w.reviewedAt = fmt(terminatedAt);
      w.terminatedAt = fmt(terminatedAt);
      w.reason = '演示终止：多次打款失败后终止提现';
      w.updatedAt = fmt(terminatedAt);
      p.terminatedTs = terminatedAt;
    }
    withdrawals.push(w);

    // 提现资金事件
    pushEvent(p.dist.id, {
      type: 'WITHDRAW_FREEZE', time: p.applyTime, seq: p.id, amount: p.applyAmount,
      bizNo: w.withdrawNo, bizKey: `WITHDRAW_FREEZE:${w.withdrawNo}`, withdrawal: w,
    });
    if (p.status === 'PAID') {
      pushEvent(p.dist.id, {
        type: 'WITHDRAW_SUCCESS', time: p.paidTs, seq: p.id, amount: p.applyAmount,
        bizNo: w.withdrawNo, bizKey: `WITHDRAW_SUCCESS:${w.withdrawNo}`, withdrawal: w,
      });
    }
    if (p.status === 'REJECTED') {
      pushEvent(p.dist.id, {
        type: 'WITHDRAW_REFUND', time: p.reviewedAt, seq: p.id, amount: p.applyAmount,
        bizNo: w.withdrawNo, bizKey: `WITHDRAW_REFUND:${w.withdrawNo}`, withdrawal: w,
      });
    }
    if (p.status === 'TERMINATED') {
      pushEvent(p.dist.id, {
        type: 'WITHDRAW_REFUND', time: p.terminatedTs, seq: p.id, amount: p.applyAmount,
        bizNo: w.withdrawNo, bizKey: `WITHDRAW_REFUND:${w.withdrawNo}`, withdrawal: w,
      });
    }
  });

  // 人工核销（TERMINATED 账户在清退日清零）
  const clearances = [];
  distributors.filter((d) => terminatedSet.has(d.id)).forEach((d, idx) => {
    const bizNo = `CLR-${cfg.key}-${String(idx + 1).padStart(2, '0')}`;
    const clearance = { bizNo, time: terminatedTs + idx * 7 * MINUTE, distributorId: d.id, seq: cfg.tenantId * 1000 + idx };
    clearances.push(clearance);
    pushEvent(d.id, {
      type: 'MANUAL_CLEARANCE', time: clearance.time, seq: clearance.seq, bizNo, bizKey: `MANUAL_CLEARANCE:${bizNo}`,
    });
  });

  // --- 账户与流水模拟 ---
  const accountDistributors = distributors.filter((d) => d.status !== 'PENDING' && d.status !== 'REJECTED');
  const accounts = [];
  const ledgerRows = [];
  let ledgerSeq = 0;

  function addLedgerEntry(account, distributorId, bucket, bizType, bizNo, delta, before, time, idemKey) {
    ledgerRows.push({
      id: cfg.ledgerIdBase + ledgerSeq++,
      tenantId: cfg.tenantId,
      accountId: account.id,
      distributorId,
      idempotencyKey: idemKey,
      bizType,
      bizNo,
      bucket,
      deltaAmount: delta,
      balanceBefore: before,
      balanceAfter: before + delta,
      createdAt: time,
      updatedAt: time,
    });
  }

  accountDistributors.forEach((d, idx) => {
    const accountId = cfg.accountIdBase + idx;
    const account = {
      id: accountId,
      tenantId: cfg.tenantId,
      distributorId: d.id,
      frozen: 0,
      withdrawable: 0,
      pending: 0,
      arrears: 0,
      version: 0,
      status: frozenSet.has(d.id) ? 'FROZEN' : 'NORMAL',
      createdAt: d.createdAt,
      updatedAt: d.createdAt,
    };
    accounts.push(account);
    d.accountId = accountId;
    const events = eventsByDistributor.get(d.id) || [];
    const sorted = events.slice().sort((a, b) => (a.time - b.time) || (a.seq - b.seq));
    const balances = { FROZEN: 0, WITHDRAWABLE: 0, PENDING_WITHDRAW: 0, ARREARS: 0 };
    const apply = (bucket, delta) => {
      const before = balances[bucket];
      const after = before + delta;
      if (after < 0) {
        throw new Error(`${cfg.key} negative bucket ${bucket} for dist ${d.id} at ${fmt(evTime)}: ${before}+${delta}`);
      }
      balances[bucket] = after;
      return { before, after };
    };
    let evTime = 0;
    sorted.forEach((ev) => {
      evTime = ev.time;
      const t = fmt(ev.time);
      if (ev.type === 'COMM_FREEZE') {
        const { before } = apply('FROZEN', ev.amount);
        addLedgerEntry(account, d.id, 'FROZEN', 'COMM_FREEZE', ev.bizNo, ev.amount, before, t,
          `${ev.bizKey}:FROZEN`);
      } else if (ev.type === 'COMM_SETTLE') {
        const { before: fBefore } = apply('FROZEN', -ev.amount);
        addLedgerEntry(account, d.id, 'FROZEN', 'COMM_SETTLE', ev.bizNo, -ev.amount, fBefore, t,
          `${ev.bizKey}:FROZEN`);
        const offset = Math.min(balances.ARREARS, ev.amount);
        if (offset > 0) {
          const { before: aBefore } = apply('ARREARS', -offset);
          addLedgerEntry(account, d.id, 'ARREARS', 'ARREARS_OFFSET', ev.bizNo, -offset, aBefore, t,
            `${ev.bizKey}:ARREARS`);
        }
        const toWithdrawable = ev.amount - offset;
        if (toWithdrawable > 0) {
          const { before: wBefore } = apply('WITHDRAWABLE', toWithdrawable);
          addLedgerEntry(account, d.id, 'WITHDRAWABLE', 'COMM_SETTLE', ev.bizNo, toWithdrawable, wBefore, t,
            `${ev.bizKey}:WITHDRAWABLE`);
        }
      } else if (ev.type === 'COMM_REV_FROZEN') {
        const { before } = apply('FROZEN', -ev.amount);
        addLedgerEntry(account, d.id, 'FROZEN', 'REV_DEDUCT_FROZEN', ev.bizNo, -ev.amount, before, t,
          `${ev.bizKey}:FROZEN`);
      } else if (ev.type === 'COMM_REV_SETTLED') {
        const deduct = Math.min(balances.WITHDRAWABLE, ev.amount);
        const toArrears = ev.amount - deduct;
        if (deduct > 0) {
          const { before } = apply('WITHDRAWABLE', -deduct);
          addLedgerEntry(account, d.id, 'WITHDRAWABLE', 'REV_DEDUCT_WITHDRAWABLE', ev.bizNo, -deduct, before, t,
            `${ev.bizKey}:WITHDRAWABLE`);
        }
        if (toArrears > 0) {
          const { before } = apply('ARREARS', toArrears);
          addLedgerEntry(account, d.id, 'ARREARS', 'REV_TO_ARREARS', ev.bizNo, toArrears, before, t,
            `${ev.bizKey}:ARREARS`);
        }
      } else if (ev.type === 'WITHDRAW_FREEZE') {
        const { before: wBefore } = apply('WITHDRAWABLE', -ev.amount);
        addLedgerEntry(account, d.id, 'WITHDRAWABLE', 'WITHDRAW_FREEZE', ev.bizNo, -ev.amount, wBefore, t,
          `${ev.bizKey}:WITHDRAWABLE`);
        const { before: pBefore } = apply('PENDING_WITHDRAW', ev.amount);
        addLedgerEntry(account, d.id, 'PENDING_WITHDRAW', 'WITHDRAW_FREEZE', ev.bizNo, ev.amount, pBefore, t,
          `${ev.bizKey}:PENDING_WITHDRAW`);
      } else if (ev.type === 'WITHDRAW_SUCCESS') {
        const { before } = apply('PENDING_WITHDRAW', -ev.amount);
        addLedgerEntry(account, d.id, 'PENDING_WITHDRAW', 'WITHDRAW_SUCCESS', ev.bizNo, -ev.amount, before, t,
          `${ev.bizKey}:PENDING_WITHDRAW`);
      } else if (ev.type === 'WITHDRAW_REFUND') {
        const { before: pBefore } = apply('PENDING_WITHDRAW', -ev.amount);
        addLedgerEntry(account, d.id, 'PENDING_WITHDRAW', 'WITHDRAW_REFUND', ev.bizNo, -ev.amount, pBefore, t,
          `${ev.bizKey}:PENDING_WITHDRAW`);
        const { before: wBefore } = apply('WITHDRAWABLE', ev.amount);
        addLedgerEntry(account, d.id, 'WITHDRAWABLE', 'WITHDRAW_REFUND', ev.bizNo, ev.amount, wBefore, t,
          `${ev.bizKey}:WITHDRAWABLE`);
      } else if (ev.type === 'MANUAL_CLEARANCE') {
        if (balances.PENDING_WITHDRAW !== 0) {
          throw new Error(`${cfg.key} manual clearance blocked by pending withdraw for dist ${d.id}`);
        }
        for (const bucket of ['FROZEN', 'WITHDRAWABLE', 'ARREARS']) {
          const amt = balances[bucket];
          if (amt > 0) {
            const { before } = apply(bucket, -amt);
            addLedgerEntry(account, d.id, bucket, 'MANUAL_CLEARANCE', ev.bizNo, -amt, before, t,
              `${ev.bizKey}:${bucket}`);
          }
        }
      } else {
        throw new Error(`Unknown event type: ${ev.type}`);
      }
      account.updatedAt = Math.max(account.updatedAt, ev.time);
    });
    account.frozen = balances.FROZEN;
    account.withdrawable = balances.WITHDRAWABLE;
    account.pending = balances.PENDING_WITHDRAW;
    account.arrears = balances.ARREARS;
  });

  // 回填账户 ID 到提现单
  withdrawals.forEach((w) => {
    const dist = distributors.find((d) => d.id === w.distributorId);
    w.accountId = dist.accountId;
  });

  // 写账户、流水、提现、打款
  accounts.forEach((a) => {
    addRow('stl_account', {
      id: a.id, tenant_id: cfg.tenantId, distributor_id: a.distributorId,
      frozen_amount: a.frozen, withdrawable_amount: a.withdrawable,
      pending_withdraw_amount: a.pending, arrears_amount: a.arrears, version: a.version,
      status: a.status, created_at: fmt(a.createdAt), updated_at: fmt(a.updatedAt),
    });
  });
  ledgerRows.forEach((l) => {
    addRow('stl_ledger_entry', {
      id: l.id, tenant_id: l.tenantId, account_id: l.accountId, distributor_id: l.distributorId,
      idempotency_key: l.idempotencyKey, biz_type: l.bizType, biz_no: l.bizNo, bucket: l.bucket,
      delta_amount: l.deltaAmount, balance_before: l.balanceBefore, balance_after: l.balanceAfter,
      created_at: fmt(l.createdAt), updated_at: fmt(l.updatedAt),
    });
  });
  withdrawals.forEach((w) => {
    addRow('stl_withdrawal_request', {
      id: w.id, tenant_id: w.tenantId, withdraw_no: w.withdrawNo, distributor_id: w.distributorId,
      account_id: w.accountId, apply_amount: w.applyAmount, fee_amount: w.feeAmount,
      actual_amount: w.actualAmount, payout_channel: w.payoutChannel,
      payee_info_encrypted: w.payeeInfoEncrypted, payee_info_masked: w.payeeInfoMasked, status: w.status,
      reviewer_id: w.reviewerId, reviewed_at: w.reviewedAt, paid_at: w.paidAt,
      terminated_at: w.terminatedAt, reject_or_terminate_reason: w.reason,
      created_at: w.createdAt, updated_at: w.updatedAt,
    });
  });
  payouts.forEach((p) => {
    addRow('stl_payout_order', {
      id: p.id, tenant_id: p.tenantId, payout_no: p.payoutNo, withdrawal_id: p.withdrawalId,
      attempt_no: p.attemptNo, payout_channel: p.payoutChannel, amount: p.amount,
      channel_trade_no: p.channelTradeNo, status: p.status, fail_code: p.failCode,
      fail_message: p.failMessage, next_query_at: p.nextQueryAt, paid_at: p.paidAt,
      failed_at: p.failedAt, created_at: p.createdAt, updated_at: p.updatedAt,
    });
  });

  // --- 分销商统计与审计日志 ---
  const settledByDist = new Map();
  orders.forEach((order) => {
    if (order.orderStatus !== 'SETTLED') return;
    const dist = order.direct;
    if (dist.status === 'TERMINATED') return;
    const cur = settledByDist.get(dist.id) || { amount: 0, count: 0 };
    cur.amount += order.commissionableAmount;
    cur.count += 1;
    settledByDist.set(dist.id, cur);
  });
  distributors.forEach((d) => {
    const stat = settledByDist.get(d.id) || { amount: 0, count: 0 };
    d.settledSalesAmount = stat.amount;
    d.settledOrderCount = stat.count;
    const updatedAt = d.status === 'TERMINATED' ? terminatedTs
      : (d.status === 'FROZEN' ? endTs - 10 * DAY : d.createdAt);
    d.updatedAt = updatedAt;
    addRow('dst_distributor', {
      id: d.id, tenant_id: cfg.tenantId, distributor_no: d.distributorNo, invite_code: d.inviteCode,
      mobile_encrypted: d.mobileEncrypted, mobile_hash: d.mobileHash, mobile_masked: d.mobileMasked,
      password_hash: d.status === 'ACTIVE' ? DEMO_BCRYPT : null,
      wx_openid: d.status === 'ACTIVE' ? `wx_${cfg.key.toLowerCase()}_${String(d.index).padStart(4, '0')}` : null,
      nickname: d.nickname, parent_id: d.parentId, ancestor_path: d.ancestorPath, depth: d.depth,
      tier_id: d.tierId, tier_level: d.tierLevel, status: d.status,
      settled_sales_amount: d.settledSalesAmount, settled_order_count: d.settledOrderCount,
      direct_active_count: d.directActiveCount, delete_token: 0,
      created_at: fmt(d.createdAt), updated_at: fmt(d.updatedAt),
    });
  });

  // 移线日志：每个租户 1 条（历史移线记录）
  const reparentDist = distributors.find((d) => d.status === 'ACTIVE' && d.depth >= 1 && d.id !== zeroOrderDist.id);
  const oldParent = distributors.find((d) => d.status === 'ACTIVE' && d.depth === 0 && d.id !== reparentDist.parentId);
  if (reparentDist && oldParent) {
    const oldPath = `${oldParent.ancestorPath}${oldParent.id}/`;
    const newPath = reparentDist.ancestorPath;
    const logTime = parseTs(cfg.key === 'T1' ? '2026-08-18 11:20:00' : '2026-08-22 14:35:00');
    addRow('dst_reparent_log', {
      id: cfg.reparentLogBase, tenant_id: cfg.tenantId, distributor_id: reparentDist.id,
      old_parent_id: oldParent.id, new_parent_id: reparentDist.parentId,
      old_ancestor_path: oldPath, new_ancestor_path: newPath, affected_subtree_count: 1,
      reason: '演示移线：门店区域调整', operator_id: adminUserId,
      created_at: fmt(logTime), updated_at: fmt(logTime),
    });
  }

  // 调级日志：2 条 AUTO_UPGRADE + 2 条 MANUAL_ADJUST
  const upgradeCandidates = distributors
    .filter((d) => d.status === 'ACTIVE' && d.tierLevel >= 2 && d.id !== zeroOrderDist.id)
    .slice(0, 2);
  let tierLogSeq = 0;
  upgradeCandidates.forEach((d, idx) => {
    const lowerTier = cfg.tierDefs.find((t) => t.level === d.tierLevel - 1);
    const triggerOrder = orders.find((o) => o.distributorId === d.id && o.orderStatus === 'SETTLED');
    if (!lowerTier || !triggerOrder) return;
    const t = triggerOrder.settledAt;
    addRow('dst_tier_change_log', {
      id: cfg.tierChangeLogBase + tierLogSeq++, tenant_id: cfg.tenantId, distributor_id: d.id,
      old_tier_id: lowerTier.id, new_tier_id: d.tierId, change_type: 'AUTO_UPGRADE',
      trigger_order_id: triggerOrder.id, reason: '订单结算自动晋升', operator_id: null,
      created_at: fmt(t), updated_at: fmt(t),
    });
  });
  const upgradeIds = new Set(upgradeCandidates.map((d) => d.id));
  const manualCandidates = distributors
    .filter((d) => d.status === 'ACTIVE' && d.tierLevel >= 2 && d.id !== zeroOrderDist.id
      && !upgradeIds.has(d.id))
    .slice(0, 2);
  manualCandidates.forEach((d, idx) => {
    const lowerTier = cfg.tierDefs.find((t) => t.level === d.tierLevel - 1);
    if (!lowerTier) return;
    const t = parseTs(cfg.key === 'T1' ? `2026-0${9 + idx}-05 10:${String(10 + idx * 7).padStart(2, '0')}:00`
      : `2026-0${9 + idx}-09 15:${String(20 + idx * 6).padStart(2, '0')}:00`);
    addRow('dst_tier_change_log', {
      id: cfg.tierChangeLogBase + tierLogSeq++, tenant_id: cfg.tenantId, distributor_id: d.id,
      old_tier_id: lowerTier.id, new_tier_id: d.tierId, change_type: 'MANUAL_ADJUST',
      trigger_order_id: null, reason: '演示人工调级：季度业绩复核', operator_id: adminUserId,
      created_at: fmt(t), updated_at: fmt(t),
    });
  });

  // --- 回调日志 ---
  const callbackCount = cfg.key === 'T1' ? 10 : 12;
  const callbackStatuses = ['PROCESSED', 'PROCESSED', 'PROCESSED', 'PROCESSED', 'PROCESSED', 'PROCESSED',
    'RECEIVED', 'RECEIVED', 'FAILED', 'FAILED', 'PROCESSED', 'RECEIVED'];
  const callbackEventTypes = ['ORDER_PAID', 'ORDER_COMPLETED', 'REVERSE_REFUNDED', 'ORDER_PAID', 'REVERSE_APPLIED',
    'ORDER_COMPLETED', 'ORDER_PAID', 'REVERSE_APPLIED', 'ORDER_PAID', 'REVERSE_REFUNDED', 'ORDER_PAID', 'ORDER_COMPLETED'];
  const sampleOrders = orders.filter((o) => o.direct.status === 'ACTIVE');
  for (let i = 0; i < callbackCount; i++) {
    const status = callbackStatuses[i % callbackStatuses.length];
    const eventType = callbackEventTypes[i % callbackEventTypes.length];
    const order = sampleOrders[(i * 37 + 11) % sampleOrders.length];
    let payload;
    let errorMessage = null;
    let eventTime;
    if (status === 'FAILED') {
      payload = {
        orderNo: `DMO${cfg.tenantId}-9${String(i + 1).padStart(3, '0')}`,
        externalOrderNo: `EXT-${cfg.key}-9${String(i + 1).padStart(3, '0')}`,
        amount: 10000 + i * 5000,
      };
      errorMessage = '演示回调失败：签名校验未通过';
      eventTime = roundToMinute(randTs(rng, startTs + 10 * DAY, endTs - 10 * DAY));
    } else {
      payload = {
        orderNo: order.orderNo,
        externalOrderNo: order.externalOrderNo,
        amount: order.totalPaidAmount,
        eventType,
      };
      eventTime = eventType === 'ORDER_COMPLETED' && (order.settledAt || order.receivedAt)
        ? (order.settledAt || order.receivedAt) : order.paidAt;
    }
    addRow('int_callback_log', {
      id: cfg.callbackIdBase + i, tenant_id: cfg.tenantId, channel_code: cfg.channelCode,
      event_id: `evt-${cfg.key.toLowerCase()}-${String(i + 1).padStart(4, '0')}`,
      event_type: eventType, payload_json: payload, process_status: status,
      error_message: errorMessage, created_at: fmt(eventTime), updated_at: fmt(eventTime),
    });
  }

  return {
    orders, reverses, commissionRecords, reversals, accounts, withdrawals, payouts,
    ledgerRows, distributors, eventsByDistributor,
  };
}

// ---------------------------------------------------------------------------
// 主入口
// ---------------------------------------------------------------------------

function generateAll() {
  tables.clear();
  addRow('tnt_user', {
    id: 10001, tenant_id: 0, account_type: 'PLATFORM', username: 'platform_admin',
    password_hash: DEMO_BCRYPT, status: 'ACTIVE', delete_token: 0,
    created_at: '2026-07-01 07:30:00', updated_at: '2026-07-01 07:30:00',
  });
  TENANTS.forEach((cfg) => generateTenant(cfg));
  return emitSql();
}

const checkMode = process.argv.includes('--check');
const sql = generateAll();

if (checkMode) {
  if (!fs.existsSync(OUTPUT)) {
    console.error(`缺少生成文件：${OUTPUT}`);
    process.exit(1);
  }
  const existing = fs.readFileSync(OUTPUT, 'utf8');
  if (existing !== sql) {
    console.error('demo_seed.sql 与生成器输出不一致，请运行 make generate-demo-seed 重新生成');
    process.exit(1);
  }
  console.log('demo_seed.sql 与生成器输出一致');
} else {
  fs.writeFileSync(OUTPUT, sql, 'utf8');
  const bytes = Buffer.byteLength(sql, 'utf8');
  console.log(`已生成 ${path.relative(REPO_ROOT, OUTPUT)}（${(bytes / 1024 / 1024).toFixed(2)} MB，${sql.split('\n').length} 行）`);
  for (const [table, rows] of tables.entries()) {
    console.log(`  ${table}: ${rows.length}`);
  }
}
