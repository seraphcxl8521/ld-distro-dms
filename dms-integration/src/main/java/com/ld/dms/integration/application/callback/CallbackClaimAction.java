package com.ld.dms.integration.application.callback;

/**
 * 回调占位/重跑抢占结果动作：PROCEED=抢占成功进入业务处理，REPLAY_PROCESSED=已处理成功直接回放缓存结果。
 */
public enum CallbackClaimAction {
    PROCEED,
    REPLAY_PROCESSED
}
