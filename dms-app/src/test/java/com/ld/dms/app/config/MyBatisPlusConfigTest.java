package com.ld.dms.app.config;

import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.handler.TenantLineHandler;
import com.baomidou.mybatisplus.extension.plugins.inner.OptimisticLockerInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.TenantLineInnerInterceptor;
import com.ld.dms.common.tenant.TenantContext;
import net.sf.jsqlparser.expression.LongValue;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MyBatisPlusConfigTest {

    private final TenantLineHandler handler = MyBatisPlusConfig.tenantLineHandler();

    @BeforeEach
    @AfterEach
    void clearContext() {
        TenantContext.clear();
    }

    @Test
    void failsClosedWhenTenantContextIsMissing() {
        assertThatThrownBy(handler::getTenantId)
                .isInstanceOf(IllegalStateException.class);
        assertThat(handler.ignoreTable("ord_order")).isFalse();
    }

    @Test
    void returnsBoundTenantIdInsideRunInTenantAndRestoresAfterwards() {
        TenantContext.runInTenant(42L, () -> {
            assertThat(handler.getTenantId()).isEqualTo(new LongValue(42L));
            assertThat(handler.ignoreTable("ord_order")).isFalse();
        });
        assertThatThrownBy(handler::getTenantId).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void runAsPlatformBindsZeroTenantButStillAppliesTenantFilter() {
        TenantContext.runAsPlatform(() -> {
            assertThat(handler.getTenantId()).isEqualTo(new LongValue(0L));
            assertThat(handler.ignoreTable("tnt_user")).isFalse();
        });
        assertThatThrownBy(handler::getTenantId).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void runIgnoreTenantSkipsAllTablesWithoutRequiringTenant() {
        TenantContext.runIgnoreTenant(() -> {
            assertThat(handler.ignoreTable("ord_order")).isTrue();
            assertThat(handler.ignoreTable("tnt_tenant")).isTrue();
        });
        assertThat(handler.ignoreTable("ord_order")).isFalse();
    }

    @Test
    void platformTablesAreIgnoredCaseInsensitively() {
        TenantContext.runInTenant(7L, () -> {
            assertThat(handler.ignoreTable("tnt_tenant")).isTrue();
            assertThat(handler.ignoreTable("TNT_TENANT")).isTrue();
            assertThat(handler.ignoreTable("ShedLock")).isTrue();
            assertThat(handler.ignoreTable("flyway_schema_history")).isTrue();
            assertThat(handler.ignoreTable("ord_order")).isFalse();
            assertThat(handler.ignoreTable(null)).isFalse();
        });
    }

    @Test
    void interceptorRegistersTenantLineAndOptimisticLocker() {
        MybatisPlusInterceptor interceptor = new MyBatisPlusConfig().mybatisPlusInterceptor();

        assertThat(interceptor.getInterceptors()).hasSize(2);
        assertThat(interceptor.getInterceptors().get(0)).isInstanceOf(TenantLineInnerInterceptor.class);
        assertThat(interceptor.getInterceptors().get(1)).isInstanceOf(OptimisticLockerInnerInterceptor.class);
        TenantLineInnerInterceptor tenantInterceptor = (TenantLineInnerInterceptor) interceptor.getInterceptors().get(0);
        AtomicLong tenantSeen = new AtomicLong(-1);
        AtomicBoolean platformIgnored = new AtomicBoolean(false);
        TenantContext.runInTenant(9L, () -> {
            tenantSeen.set(((LongValue) tenantInterceptor.getTenantLineHandler().getTenantId()).getValue());
            platformIgnored.set(tenantInterceptor.getTenantLineHandler().ignoreTable("tnt_tenant"));
        });
        assertThat(tenantSeen.get()).isEqualTo(9L);
        assertThat(platformIgnored.get()).isTrue();
    }
}
