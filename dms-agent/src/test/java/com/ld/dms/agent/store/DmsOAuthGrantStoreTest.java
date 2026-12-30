package com.ld.dms.agent.store;

import com.cxl.ai.copilot.oauth.model.OAuthGrant;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.common.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DmsOAuthGrantStoreTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private OAuthGrantMapper grantMapper;
    private DmsOAuthGrantStore store;

    @BeforeEach
    void setUp() {
        grantMapper = mock(OAuthGrantMapper.class);
        store = new DmsOAuthGrantStore(grantMapper, objectMapper);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void saveSerializesGrantAndCleansTenantContext() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 30, 10, 0);
        OAuthGrant grant = new OAuthGrant(7L, "1", "11", "client-a", List.of("dms:l1:read"),
                Map.of("domains", List.of("order", "settlement")), "hash-1", "ACTIVE",
                now.plusDays(30), null, null, null, now, now);

        store.save(grant);

        ArgumentCaptor<OAuthGrantEntity> captor = ArgumentCaptor.forClass(OAuthGrantEntity.class);
        verify(grantMapper).insert(captor.capture());
        OAuthGrantEntity saved = captor.getValue();
        assertThat(saved.getId()).isEqualTo(7L);
        assertThat(saved.getTenantId()).isEqualTo(1L);
        assertThat(saved.getUserId()).isEqualTo(11L);
        assertThat(saved.getClientId()).isEqualTo("client-a");
        assertThat(saved.getScopesJson()).isEqualTo("[\"dms:l1:read\"]");
        assertThat(saved.getResourceScopesJson()).contains("domains").contains("order").contains("settlement");
        assertThat(saved.getRefreshTokenHash()).isEqualTo("hash-1");
        assertThat(saved.getStatus()).isEqualTo("ACTIVE");
        assertThat(TenantContext.getTenantId()).isNull();
    }

    @Test
    void saveRejectsInvalidTenantOrUser() {
        OAuthGrant grant = new OAuthGrant(7L, "abc", "11", "client-a", List.of("dms:l1:read"),
                Map.of(), "hash-1", "ACTIVE", LocalDateTime.now().plusDays(1), null, null, null,
                null, null);

        assertThatThrownBy(() -> store.save(grant)).isInstanceOf(IllegalArgumentException.class);
        verify(grantMapper, never()).insert(any(OAuthGrantEntity.class));
    }

    @Test
    void findByIdIsScopedToTenantAndRejectsCrossTenant() {
        when(grantMapper.findByIdForTenant(1L, 7L)).thenReturn(entity(7L, 1L, 11L));
        when(grantMapper.findByIdForTenant(2L, 7L)).thenReturn(null);

        OAuthGrant found = store.findById("1", 7L).orElseThrow();
        assertThat(found.tenantId()).isEqualTo("1");
        assertThat(found.userId()).isEqualTo("11");
        assertThat(found.scopes()).containsExactly("dms:l1:read");
        assertThat(found.resourceScopes()).containsEntry("domains", List.of("order"));

        assertThat(store.findById("2", 7L)).isEmpty();
        assertThat(store.findById("bad", 7L)).isEmpty();
        assertThat(store.findById("1", null)).isEmpty();
        verify(grantMapper).findByIdForTenant(2L, 7L);
    }

    @Test
    void findByRefreshTokenHashWorksWithoutTenantContext() {
        when(grantMapper.findByRefreshTokenHash("hash-1")).thenReturn(entity(7L, 1L, 11L));

        OAuthGrant found = store.findByRefreshTokenHash("hash-1").orElseThrow();

        assertThat(found.id()).isEqualTo(7L);
        assertThat(found.refreshTokenHash()).isEqualTo("hash-1");
        assertThat(TenantContext.getTenantId()).isNull();
        verify(grantMapper).findByRefreshTokenHash("hash-1");
    }

    @Test
    void rotateRefreshTokenReturnsTrueOnlyWhenSingleRowUpdated() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 30, 10, 0);
        when(grantMapper.rotateRefreshToken(1L, 7L, "old", "new", now, now.plusDays(30))).thenReturn(1);
        when(grantMapper.rotateRefreshToken(1L, 8L, "old", "new", now, now.plusDays(30))).thenReturn(0);

        assertThat(store.rotateRefreshToken("1", 7L, "old", "new", now, now.plusDays(30))).isTrue();
        assertThat(store.rotateRefreshToken("1", 8L, "old", "new", now, now.plusDays(30))).isFalse();
        assertThat(store.rotateRefreshToken("bad", 7L, "old", "new", now, now.plusDays(30))).isFalse();
    }

    @Test
    void touchAndRevokeUpdateWithinTenant() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 30, 10, 0);

        store.touchLastUsed("1", 7L, now);
        store.markRevoked("1", 7L, now);

        verify(grantMapper).touchLastUsed(1L, 7L, now);
        verify(grantMapper).markRevoked(1L, 7L, now);
        verify(grantMapper, never()).touchLastUsed(eq(2L), anyLong(), any());
    }

    @Test
    void listByOwnerAndListByTenantAndRevokeHelpers() {
        when(grantMapper.listByOwner(1L, 11L)).thenReturn(List.of(entity(7L, 1L, 11L)));
        when(grantMapper.listByTenant(1L)).thenReturn(List.of(entity(7L, 1L, 11L), entity(8L, 1L, 12L)));
        when(grantMapper.revokeByOwner(1L, 11L, 7L, LocalDateTime.of(2026, 12, 30, 10, 0))).thenReturn(1);
        when(grantMapper.markRevoked(1L, 8L, LocalDateTime.of(2026, 12, 30, 10, 0))).thenReturn(1);

        assertThat(store.listByOwner("1", "11")).extracting(OAuthGrant::id).containsExactly(7L);
        assertThat(store.listByTenant("1")).extracting(OAuthGrant::id).containsExactly(7L, 8L);
        assertThat(store.listByOwner("bad", "11")).isEmpty();
        assertThat(store.listByTenant("0")).isEmpty();
        assertThat(store.revokeByOwner("1", "11", 7L, LocalDateTime.of(2026, 12, 30, 10, 0))).isTrue();
        assertThat(store.revokeByOwner("1", "12", 7L, LocalDateTime.of(2026, 12, 30, 10, 0))).isFalse();
        assertThat(store.revokeByTenant("1", 8L, LocalDateTime.of(2026, 12, 30, 10, 0))).isTrue();
    }

    private OAuthGrantEntity entity(Long id, Long tenantId, Long userId) {
        OAuthGrantEntity entity = new OAuthGrantEntity();
        entity.setId(id);
        entity.setTenantId(tenantId);
        entity.setUserId(userId);
        entity.setClientId("client-a");
        entity.setScopesJson("[\"dms:l1:read\"]");
        entity.setResourceScopesJson("{\"domains\":[\"order\"]}");
        entity.setRefreshTokenHash("hash-1");
        entity.setStatus("ACTIVE");
        entity.setExpiresAt(LocalDateTime.of(2027, 1, 30, 10, 0));
        entity.setCreatedAt(LocalDateTime.of(2026, 12, 30, 10, 0));
        entity.setUpdatedAt(LocalDateTime.of(2026, 12, 30, 10, 0));
        return entity;
    }
}
