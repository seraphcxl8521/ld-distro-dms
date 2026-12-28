package com.ld.dms.app.export;

import com.ld.dms.common.export.ExportChannel;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 导出限流窗口与单次行数上限配置，默认值与 {@link ExportChannel} 保持一致。
 */
@Component
@ConfigurationProperties(prefix = "dms.export")
public class ExportProperties {

    private final RateLimit rateLimit = new RateLimit();
    private final MaxRows maxRows = new MaxRows();

    public RateLimit getRateLimit() {
        return rateLimit;
    }

    public MaxRows getMaxRows() {
        return maxRows;
    }

    public int rateLimitSeconds(ExportChannel channel) {
        return channel == ExportChannel.DISTRIBUTOR
                ? rateLimit.getDistributorSeconds()
                : rateLimit.getTenantSeconds();
    }

    public int maxRows(ExportChannel channel) {
        return channel == ExportChannel.DISTRIBUTOR
                ? maxRows.getDistributor()
                : maxRows.getTenant();
    }

    public static class RateLimit {

        private int tenantSeconds = ExportChannel.TENANT.rateLimitWindowSeconds();
        private int distributorSeconds = ExportChannel.DISTRIBUTOR.rateLimitWindowSeconds();

        public int getTenantSeconds() {
            return tenantSeconds;
        }

        public void setTenantSeconds(int tenantSeconds) {
            if (tenantSeconds < 1) {
                throw new IllegalArgumentException(
                        "dms.export.rate-limit.tenant-seconds must be >= 1, got " + tenantSeconds);
            }
            this.tenantSeconds = tenantSeconds;
        }

        public int getDistributorSeconds() {
            return distributorSeconds;
        }

        public void setDistributorSeconds(int distributorSeconds) {
            if (distributorSeconds < 1) {
                throw new IllegalArgumentException(
                        "dms.export.rate-limit.distributor-seconds must be >= 1, got " + distributorSeconds);
            }
            this.distributorSeconds = distributorSeconds;
        }
    }

    public static class MaxRows {

        private int tenant = ExportChannel.TENANT.maxRows();
        private int distributor = ExportChannel.DISTRIBUTOR.maxRows();

        public int getTenant() {
            return tenant;
        }

        public void setTenant(int tenant) {
            if (tenant < 1) {
                throw new IllegalArgumentException("dms.export.max-rows.tenant must be >= 1, got " + tenant);
            }
            this.tenant = tenant;
        }

        public int getDistributor() {
            return distributor;
        }

        public void setDistributor(int distributor) {
            if (distributor < 1) {
                throw new IllegalArgumentException(
                        "dms.export.max-rows.distributor must be >= 1, got " + distributor);
            }
            this.distributor = distributor;
        }
    }
}
