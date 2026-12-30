package com.ld.dms.app.audit;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ld.dms.app.infrastructure.audit.AuditLogEntity;
import com.ld.dms.app.infrastructure.mapper.AuditLogMapper;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.page.PageQuery;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.query.SortDir;
import com.ld.dms.common.query.TimeRangeValidator;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;

/**
 * 租户端操作日志只读查询：显式限定 tenant_id（Mapper 忽略租户拦截器），
 * 排序白名单仅允许 createdAt / id。
 */
@Service
public class AuditLogQueryService {

    private static final String SORT_CREATED_AT = "createdAt";
    private static final String SORT_ID = "id";

    private final AuditLogMapper auditLogMapper;

    public AuditLogQueryService(AuditLogMapper auditLogMapper) {
        this.auditLogMapper = auditLogMapper;
    }

    public PageResult<AuditLogItemView> pageTenantLogs(long tenantId, AuditLogQuery query) {
        return pageTenantLogs(tenantId, query, true);
    }

    public PageResult<AuditLogItemView> pageTenantLogs(long tenantId, AuditLogQuery query, boolean searchCount) {
        AuditLogQuery q = query == null
                ? new AuditLogQuery(null, null, null, null, null, null, null, null, 1, 20) : query;
        PageQuery page = new PageQuery(q.pageNo(), q.pageSize()).validate();
        TimeRangeValidator.validateOptionalRange(q.from(), q.to());
        String sortColumn = resolveSortColumn(q.sortBy());
        boolean asc = SortDir.parse(q.sortDir()) == SortDir.ASC;

        QueryWrapper<AuditLogEntity> wrapper = new QueryWrapper<AuditLogEntity>()
                .eq("tenant_id", tenantId)
                .eq(q.operatorId() != null, "operator_id", q.operatorId())
                .eq(notBlank(q.channel()), "channel", trim(q.channel()))
                .like(notBlank(q.action()), "action", trim(q.action()))
                .eq(notBlank(q.result()), "result", trim(q.result()))
                .ge(q.from() != null, "created_at", q.from())
                .lt(q.to() != null, "created_at", q.to())
                .orderBy(true, asc, sortColumn)
                .orderBy(true, asc, "id");
        Page<AuditLogEntity> pageResult = auditLogMapper.selectPage(
                new Page<>(page.pageNo(), page.pageSize(), searchCount), wrapper);
        long totalCount = pageResult == null ? 0L : pageResult.getTotal();
        List<AuditLogEntity> rows = pageResult == null ? null : pageResult.getRecords();
        List<AuditLogItemView> items = rows == null ? List.of()
                : rows.stream().map(AuditLogQueryService::toView).toList();
        return new PageResult<>(items, totalCount, page.pageNo(), page.pageSize());
    }

    private static AuditLogItemView toView(AuditLogEntity entity) {
        return new AuditLogItemView(
                entity.getId() == null ? 0L : entity.getId(),
                entity.getChannel(),
                entity.getOperatorId(),
                entity.getAction(),
                entity.getTargetType(),
                entity.getTargetId(),
                entity.getResult(),
                entity.getClientIp(),
                entity.getDetail(),
                entity.getTraceId(),
                entity.getCreatedAt());
    }

    private static String resolveSortColumn(String sortBy) {
        if (!notBlank(sortBy)) {
            return "created_at";
        }
        String normalized = sortBy.trim();
        if (SORT_CREATED_AT.equals(normalized)) {
            return "created_at";
        }
        if (SORT_ID.equals(normalized)) {
            return "id";
        }
        throw new BusinessException(ErrorCode.BAD_REQUEST, "不支持的操作日志排序字段: " + sortBy);
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }

    private static String trim(String value) {
        return value == null ? null : value.trim();
    }
}
