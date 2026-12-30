package com.ld.dms.agent.store;

import com.cxl.ai.copilot.oauth.model.OAuthClient;
import com.cxl.ai.copilot.oauth.store.OAuthClientStore;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.common.tenant.TenantContext;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * 将 kit OAuthClient 模型桥接到 agt_oauth_client 表（MyBatis-Plus，覆盖默认 JdbcClient 存储）。
 */
public class DmsOAuthClientStore implements OAuthClientStore {

    private final OAuthClientMapper clientMapper;
    private final ObjectMapper objectMapper;

    public DmsOAuthClientStore(OAuthClientMapper clientMapper, ObjectMapper objectMapper) {
        this.clientMapper = clientMapper;
        this.objectMapper = objectMapper;
    }

    @Override
    public Optional<OAuthClient> findByClientId(String clientId) {
        if (clientId == null || clientId.isBlank()) {
            return Optional.empty();
        }
        OAuthClientEntity entity = clientMapper.findByClientIdForTenant(
                clientId.trim(), TenantContext.getTenantId());
        return Optional.ofNullable(entity).map(this::toRecord);
    }

    @Override
    public void save(OAuthClient client) {
        if (client == null) {
            throw new IllegalArgumentException("OAuth client is required");
        }
        Long tenantId = parseNullableLong(client.tenantId());
        Long contextTenantId = TenantContext.getTenantId();
        if (tenantId != null && contextTenantId != null && !tenantId.equals(contextTenantId)) {
            throw new IllegalArgumentException("OAuth client tenant does not match current tenant");
        }
        LocalDateTime now = LocalDateTime.now();
        OAuthClientEntity entity = new OAuthClientEntity();
        entity.setId(client.id());
        entity.setTenantId(tenantId);
        entity.setClientId(client.clientId());
        entity.setClientName(client.clientName());
        entity.setRedirectUrisJson(writeJson(client.redirectUris()));
        entity.setAllowedScopesJson(writeJson(client.allowedScopes()));
        entity.setDcrRegistered(client.dcrRegistered());
        entity.setStatus(client.status());
        entity.setExtraJson(client.extraJson());
        entity.setCreatedAt(client.createdAt() == null ? now : client.createdAt());
        entity.setUpdatedAt(client.updatedAt() == null ? now : client.updatedAt());
        clientMapper.insert(entity);
    }

    @Override
    public List<OAuthClient> findByClientIds(Collection<String> clientIds) {
        if (clientIds == null || clientIds.isEmpty()) {
            return List.of();
        }
        List<OAuthClient> result = new ArrayList<>();
        for (String clientId : clientIds) {
            findByClientId(clientId).ifPresent(result::add);
        }
        return List.copyOf(result);
    }

    private OAuthClient toRecord(OAuthClientEntity entity) {
        return new OAuthClient(
                entity.getId(),
                entity.getTenantId() == null ? null : String.valueOf(entity.getTenantId()),
                entity.getClientId(),
                entity.getClientName(),
                readStringList(entity.getRedirectUrisJson()),
                readStringList(entity.getAllowedScopesJson()),
                Boolean.TRUE.equals(entity.getDcrRegistered()),
                entity.getStatus(),
                entity.getExtraJson(),
                entity.getCreatedAt(),
                entity.getUpdatedAt()
        );
    }

    private List<String> readStringList(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            List<String> parsed = objectMapper.readValue(json, new TypeReference<List<String>>() { });
            return parsed == null ? List.of() : List.copyOf(parsed);
        } catch (Exception ex) {
            return List.of();
        }
    }

    private String writeJson(List<String> values) {
        try {
            return objectMapper.writeValueAsString(values == null ? List.of() : values);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to serialize OAuth client metadata", ex);
        }
    }

    private Long parseNullableLong(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            long parsed = Long.parseLong(value.trim());
            if (parsed <= 0) {
                throw new IllegalArgumentException("tenantId must be positive");
            }
            return parsed;
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Invalid tenantId: " + value);
        }
    }
}
