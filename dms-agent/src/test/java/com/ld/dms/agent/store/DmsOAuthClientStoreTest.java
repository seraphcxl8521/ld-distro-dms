package com.ld.dms.agent.store;

import com.cxl.ai.copilot.oauth.model.OAuthClient;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.common.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DmsOAuthClientStoreTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private OAuthClientMapper clientMapper;
    private DmsOAuthClientStore store;

    @BeforeEach
    void setUp() {
        clientMapper = mock(OAuthClientMapper.class);
        store = new DmsOAuthClientStore(clientMapper, objectMapper);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void findByClientIdScopesLookupToCurrentTenant() {
        when(clientMapper.findByClientIdForTenant("client-a", 1L)).thenReturn(entity(10L, 1L, "client-a"));

        OAuthClient client = TenantContext.runInTenant(1L, () -> {
            return store.findByClientId(" client-a ").orElseThrow();
        });

        assertThat(client.id()).isEqualTo(10L);
        assertThat(client.tenantId()).isEqualTo("1");
        assertThat(client.clientId()).isEqualTo("client-a");
        assertThat(client.clientName()).isEqualTo("Client A");
        assertThat(client.redirectUris()).containsExactly("http://localhost:5173/callback");
        assertThat(client.allowedScopes()).containsExactly("dms:l1:read");
        assertThat(client.dcrRegistered()).isTrue();
        assertThat(client.status()).isEqualTo("ACTIVE");
        verify(clientMapper).findByClientIdForTenant("client-a", 1L);
    }

    @Test
    void findByClientIdWithoutTenantContextOnlyMatchesGlobalClients() {
        when(clientMapper.findByClientIdForTenant("client-a", null)).thenReturn(null);

        assertThat(store.findByClientId("client-a")).isEmpty();

        verify(clientMapper).findByClientIdForTenant("client-a", null);
    }

    @Test
    void crossTenantClientIsNotVisible() {
        when(clientMapper.findByClientIdForTenant("tenant-2-client", 1L)).thenReturn(null);

        assertThat(TenantContext.runInTenant(1L, () -> {
            return store.findByClientId("tenant-2-client");
        })).isEmpty();
    }

    @Test
    void saveSerializesClientMetadataAndRejectsForeignTenant() {
        OAuthClient client = new OAuthClient(99L, null, "dcr_1", "DCR Client",
                List.of("http://localhost:5173/cb"), List.of("dms:l1:read"), true, "ACTIVE", null,
                null, null);

        store.save(client);

        ArgumentCaptor<OAuthClientEntity> captor = ArgumentCaptor.forClass(OAuthClientEntity.class);
        verify(clientMapper).insert(captor.capture());
        OAuthClientEntity saved = captor.getValue();
        assertThat(saved.getId()).isEqualTo(99L);
        assertThat(saved.getTenantId()).isNull();
        assertThat(saved.getClientId()).isEqualTo("dcr_1");
        assertThat(saved.getRedirectUrisJson()).isEqualTo("[\"http://localhost:5173/cb\"]");
        assertThat(saved.getAllowedScopesJson()).isEqualTo("[\"dms:l1:read\"]");
        assertThat(saved.getDcrRegistered()).isTrue();
        assertThat(saved.getStatus()).isEqualTo("ACTIVE");
        assertThat(saved.getCreatedAt()).isNotNull();
        assertThat(saved.getUpdatedAt()).isNotNull();

        OAuthClient foreign = new OAuthClient(100L, "2", "dcr_2", "Foreign",
                List.of("http://localhost:5173/cb"), List.of("dms:l1:read"), true, "ACTIVE", null,
                null, null);
        TenantContext.runInTenant(1L, () -> {
            assertThatThrownBy(() -> store.save(foreign)).isInstanceOf(IllegalArgumentException.class);
        });
        verify(clientMapper, times(1)).insert(any(OAuthClientEntity.class));
    }

    @Test
    void findByClientIdsKeepsOrderAndSkipsMissing() {
        when(clientMapper.findByClientIdForTenant("c1", null)).thenReturn(entity(1L, null, "c1"));
        when(clientMapper.findByClientIdForTenant("missing", null)).thenReturn(null);
        when(clientMapper.findByClientIdForTenant("c2", null)).thenReturn(entity(2L, null, "c2"));

        List<OAuthClient> clients = store.findByClientIds(List.of("c1", "missing", "c2"));

        assertThat(clients).extracting(OAuthClient::clientId).containsExactly("c1", "c2");
        assertThat(clients.get(0).tenantId()).isNull();
    }

    private OAuthClientEntity entity(Long id, Long tenantId, String clientId) {
        OAuthClientEntity entity = new OAuthClientEntity();
        entity.setId(id);
        entity.setTenantId(tenantId);
        entity.setClientId(clientId);
        entity.setClientName("Client A");
        entity.setRedirectUrisJson("[\"http://localhost:5173/callback\"]");
        entity.setAllowedScopesJson("[\"dms:l1:read\"]");
        entity.setDcrRegistered(true);
        entity.setStatus("ACTIVE");
        entity.setCreatedAt(LocalDateTime.of(2026, 12, 30, 10, 0));
        entity.setUpdatedAt(LocalDateTime.of(2026, 12, 30, 10, 0));
        return entity;
    }
}
