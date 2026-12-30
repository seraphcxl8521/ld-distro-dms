package com.ld.dms.tenant.api;

import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 租户后台权限点枚举：全系统唯一权威权限码清单，角色权限码只能取自本枚举。
 */
public enum TenantPermission {

    // 租户设置
    TENANT_SETTING_READ("tenant:setting:read", "查看租户设置", "租户设置"),
    TENANT_SETTING_WRITE("tenant:setting:write", "修改租户设置", "租户设置"),

    // 账号与角色
    IAM_USER_READ("iam:user:read", "查看账号", "账号与角色"),
    IAM_USER_WRITE("iam:user:write", "管理账号", "账号与角色"),
    IAM_ROLE_READ("iam:role:read", "查看角色", "账号与角色"),
    IAM_ROLE_WRITE("iam:role:write", "管理角色", "账号与角色"),

    // 系统与集成
    AUDIT_READ("audit:read", "查看操作日志", "系统与集成"),

    // 分销商管理
    DISTRIBUTOR_READ("distributor:read", "查看分销商", "分销商管理"),
    DISTRIBUTOR_AUDIT("distributor:audit", "审核分销商", "分销商管理"),
    DISTRIBUTOR_REPARENT("distributor:reparent", "分销商移线", "分销商管理"),
    DISTRIBUTOR_TIER_WRITE("distributor:tier:write", "调整分销商等级", "分销商管理"),
    DISTRIBUTOR_STATUS_WRITE("distributor:status:write", "变更分销商状态", "分销商管理"),

    // 分润规则
    COMMISSION_RULE_READ("commission:rule:read", "查看分润规则", "分润规则"),
    COMMISSION_RULE_WRITE("commission:rule:write", "管理分润规则", "分润规则"),
    COMMISSION_RECORD_READ("commission:record:read", "查看分润明细", "分润规则"),

    // 订单与售后
    ORDER_READ("order:read", "查看订单与售后", "订单与售后"),

    // 结算与提现
    SETTLEMENT_READ("settlement:read", "查看结算与提现", "结算与提现"),
    WITHDRAWAL_APPROVE("withdrawal:approve", "审批提现", "结算与提现"),
    PAYOUT_RETRY("payout:retry", "重试打款", "结算与提现"),

    // 敏感操作
    PII_DECRYPT("pii:decrypt", "查看明文隐私信息", "敏感操作"),
    EXPORT_EXECUTE("export:execute", "执行数据导出", "敏感操作");

    private static final Map<String, TenantPermission> BY_CODE = Arrays.stream(values())
            .collect(Collectors.toUnmodifiableMap(TenantPermission::code, Function.identity()));
    private static final List<String> ALL_CODES = Arrays.stream(values())
            .map(TenantPermission::code)
            .toList();

    private final String code;
    private final String displayName;
    private final String group;

    TenantPermission(String code, String displayName, String group) {
        this.code = code;
        this.displayName = displayName;
        this.group = group;
    }

    public String code() {
        return code;
    }

    public String displayName() {
        return displayName;
    }

    public String group() {
        return group;
    }

    public static TenantPermission fromCode(String code) {
        TenantPermission permission = code == null ? null : BY_CODE.get(code);
        if (permission == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "Unknown permission code: " + code);
        }
        return permission;
    }

    public static boolean isValidCode(String code) {
        return code != null && BY_CODE.containsKey(code);
    }

    public static List<String> allCodes() {
        return ALL_CODES;
    }
}
