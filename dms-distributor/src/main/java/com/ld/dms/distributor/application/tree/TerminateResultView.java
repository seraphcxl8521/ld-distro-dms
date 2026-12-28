package com.ld.dms.distributor.application.tree;

/**
 * 清退结果：promotedChildCount 为被上移的直属下级数量。
 */
public record TerminateResultView(long distributorId, int promotedChildCount, long promotedToParentId) {
}
