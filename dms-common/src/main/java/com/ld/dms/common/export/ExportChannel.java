package com.ld.dms.common.export;

/**
 * 导出通道及其单次行数上限与限流窗口。
 */
public enum ExportChannel {

    TENANT(10_000, 10),
    DISTRIBUTOR(2_000, 60);

    private final int maxRows;
    private final int rateLimitWindowSeconds;

    ExportChannel(int maxRows, int rateLimitWindowSeconds) {
        this.maxRows = maxRows;
        this.rateLimitWindowSeconds = rateLimitWindowSeconds;
    }

    public int maxRows() {
        return maxRows;
    }

    public int rateLimitWindowSeconds() {
        return rateLimitWindowSeconds;
    }
}
