package com.ld.dms.distributor.domain;

/**
 * 分销商关系树常量。
 */
public final class DistributorTreeConstants {

    public static final long ROOT_PARENT_ID = 0L;
    public static final String ROOT_ANCESTOR_PATH = "/0/";
    public static final int MAX_TREE_DEPTH = 40;
    public static final String TREE_LOCK_KEY_PREFIX = "dms:dst:tree:lock:";

    private DistributorTreeConstants() {
    }
}
