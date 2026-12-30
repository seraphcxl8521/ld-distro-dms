package com.ld.dms.assistant.store;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cxl.ai.copilot.assistant.store.AssistantMessage;
import com.cxl.ai.copilot.assistant.store.AssistantMessageStore;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * 基于 MyBatis-Plus 的助手消息存储：BIGINT 租户/用户隔离，承载反馈与 JSON 引用/路由字段。
 */
@Component
public class DmsAssistantMessageStore implements AssistantMessageStore {

    private final AssistantMessageMapper messageMapper;

    public DmsAssistantMessageStore(AssistantMessageMapper messageMapper) {
        this.messageMapper = messageMapper;
    }

    @Override
    public void save(AssistantMessage message) {
        Objects.requireNonNull(message, "message");
        long tenantId = AssistantStoreSupport.tenantId(message.tenantId());
        long userId = AssistantStoreSupport.userId(message.userId());
        long id = AssistantStoreSupport.positiveId("messageId", message.id());
        long sessionId = AssistantStoreSupport.positiveId("sessionId", message.sessionId());
        AssistantMessageEntity entity = new AssistantMessageEntity();
        entity.setId(id);
        entity.setTenantId(tenantId);
        entity.setSessionId(sessionId);
        entity.setUserId(userId);
        entity.setRole(message.role());
        entity.setContent(message.content());
        entity.setPagePath(message.pagePath());
        entity.setReferencesJson(message.referencesJson());
        entity.setRoutesJson(message.routesJson());
        entity.setModel(message.model());
        entity.setPromptTokens(message.promptTokens());
        entity.setCompletionTokens(message.completionTokens());
        entity.setLatencyMs(message.latencyMs());
        entity.setFallbackMode(message.fallbackMode());
        entity.setFeedback(message.feedback());
        entity.setFeedbackReason(message.feedbackReason());
        entity.setExtraJson(message.extraJson());
        entity.setCreatedAt(message.createdAt());
        entity.setUpdatedAt(message.updatedAt());
        AssistantStoreSupport.withTenant(tenantId, () -> messageMapper.insert(entity));
    }

    @Override
    public void updateFeedback(String tenantId, Long messageId, String feedback, String reason) {
        long tenant = AssistantStoreSupport.tenantId(tenantId);
        long id = AssistantStoreSupport.positiveId("messageId", messageId);
        LambdaUpdateWrapper<AssistantMessageEntity> wrapper = new LambdaUpdateWrapper<AssistantMessageEntity>()
                .eq(AssistantMessageEntity::getTenantId, tenant)
                .eq(AssistantMessageEntity::getId, id)
                .set(AssistantMessageEntity::getFeedback, feedback)
                .set(AssistantMessageEntity::getFeedbackReason, reason)
                .set(AssistantMessageEntity::getUpdatedAt, LocalDateTime.now());
        AssistantStoreSupport.withTenant(tenant, () -> messageMapper.update(null, wrapper));
    }

    @Override
    public Optional<AssistantMessage> findById(String tenantId, Long id) {
        long tenant = AssistantStoreSupport.tenantId(tenantId);
        long messageId = AssistantStoreSupport.positiveId("messageId", id);
        AssistantMessageEntity entity = AssistantStoreSupport.withTenant(tenant, () ->
                messageMapper.selectOne(new LambdaQueryWrapper<AssistantMessageEntity>()
                        .eq(AssistantMessageEntity::getTenantId, tenant)
                        .eq(AssistantMessageEntity::getId, messageId)));
        return Optional.ofNullable(entity).map(DmsAssistantMessageStore::toRecord);
    }

    @Override
    public List<AssistantMessage> listBySession(String tenantId, String userId, Long sessionId) {
        long tenant = AssistantStoreSupport.tenantId(tenantId);
        long user = AssistantStoreSupport.userId(userId);
        long session = AssistantStoreSupport.positiveId("sessionId", sessionId);
        List<AssistantMessageEntity> rows = AssistantStoreSupport.withTenant(tenant, () ->
                messageMapper.selectList(new LambdaQueryWrapper<AssistantMessageEntity>()
                        .eq(AssistantMessageEntity::getTenantId, tenant)
                        .eq(AssistantMessageEntity::getUserId, user)
                        .eq(AssistantMessageEntity::getSessionId, session)
                        .orderByAsc(AssistantMessageEntity::getCreatedAt)
                        .orderByAsc(AssistantMessageEntity::getId)));
        return rows.stream().map(DmsAssistantMessageStore::toRecord).toList();
    }

    @Override
    public List<AssistantMessage> latestBySession(String tenantId, String userId, Long sessionId, int limit) {
        if (limit <= 0) {
            return List.of();
        }
        long tenant = AssistantStoreSupport.tenantId(tenantId);
        long user = AssistantStoreSupport.userId(userId);
        long session = AssistantStoreSupport.positiveId("sessionId", sessionId);
        IPage<AssistantMessageEntity> page = AssistantStoreSupport.withTenant(tenant, () ->
                messageMapper.selectPage(new Page<>(1, limit, false),
                        new LambdaQueryWrapper<AssistantMessageEntity>()
                                .eq(AssistantMessageEntity::getTenantId, tenant)
                                .eq(AssistantMessageEntity::getUserId, user)
                                .eq(AssistantMessageEntity::getSessionId, session)
                                .orderByDesc(AssistantMessageEntity::getCreatedAt)
                                .orderByDesc(AssistantMessageEntity::getId)));
        List<AssistantMessageEntity> rows = page == null || page.getRecords() == null
                ? List.of() : page.getRecords();
        List<AssistantMessage> ordered = new ArrayList<>(rows.size());
        for (AssistantMessageEntity row : rows) {
            ordered.add(DmsAssistantMessageStore.toRecord(row));
        }
        Collections.reverse(ordered);
        return ordered;
    }

    @Override
    public int deleteBySession(String tenantId, Long sessionId) {
        long tenant = AssistantStoreSupport.tenantId(tenantId);
        long session = AssistantStoreSupport.positiveId("sessionId", sessionId);
        Integer deleted = AssistantStoreSupport.withTenant(tenant, () ->
                messageMapper.delete(new LambdaQueryWrapper<AssistantMessageEntity>()
                        .eq(AssistantMessageEntity::getTenantId, tenant)
                        .eq(AssistantMessageEntity::getSessionId, session)));
        return deleted == null ? 0 : deleted;
    }

    private static AssistantMessage toRecord(AssistantMessageEntity entity) {
        return new AssistantMessage(
                entity.getId(),
                String.valueOf(entity.getTenantId()),
                entity.getSessionId(),
                String.valueOf(entity.getUserId()),
                entity.getRole(),
                entity.getContent(),
                entity.getPagePath(),
                entity.getReferencesJson(),
                entity.getRoutesJson(),
                entity.getModel(),
                entity.getPromptTokens() == null ? 0 : entity.getPromptTokens(),
                entity.getCompletionTokens() == null ? 0 : entity.getCompletionTokens(),
                entity.getLatencyMs() == null ? 0 : entity.getLatencyMs(),
                entity.getFallbackMode(),
                entity.getFeedback(),
                entity.getFeedbackReason(),
                entity.getExtraJson(),
                entity.getCreatedAt(),
                entity.getUpdatedAt()
        );
    }
}
