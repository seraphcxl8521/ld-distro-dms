package com.ld.dms.integration.application.callback;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.page.PageQuery;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.integration.domain.CallbackEventType;
import com.ld.dms.integration.domain.CallbackLogEntity;
import com.ld.dms.integration.domain.CallbackProcessStatus;
import com.ld.dms.integration.infrastructure.mapper.CallbackLogMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;

/**
 * 回调日志独立事务状态机与租户只读查询服务：
 * 占位/重跑抢占、成功/失败留痕均使用 REQUIRES_NEW 独立事务，确保下游业务回滚不影响日志状态落盘。
 */
@Service
public class CallbackLogTransactionService {

    static final int MAX_ERROR_MESSAGE_LENGTH = 500;
    private static final String SORT_BY_CREATED_AT = "createdAt";
    private static final String SORT_BY_ID = "id";

    private final CallbackLogMapper callbackLogMapper;

    public CallbackLogTransactionService(CallbackLogMapper callbackLogMapper) {
        this.callbackLogMapper = callbackLogMapper;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public CallbackClaimResult claimOrReplay(long tenantId, String channelCode, String eventId,
                                             CallbackEventType eventType, String sanitizedPayloadJson) {
        CallbackLogEntity entity = new CallbackLogEntity();
        entity.setTenantId(tenantId);
        entity.setChannelCode(channelCode);
        entity.setEventId(eventId);
        entity.setEventType(eventType.name());
        entity.setPayloadJson(sanitizedPayloadJson);
        entity.setProcessStatus(CallbackProcessStatus.RECEIVED.name());
        try {
            callbackLogMapper.insert(entity);
            return CallbackClaimResult.proceed(entity.getId());
        } catch (DuplicateKeyException e) {
            CallbackLogEntity existing = callbackLogMapper.selectOne(new LambdaQueryWrapper<CallbackLogEntity>()
                    .eq(CallbackLogEntity::getTenantId, tenantId)
                    .eq(CallbackLogEntity::getChannelCode, channelCode)
                    .eq(CallbackLogEntity::getEventId, eventId));
            if (existing == null) {
                throw new BusinessException(ErrorCode.CONFLICT, "回调事件正在处理中，请稍后重试");
            }
            CallbackProcessStatus status = CallbackProcessStatus.valueOf(existing.getProcessStatus());
            if (status == CallbackProcessStatus.PROCESSED) {
                return CallbackClaimResult.replay(existing.getId(), existing.getExtraJson());
            }
            if (status == CallbackProcessStatus.RECEIVED) {
                throw new BusinessException(ErrorCode.CONFLICT, "回调事件正在处理中，请稍后重试");
            }
            int updated = callbackLogMapper.update(null, new LambdaUpdateWrapper<CallbackLogEntity>()
                    .eq(CallbackLogEntity::getId, existing.getId())
                    .eq(CallbackLogEntity::getProcessStatus, CallbackProcessStatus.FAILED.name())
                    .set(CallbackLogEntity::getProcessStatus, CallbackProcessStatus.RECEIVED.name())
                    .set(CallbackLogEntity::getPayloadJson, sanitizedPayloadJson)
                    .set(CallbackLogEntity::getErrorMessage, null));
            if (updated != 1) {
                throw new BusinessException(ErrorCode.CONFLICT, "回调事件正在处理中，请稍后重试");
            }
            return CallbackClaimResult.proceed(existing.getId());
        }
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markProcessed(long logId, String resultSummaryJson) {
        callbackLogMapper.update(null, new LambdaUpdateWrapper<CallbackLogEntity>()
                .eq(CallbackLogEntity::getId, logId)
                .set(CallbackLogEntity::getProcessStatus, CallbackProcessStatus.PROCESSED.name())
                .set(CallbackLogEntity::getErrorMessage, null)
                .set(CallbackLogEntity::getExtraJson, resultSummaryJson));
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markFailed(long logId, String errorMessage) {
        callbackLogMapper.update(null, new LambdaUpdateWrapper<CallbackLogEntity>()
                .eq(CallbackLogEntity::getId, logId)
                .set(CallbackLogEntity::getProcessStatus, CallbackProcessStatus.FAILED.name())
                .set(CallbackLogEntity::getErrorMessage, truncateErrorMessage(errorMessage)));
    }

    public PageResult<CallbackLogItemView> pageCallbacks(CallbackLogQuery query) {
        return pageCallbacks(query, true);
    }

    public PageResult<CallbackLogItemView> pageCallbacks(CallbackLogQuery query, boolean searchCount) {
        long tenantId = TenantContext.requireTenantId();
        CallbackLogQuery q = query == null
                ? new CallbackLogQuery(null, null, null, null, null, null, null, null, 1, 20) : query;
        PageQuery page = new PageQuery(q.pageNo(), q.pageSize()).validate();
        validateRange(q.from(), q.to());
        String sortBy = normalizeSortBy(q.sortBy());
        boolean asc = normalizeSortDir(q.sortDir());

        LambdaQueryWrapper<CallbackLogEntity> wrapper = new LambdaQueryWrapper<CallbackLogEntity>()
                .eq(CallbackLogEntity::getTenantId, tenantId)
                .eq(notBlank(q.channelCode()), CallbackLogEntity::getChannelCode, trim(q.channelCode()))
                .eq(q.eventType() != null, CallbackLogEntity::getEventType,
                        q.eventType() == null ? null : q.eventType().name())
                .eq(q.processStatus() != null, CallbackLogEntity::getProcessStatus,
                        q.processStatus() == null ? null : q.processStatus().name())
                .eq(notBlank(q.eventId()), CallbackLogEntity::getEventId, trim(q.eventId()))
                .ge(q.from() != null, CallbackLogEntity::getCreatedAt, q.from())
                .lt(q.to() != null, CallbackLogEntity::getCreatedAt, q.to());
        switch (sortBy) {
            case SORT_BY_CREATED_AT -> wrapper.orderBy(true, asc, CallbackLogEntity::getCreatedAt)
                    .orderBy(true, asc, CallbackLogEntity::getId);
            case "channelCode" -> wrapper.orderBy(true, asc, CallbackLogEntity::getChannelCode)
                    .orderBy(true, asc, CallbackLogEntity::getId);
            case "eventType" -> wrapper.orderBy(true, asc, CallbackLogEntity::getEventType)
                    .orderBy(true, asc, CallbackLogEntity::getId);
            case "processStatus" -> wrapper.orderBy(true, asc, CallbackLogEntity::getProcessStatus)
                    .orderBy(true, asc, CallbackLogEntity::getId);
            case "eventId" -> wrapper.orderBy(true, asc, CallbackLogEntity::getEventId)
                    .orderBy(true, asc, CallbackLogEntity::getId);
            case "errorMessage" -> wrapper.orderBy(true, asc, CallbackLogEntity::getErrorMessage)
                    .orderBy(true, asc, CallbackLogEntity::getId);
            case "updatedAt" -> wrapper.orderBy(true, asc, CallbackLogEntity::getUpdatedAt)
                    .orderBy(true, asc, CallbackLogEntity::getId);
            default -> wrapper.orderBy(true, asc, CallbackLogEntity::getId);
        }
        Page<CallbackLogEntity> pageResult = callbackLogMapper.selectPage(
                new Page<>(page.pageNo(), page.pageSize(), searchCount), wrapper);
        long totalCount = pageResult == null ? 0L : pageResult.getTotal();
        List<CallbackLogEntity> rows = pageResult == null ? null : pageResult.getRecords();
        List<CallbackLogItemView> items = rows == null ? List.of()
                : rows.stream().map(CallbackLogTransactionService::toItemView).toList();
        return new PageResult<>(items, totalCount, page.pageNo(), page.pageSize());
    }

    public CallbackLogDetailView getCallbackDetail(long id) {
        long tenantId = TenantContext.requireTenantId();
        CallbackLogEntity entity = callbackLogMapper.selectOne(new LambdaQueryWrapper<CallbackLogEntity>()
                .eq(CallbackLogEntity::getTenantId, tenantId)
                .eq(CallbackLogEntity::getId, id));
        if (entity == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "回调日志不存在");
        }
        return new CallbackLogDetailView(
                entity.getId(),
                entity.getChannelCode(),
                entity.getEventId(),
                CallbackEventType.valueOf(entity.getEventType()),
                entity.getPayloadJson(),
                CallbackProcessStatus.valueOf(entity.getProcessStatus()),
                entity.getErrorMessage(),
                entity.getExtraJson(),
                entity.getCreatedAt(),
                entity.getUpdatedAt());
    }

    static String truncateErrorMessage(String errorMessage) {
        if (errorMessage == null) {
            return null;
        }
        String firstLine = "";
        for (String line : errorMessage.split("\\R")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("at ") || trimmed.startsWith("Caused by:")
                    || trimmed.matches("^\\.\\.\\. \\d+ more$")) {
                continue;
            }
            firstLine = trimmed;
            break;
        }
        String cleaned = firstLine.replaceAll("[\\r\\n\\t]+", " ").trim();
        return cleaned.length() <= MAX_ERROR_MESSAGE_LENGTH
                ? cleaned : cleaned.substring(0, MAX_ERROR_MESSAGE_LENGTH);
    }

    private static void validateRange(LocalDateTime from, LocalDateTime to) {
        if (from != null && to != null && !from.isBefore(to)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "时间范围必须满足 from < to");
        }
    }

