package com.ld.dms.agent.store;

import com.cxl.ai.copilot.oauth.model.OAuthGrant;
import com.cxl.ai.copilot.oauth.store.OAuthGrantStore;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.common.tenant.TenantContext;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 将 kit OAuthGrant 模型桥接到 agt_oauth_grant 表（MyBatis-Plus，覆盖默认 JdbcClient 存储）。
 * 所有查询与更新 SQL 均显式携带 tenant_id 条件，参数化执行。
 */
public class DmsOAuthGrantStore implements OAuthGrantStore {

    private static final String STATUS_ACTIVE = "ACTIVE";

    private final OAuthGrantMapper grantMapper;
    private final ObjectMapper objectMapper;

    public DmsOAuthGrantStore(OAuthGrantMapper grantMapper, ObjectMapper objectMapper) {
        this.grantMapper = grantMapper;
        this.objectMapper = objectMapper;
    }

    @Override
    public void save(OAuthGrant grant) {
        if (grant == null) {
            throw new IllegalArgumentException("OAuth grant is required");
        }
        long tenantId = requirePositiveLong(grant.tenantId(), "tenantId");
        long userId = requirePositiveLong(grant.userId(), "userId");
        LocalDateTime now = LocalDateTime.now();
        OAuthGrantEntity entity = new OAuthGrantEntity();
        entity.setId(grant.id());
        entity.setTenantId(tenantId);
        entity.setUserId(userId);
        entity.setClientId(grant.clientId());
        entity.setScopesJson(writeJson(grant.scopes()));
        entity.setResourceScopesJson(writeJson(grant.resourceScopes()));
        entity.setRefreshTokenHash(grant.refreshTokenHash());
        entity.setStatus(grant.status() == null || grant.status().isBlank() ? STATUS_ACTIVE : grant.status());
        entity.setExpiresAt(grant.expiresAt());
        entity.setLastUsedAt(grant.lastUsedAt());
        entity.setRevokedAt(grant.revokedAt());
        entity.setExtraJson(grant.extraJson());
        entity.setCreatedAt(grant.createdAt() == null ? now : grant.createdAt());
        entity.setUpdatedAt(grant.updatedAt() == null ? now : grant.updatedAt());
        TenantContext.runInTenant(tenantId, () -> {
            grantMapper.insert(entity);
        });
    }

    @Override
    public Optional<OAuthGrant> findById(String tenantId, Long id) {
        Long tenant = parsePositiveLong(tenantId);
        if (tenant == null || id == null || id <= 0) {
            return Optional.empty();
        }
        OAuthGrantEntity entity = TenantContext.runInTenant(tenant,
                () -> grantMapper.findByIdForTenant(tenant, id));
        return Optional.ofNullable(entity).map(this::toRecord);
    }

    @Override
    public Optional<OAuthGrant> findByRefreshTokenHash(String hash) {
        if (hash == null || hash.isBlank()) {
            return Optional.empty();
        }
        OAuthGrantEntity entity = TenantContext.runIgnoreTenant(
                () -> grantMapper.findByRefreshTokenHash(hash.trim()));
        return Optional.ofNullable(entity).map(this::toRecord);
    }

    @Override
    public boolean rotateRefreshToken(String tenantId, Long grantId, String expectedHash, String nextHash,
                                      LocalDateTime now, LocalDateTime expiresAt) {
        Long tenant = parsePositiveLong(tenantId);
        if (tenant == null || grantId == null || grantId <= 0) {
            return false;
        }
        LocalDateTime effectiveNow = now == null ? LocalDateTime.now() : now;
        int rows = TenantContext.runInTenant(tenant, () -> grantMapper.rotateRefreshToken(
                tenant, grantId, expectedHash, nextHash, effectiveNow, expiresAt));
        return rows == 1;
    }

    @Override
    public void markRevoked(String tenantId, Long grantId, LocalDateTime revokedAt) {
        Long tenant = parsePositiveLong(tenantId);
        if (tenant == null || grantId == null || grantId <= 0) {
            return;
        }
        LocalDateTime effectiveRevokedAt = revokedAt == null ? LocalDateTime.now() : revokedAt;
        TenantContext.runInTenant(tenant, () -> {
            grantMapper.markRevoked(tenant, grantId, effectiveRevokedAt);
        });
    }

