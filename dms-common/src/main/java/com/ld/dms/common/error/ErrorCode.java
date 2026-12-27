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
    UNPROCESSABLE_ENTITY(42200, 422, "业务规则校验未通过"),
    ROLE_IMMUTABLE(42201, 422, "内置角色不可修改或删除"),
    LAST_ADMIN_PROTECTED(42202, 422, "至少需保留一名启用态管理员"),
    SELF_OPERATION_FORBIDDEN(42203, 422, "禁止对当前登录账号执行此操作"),
    DISTRIBUTOR_TREE_CYCLE(42204, 422, "移线操作会导致关系树成环"),
    DISTRIBUTOR_TREE_DEPTH_EXCEEDED(42205, 422, "分销商关系树深度超出上限"),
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