    private static final java.util.Set<String> SORTABLE_FIELDS = java.util.Set.of(
            SORT_BY_CREATED_AT, SORT_BY_ID, "channelCode", "eventType", "processStatus",
            "eventId", "errorMessage", "updatedAt");

    private static String normalizeSortBy(String sortBy) {
        if (!notBlank(sortBy)) {
            return SORT_BY_ID;
        }
        String trimmed = sortBy.trim();
        if (SORTABLE_FIELDS.contains(trimmed)) {
            return trimmed;
        }
        throw new BusinessException(ErrorCode.BAD_REQUEST,
                "sortBy 仅支持 id、createdAt、channelCode、eventType、processStatus、eventId、errorMessage、updatedAt");
    }

    private static boolean normalizeSortDir(String sortDir) {
        if (!notBlank(sortDir)) {
            return false;
        }
        String normalized = sortDir.trim().toLowerCase(Locale.ROOT);
        if ("asc".equals(normalized)) {
            return true;
        }
        if ("desc".equals(normalized)) {
            return false;
        }
        throw new BusinessException(ErrorCode.BAD_REQUEST, "sortDir 仅支持 asc 或 desc");
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }

    private static String trim(String value) {
        return value == null ? null : value.trim();
    }

    private static CallbackLogItemView toItemView(CallbackLogEntity entity) {
        return new CallbackLogItemView(
                entity.getId(),
                entity.getChannelCode(),
                entity.getEventId(),
                CallbackEventType.valueOf(entity.getEventType()),
                CallbackProcessStatus.valueOf(entity.getProcessStatus()),
                entity.getErrorMessage(),
                entity.getCreatedAt(),
                entity.getUpdatedAt());
    }
}