    @Override
    public void touchLastUsed(String tenantId, Long grantId, LocalDateTime usedAt) {
        Long tenant = parsePositiveLong(tenantId);
        if (tenant == null || grantId == null || grantId <= 0) {
            return;
        }
        LocalDateTime effectiveUsedAt = usedAt == null ? LocalDateTime.now() : usedAt;
        TenantContext.runInTenant(tenant, () -> {
            grantMapper.touchLastUsed(tenant, grantId, effectiveUsedAt);
        });
    }

    @Override
    public List<OAuthGrant> listByOwner(String tenantId, String userId) {
        Long tenant = parsePositiveLong(tenantId);
        Long owner = parsePositiveLong(userId);
        if (tenant == null || owner == null) {
            return List.of();
        }
        List<OAuthGrantEntity> rows = TenantContext.runInTenant(tenant,
                () -> grantMapper.listByOwner(tenant, owner));
        return toRecords(rows);
    }

    /**
     * 租户管理员视角：查询本租户内全部授权记录。
     */
    public List<OAuthGrant> listByTenant(String tenantId) {
        Long tenant = parsePositiveLong(tenantId);
        if (tenant == null) {
            return List.of();
        }
        List<OAuthGrantEntity> rows = TenantContext.runInTenant(tenant,
                () -> grantMapper.listByTenant(tenant));
        return toRecords(rows);
    }

    /**
     * 本人撤销：仅允许撤销归属当前租户与当前用户的授权。
     */
    public boolean revokeByOwner(String tenantId, String userId, Long grantId, LocalDateTime revokedAt) {
        Long tenant = parsePositiveLong(tenantId);
        Long owner = parsePositiveLong(userId);
        if (tenant == null || owner == null || grantId == null || grantId <= 0) {
            return false;
        }
        LocalDateTime effectiveRevokedAt = revokedAt == null ? LocalDateTime.now() : revokedAt;
        int rows = TenantContext.runInTenant(tenant, () -> grantMapper.revokeByOwner(
                tenant, owner, grantId, effectiveRevokedAt));
        return rows == 1;
    }

    /**
     * 租户管理员撤销：按租户范围撤销任意授权。
     */
    public boolean revokeByTenant(String tenantId, Long grantId, LocalDateTime revokedAt) {
        Long tenant = parsePositiveLong(tenantId);
        if (tenant == null || grantId == null || grantId <= 0) {
            return false;
        }
        LocalDateTime effectiveRevokedAt = revokedAt == null ? LocalDateTime.now() : revokedAt;
        int rows = TenantContext.runInTenant(tenant, () -> grantMapper.markRevoked(
                tenant, grantId, effectiveRevokedAt));
        return rows == 1;
    }

    private List<OAuthGrant> toRecords(List<OAuthGrantEntity> rows) {
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        return rows.stream().map(this::toRecord).toList();
    }

    private OAuthGrant toRecord(OAuthGrantEntity entity) {
        return new OAuthGrant(
                entity.getId(),
                String.valueOf(entity.getTenantId()),
                String.valueOf(entity.getUserId()),
                entity.getClientId(),
                readStringList(entity.getScopesJson()),
                readMap(entity.getResourceScopesJson()),
                entity.getRefreshTokenHash(),
                entity.getStatus(),
                entity.getExpiresAt(),
                entity.getLastUsedAt(),
                entity.getRevokedAt(),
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

    private Map<String, List<String>> readMap(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            Map<String, List<String>> parsed = objectMapper.readValue(
                    json, new TypeReference<Map<String, List<String>>>() { });
            if (parsed == null) {
                return Map.of();
            }
            Map<String, List<String>> copy = new LinkedHashMap<>();
            parsed.forEach((key, value) -> copy.put(key, value == null ? List.of() : List.copyOf(value)));
            return copy;
        } catch (Exception ex) {
            return Map.of();
        }
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to serialize OAuth grant metadata", ex);
        }
    }

    private long requirePositiveLong(String value, String field) {
        Long parsed = parsePositiveLong(value);
        if (parsed == null) {
            throw new IllegalArgumentException("Invalid " + field + ": " + value);
        }
        return parsed;
    }

    private Long parsePositiveLong(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            long parsed = Long.parseLong(value.trim());
            return parsed > 0 ? parsed : null;
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
