package com.ld.dms.integration.application.callback;

/**
 * 回调占位/重跑抢占结果。
 */
public record CallbackClaimResult(CallbackClaimAction action, Long logId, String cachedResultJson) {

    public static CallbackClaimResult proceed(long logId) {
        return new CallbackClaimResult(CallbackClaimAction.PROCEED, logId, null);
    }

    public static CallbackClaimResult replay(long logId, String cachedResultJson) {
        return new CallbackClaimResult(CallbackClaimAction.REPLAY_PROCESSED, logId, cachedResultJson);
    }
}
