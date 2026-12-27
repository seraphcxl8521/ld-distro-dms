package com.ld.dms.common.tenant;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TenantContextTest {

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void runInTenantRestoresPreviousStateIncludingOnException() {
        TenantContext.setTenantId(7L);

        String result = TenantContext.runInTenant(9L, () -> {
            assertThat(TenantContext.requireTenantId()).isEqualTo(9L);
            assertThat(TenantContext.isIgnoreTenant()).isFalse();
            return "ok";
        });

        assertThat(result).isEqualTo("ok");
        assertThat(TenantContext.getTenantId()).isEqualTo(7L);

        assertThatThrownBy(() -> TenantContext.runInTenant(11L, () -> {
            assertThat(TenantContext.requireTenantId()).isEqualTo(11L);
            throw new IllegalStateException("boom");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(TenantContext.getTenantId()).isEqualTo(7L);
    }

    @Test
    void nestedScopesRestoreEachLevel() {
        boolean[] innerSeen = new boolean[2];

        TenantContext.runIgnoreTenant(() -> {
            assertThat(TenantContext.isIgnoreTenant()).isTrue();
            assertThat(TenantContext.getTenantId()).isNull();

            TenantContext.runAsPlatform(() -> {
                assertThat(TenantContext.requireTenantId()).isEqualTo(TenantContext.PLATFORM_TENANT_ID);
                assertThat(TenantContext.isIgnoreTenant()).isFalse();

                TenantContext.runInTenant(42L, () -> {
                    assertThat(TenantContext.requireTenantId()).isEqualTo(42L);
                    assertThat(TenantContext.isIgnoreTenant()).isFalse();
                    innerSeen[0] = true;
                });

                assertThat(TenantContext.requireTenantId()).isEqualTo(TenantContext.PLATFORM_TENANT_ID);
                innerSeen[1] = true;
            });

            assertThat(TenantContext.isIgnoreTenant()).isTrue();
            assertThat(TenantContext.getTenantId()).isNull();
        });

        assertThat(innerSeen).containsExactly(true, true);
        assertThat(TenantContext.isIgnoreTenant()).isFalse();
        assertThat(TenantContext.getTenantId()).isNull();
    }

    @Test
    void runInTenantClearsInheritedIgnoreFlagAndRejectsNonPositiveTenant() {
        AtomicBoolean seenIgnore = new AtomicBoolean(true);
        TenantContext.runIgnoreTenant(() -> TenantContext.runInTenant(5L, () -> seenIgnore.set(TenantContext.isIgnoreTenant())));
        assertThat(seenIgnore).isFalse();

        assertThatThrownBy(() -> TenantContext.runInTenant(0L, () -> { }))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> TenantContext.runInTenant(-1L, () -> "x"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(TenantContext.getTenantId()).isNull();
    }

    @Test
    void clearRemovesBothTenantAndIgnoreFlag() {
        TenantContext.setTenantId(3L);
        TenantContext.runIgnoreTenant(() -> { });
        TenantContext.clear();
        assertThat(TenantContext.getTenantId()).isNull();
        assertThat(TenantContext.isIgnoreTenant()).isFalse();
        assertThatThrownBy(TenantContext::requireTenantId).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void runIgnoreTenantRestoresPreviousTenantId() {
        TenantContext.setTenantId(8L);
        TenantContext.runIgnoreTenant(() -> {
            assertThat(TenantContext.isIgnoreTenant()).isTrue();
            assertThat(TenantContext.getTenantId()).isEqualTo(8L);
        });
        assertThat(TenantContext.getTenantId()).isEqualTo(8L);
        assertThat(TenantContext.isIgnoreTenant()).isFalse();
    }
}
