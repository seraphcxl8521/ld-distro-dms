package com.ld.dms.common.error;

/**
 * 统一错误码定义：业务编码按语义化 HTTP 状态码分段。
 */
public enum ErrorCode {

    SUCCESS(0, 200, "成功"),
    BAD_REQUEST(40000, 400, "请求参数错误"),
    UNAUTHORIZED(40100, 401, "未认证或登录已失效"),
    INVALID_CREDENTIALS(40101, 401, "用户名或密码错误"),
    ACCOUNT_LOCKED(40102, 401, "登录失败次数过多，账号已临时锁定"),
    FORBIDDEN(40300, 403, "无权限访问"),
    ACCOUNT_DISABLED(40301, 403, "账号已被禁用"),
    TENANT_SUSPENDED(40302, 403, "租户已停用"),
    DISTRIBUTOR_PENDING(40303, 403, "分销商入驻审核中"),
    DISTRIBUTOR_REJECTED(40304, 403, "分销商入驻申请已拒绝"),
    DISTRIBUTOR_NOT_ACTIVE(40305, 403, "分销商当前状态不可用"),
    NOT_FOUND(40400, 404, "资源不存在"),
    CONFLICT(40900, 409, "资源状态冲突"),
    TENANT_CODE_EXISTS(40901, 409, "租户编码已存在"),
    USERNAME_EXISTS(40902, 409, "用户名已存在"),
    ROLE_CODE_EXISTS(40903, 409, "角色编码已存在"),
    ORDER_IDEMPOTENCY_CONFLICT(40904, 409, "外部订单号重复且核心信息不一致"),
    COMMISSION_OVERRIDE_EXISTS(40905, 409, "同一分润规则下已存在相同维度与目标的覆盖配置"),
    UNPROCESSABLE_ENTITY(42200, 422, "业务规则校验未通过"),
    ROLE_IMMUTABLE(42201, 422, "内置角色不可修改或删除"),
    LAST_ADMIN_PROTECTED(42202, 422, "至少需保留一名启用态管理员"),
    SELF_OPERATION_FORBIDDEN(42203, 422, "禁止对当前登录账号执行此操作"),
    DISTRIBUTOR_TREE_CYCLE(42204, 422, "移线操作会导致关系树成环"),
    DISTRIBUTOR_TREE_DEPTH_EXCEEDED(42205, 422, "分销商关系树深度超出上限"),
    ORDER_AMOUNT_INVALID(42206, 422, "订单金额校验未通过"),
    ORDER_STATE_INVALID(42207, 422, "订单当前状态不允许该操作"),
    REVERSE_AMOUNT_EXCEEDED(42208, 422, "退款金额超出剩余可退金额"),
    REVERSE_QUANTITY_EXCEEDED(42209, 422, "退货数量超出剩余可退数量"),
    SETTLEMENT_ACCOUNT_FROZEN(42210, 422, "结算账户已止付冻结，禁止发起提现"),
    SETTLEMENT_HAS_ARREARS(42211, 422, "账户存在待抵扣欠款，禁止发起提现"),
    SETTLEMENT_INSUFFICIENT_BALANCE(42212, 422, "可提现余额不足"),
    WITHDRAWAL_IN_PROGRESS_EXISTS(42213, 422, "当前存在未终结的提现申请，请等待处理完成"),
    WITHDRAWAL_AMOUNT_INVALID(42214, 422, "提现金额低于门槛或实到金额不足1分"),
    WITHDRAWAL_STATE_INVALID(42215, 422, "提现单当前状态不允许该操作"),
    SETTLEMENT_PENDING_WITHDRAW_BLOCKED(42216, 422, "账户存在打款在途金额，禁止核销或清退"),
    COMMISSION_RULE_INVALID(42217, 422, "分润规则或覆盖配置校验未通过"),
    COMMISSION_RULE_ACTIVE_DELETE_FORBIDDEN(42218, 422, "启用态分润规则禁止直接删除，请先停用"),
    EXPORT_ROW_LIMIT_EXCEEDED(42219, 422, "导出数据量超出单次上限，请缩小筛选范围"),
    TOO_MANY_REQUESTS(42900, 429, "请求过于频繁"),
    INTERNAL_ERROR(50000, 500, "服务内部错误");

    private final int code;
    private final int httpStatus;
    private final String message;

    ErrorCode(int code, int httpStatus, String message) {
        this.code = code;
        this.httpStatus = httpStatus;
        this.message = message;
    }

    public int code() {
        return code;
    }

    public int httpStatus() {
        return httpStatus;
    }

    public String message() {
        return message;
    }
}
