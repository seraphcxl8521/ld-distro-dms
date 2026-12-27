package com.ld.dms.tenant.domain;

import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.tenant.api.TenantSettingSnapshot;

import java.util.Objects;

/**
 * 租户业务规则配置纯领域校验器：越界抛 BusinessException(BAD_REQUEST)。
 */
public final class TenantSettingValidator {

    public static final int MIN_SETTLEMENT_WINDOW_DAYS = 1;
    public static final int MAX_SETTLEMENT_WINDOW_DAYS = 90;
    public static final int MIN_COMMISSION_DEPTH = 1;
    public static final int MAX_COMMISSION_DEPTH = 3;
    public static final int MIN_WITHDRAW_FEE_RATE_BPS = 0;
    public static final int MAX_WITHDRAW_FEE_RATE_BPS = 5000;

    private TenantSettingValidator() {
    }

    public static void validate(TenantSettingSnapshot setting) {
        Objects.requireNonNull(setting, "setting");
        validate(setting.settlementWindowDays(),
                setting.maxCommissionDepth(),
                setting.withdrawMinAmount(),
                setting.withdrawFeeRateBps(),
                setting.withdrawAutoApproveLimit());
    }

    public static void validate(int settlementWindowDays,
                                int maxCommissionDepth,
                                long withdrawMinAmount,
                                int withdrawFeeRateBps,
                                long withdrawAutoApproveLimit) {
        if (settlementWindowDays < MIN_SETTLEMENT_WINDOW_DAYS || settlementWindowDays > MAX_SETTLEMENT_WINDOW_DAYS) {
            throw new BusinessException(ErrorCode.BAD_REQUEST,
                    "settlementWindowDays must be within [" + MIN_SETTLEMENT_WINDOW_DAYS + ", " + MAX_SETTLEMENT_WINDOW_DAYS + "], got " + settlementWindowDays);
        }
        if (maxCommissionDepth < MIN_COMMISSION_DEPTH || maxCommissionDepth > MAX_COMMISSION_DEPTH) {
            throw new BusinessException(ErrorCode.BAD_REQUEST,
                    "maxCommissionDepth must be within [" + MIN_COMMISSION_DEPTH + ", " + MAX_COMMISSION_DEPTH + "], got " + maxCommissionDepth);
        }
        if (withdrawMinAmount < 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST,
                    "withdrawMinAmount must be >= 0, got " + withdrawMinAmount);
        }
        if (withdrawFeeRateBps < MIN_WITHDRAW_FEE_RATE_BPS || withdrawFeeRateBps > MAX_WITHDRAW_FEE_RATE_BPS) {
            throw new BusinessException(ErrorCode.BAD_REQUEST,
                    "withdrawFeeRateBps must be within [" + MIN_WITHDRAW_FEE_RATE_BPS + ", " + MAX_WITHDRAW_FEE_RATE_BPS + "], got " + withdrawFeeRateBps);
        }
        if (withdrawAutoApproveLimit < 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST,
                    "withdrawAutoApproveLimit must be >= 0, got " + withdrawAutoApproveLimit);
        }
    }
}
