package com.ld.dms.app.config;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.handlers.MetaObjectHandler;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.handler.TenantLineHandler;
import com.baomidou.mybatisplus.extension.plugins.inner.OptimisticLockerInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.TenantLineInnerInterceptor;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.tenant.domain.TenantEntity;
import net.sf.jsqlparser.expression.LongValue;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.reflection.MetaObject;
import org.apache.ibatis.reflection.SystemMetaObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MyBatisPlusConfigTest {

    private final TenantLineHandler handler = MyBatisPlusConfig.tenantLineHandler();
    private final MetaObjectHandler metaObjectHandler = new MyBatisPlusConfig().auditTimestampMetaObjectHandler();

    @BeforeAll
    static void initTableInfo() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), TenantEntity.class);
    }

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
            assertThat(handler.ignoreTable("agt_oauth_client")).isTrue();
            assertThat(handler.ignoreTable("ord_order")).isFalse();
            assertThat(handler.ignoreTable(null)).isFalse();
        });
    }

    @Test
    void interceptorRegistersTenantLinePaginationAndOptimisticLocker() {
        MybatisPlusInterceptor interceptor = new MyBatisPlusConfig().mybatisPlusInterceptor();

        assertThat(interceptor.getInterceptors()).hasSize(3);
        assertThat(interceptor.getInterceptors().get(0)).isInstanceOf(TenantLineInnerInterceptor.class);
        assertThat(interceptor.getInterceptors().get(1)).isInstanceOf(PaginationInnerInterceptor.class);
        assertThat(interceptor.getInterceptors().get(2)).isInstanceOf(OptimisticLockerInnerInterceptor.class);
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

    @Test
    void insertFillPopulatesNullTimestampsWithSameNow() {
        TenantEntity entity = new TenantEntity();
        LocalDateTime before = LocalDateTime.now();

        metaObjectHandler.insertFill(metaObject(entity));

        LocalDateTime after = LocalDateTime.now();
        assertThat(entity.getCreatedAt()).isBetween(before, after);
        assertThat(entity.getUpdatedAt()).isEqualTo(entity.getCreatedAt());
    }

    @Test
    void insertFillDoesNotOverwriteExistingTimestamps() {
        TenantEntity entity = new TenantEntity();
        LocalDateTime createdAt = LocalDateTime.of(2026, 1, 1, 0, 0);
        LocalDateTime updatedAt = LocalDateTime.of(2026, 1, 2, 0, 0);
        entity.setCreatedAt(createdAt);
        entity.setUpdatedAt(updatedAt);

        metaObjectHandler.insertFill(metaObject(entity));

        assertThat(entity.getCreatedAt()).isEqualTo(createdAt);
        assertThat(entity.getUpdatedAt()).isEqualTo(updatedAt);
    }

    @Test
    void updateFillPopulatesNullUpdatedAtOnly() {
        TenantEntity entity = new TenantEntity();
        LocalDateTime before = LocalDateTime.now();

        metaObjectHandler.updateFill(metaObject(entity));

        assertThat(entity.getUpdatedAt()).isBetween(before, LocalDateTime.now());
        assertThat(entity.getCreatedAt()).isNull();

        LocalDateTime existing = LocalDateTime.of(2026, 1, 2, 0, 0);
        entity.setUpdatedAt(existing);
        metaObjectHandler.updateFill(metaObject(entity));
        assertThat(entity.getUpdatedAt()).isEqualTo(existing);
    }

    private static MetaObject metaObject(Object entity) {
        return SystemMetaObject.forObject(entity);
    }
}
