package com.ld.dms.assistant.store;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.cxl.ai.copilot.assistant.store.AssistantSession;
import com.cxl.ai.copilot.assistant.store.AssistantSessionStore;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * 基于 MyBatis-Plus 的助手会话存储：BIGINT 租户/用户隔离，deleted_at + delete_token = id 软删除。
 */
@Component
public class DmsAssistantSessionStore implements AssistantSessionStore {

    static final String DEFAULT_AUDIENCE = "DEFAULT";

    private final AssistantSessionMapper sessionMapper;
    private final AssistantMessageMapper messageMapper;

    public DmsAssistantSessionStore(AssistantSessionMapper sessionMapper,
                                    AssistantMessageMapper messageMapper) {
        this.sessionMapper = sessionMapper;
        this.messageMapper = messageMapper;
    }

    @Override
    public void save(AssistantSession session) {
        Objects.requireNonNull(session, "session");
        long tenantId = AssistantStoreSupport.tenantId(session.tenantId());
        long userId = AssistantStoreSupport.userId(session.userId());
        long id = AssistantStoreSupport.positiveId("sessionId", session.id());
        AssistantSessionEntity entity = new AssistantSessionEntity();
        entity.setId(id);
        entity.setTenantId(tenantId);
        entity.setUserId(userId);
        entity.setAudience(audience(session.audience()));
        entity.setTitle(session.title() == null ? "新会话" : session.title());
        entity.setLastPagePath(session.lastPagePath());
        entity.setMessageCount(session.messageCount());
        entity.setDeletedAt(session.deleted() ? session.updatedAt() : null);
        entity.setDeleteToken(session.deleted() ? id : 0L);
        entity.setExtraJson(session.extraJson());
        entity.setCreatedAt(session.createdAt());
        entity.setUpdatedAt(session.updatedAt());
        AssistantStoreSupport.withTenant(tenantId, () -> sessionMapper.insert(entity));
    }

    @Override
    public void update(AssistantSession session) {
        Objects.requireNonNull(session, "session");
        long tenantId = AssistantStoreSupport.tenantId(session.tenantId());
        long id = AssistantStoreSupport.positiveId("sessionId", session.id());
        LocalDateTime updatedAt = session.updatedAt() == null ? LocalDateTime.now() : session.updatedAt();
        LambdaUpdateWrapper<AssistantSessionEntity> wrapper = new LambdaUpdateWrapper<AssistantSessionEntity>()
                .eq(AssistantSessionEntity::getTenantId, tenantId)
                .eq(AssistantSessionEntity::getId, id)
                .set(AssistantSessionEntity::getTitle, session.title())
                .set(AssistantSessionEntity::getLastPagePath, session.lastPagePath())
                .set(AssistantSessionEntity::getMessageCount, session.messageCount())
                .set(AssistantSessionEntity::getDeletedAt, session.deleted() ? updatedAt : null)
                .set(AssistantSessionEntity::getDeleteToken, session.deleted() ? id : 0L)
                .set(AssistantSessionEntity::getUpdatedAt, updatedAt);
        AssistantStoreSupport.withTenant(tenantId, () -> sessionMapper.update(null, wrapper));
    }

    @Override
    public Optional<AssistantSession> findById(String tenantId, Long id) {
        long tenant = AssistantStoreSupport.tenantId(tenantId);
        long sessionId = AssistantStoreSupport.positiveId("sessionId", id);
        AssistantSessionEntity entity = AssistantStoreSupport.withTenant(tenant, () ->
                sessionMapper.selectOne(new LambdaQueryWrapper<AssistantSessionEntity>()
                        .eq(AssistantSessionEntity::getTenantId, tenant)
                        .eq(AssistantSessionEntity::getId, sessionId)));
        return Optional.ofNullable(entity).map(DmsAssistantSessionStore::toRecord);
    }

    @Override
    public List<AssistantSession> listActive(String tenantId, String userId, String audience) {
        long tenant = AssistantStoreSupport.tenantId(tenantId);
        long user = AssistantStoreSupport.userId(userId);
        String targetAudience = audience(audience);
        List<AssistantSessionEntity> rows = AssistantStoreSupport.withTenant(tenant, () ->
                sessionMapper.selectList(new LambdaQueryWrapper<AssistantSessionEntity>()
                        .eq(AssistantSessionEntity::getTenantId, tenant)
                        .eq(AssistantSessionEntity::getUserId, user)
                        .eq(AssistantSessionEntity::getAudience, targetAudience)
                        .isNull(AssistantSessionEntity::getDeletedAt)
                        .orderByDesc(AssistantSessionEntity::getUpdatedAt)
                        .orderByDesc(AssistantSessionEntity::getId)));
        return rows.stream().map(DmsAssistantSessionStore::toRecord).toList();
    }

    @Override
    public int purgeExpired(LocalDateTime before) {
        if (before == null) {
            throw new IllegalArgumentException("before 不能为空");
        }
        List<AssistantSessionMapper.ExpiredSession> expired = sessionMapper.selectExpired(before);
        int removed = 0;
        for (AssistantSessionMapper.ExpiredSession session : expired) {
            if (session == null || session.id() == null || session.tenantId() == null) {
                continue;
            }
            long tenantId = AssistantStoreSupport.tenantId(String.valueOf(session.tenantId()));
            long sessionId = AssistantStoreSupport.positiveId("sessionId", session.id());
            Integer deleted = AssistantStoreSupport.withTenant(tenantId, () -> {
                messageMapper.delete(new LambdaQueryWrapper<AssistantMessageEntity>()
                        .eq(AssistantMessageEntity::getTenantId, tenantId)
                        .eq(AssistantMessageEntity::getSessionId, sessionId));
                return sessionMapper.delete(new LambdaQueryWrapper<AssistantSessionEntity>()
                        .eq(AssistantSessionEntity::getTenantId, tenantId)
                        .eq(AssistantSessionEntity::getId, sessionId));
            });
            removed += deleted == null ? 0 : deleted;
        }
        return removed;
    }

    private static String audience(String value) {
        return value == null || value.isBlank() ? DEFAULT_AUDIENCE : value;
    }

    private static AssistantSession toRecord(AssistantSessionEntity entity) {
        return new AssistantSession(
                entity.getId(),
                String.valueOf(entity.getTenantId()),
                String.valueOf(entity.getUserId()),
                audience(entity.getAudience()),
                entity.getTitle(),
                entity.getLastPagePath(),
                entity.getMessageCount() == null ? 0 : entity.getMessageCount(),
                entity.getDeletedAt() != null,
                entity.getExtraJson(),
                entity.getCreatedAt(),
                entity.getUpdatedAt()
        );
    }
}
