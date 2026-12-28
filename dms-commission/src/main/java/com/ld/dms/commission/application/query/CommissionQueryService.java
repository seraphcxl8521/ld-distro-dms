package com.ld.dms.commission.application.query;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.page.PageQuery;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.commission.infrastructure.entity.CommissionRecordEntity;
import com.ld.dms.commission.infrastructure.entity.CommissionReversalEntity;
import com.ld.dms.commission.infrastructure.mapper.CommissionRecordMapper;
import com.ld.dms.commission.infrastructure.mapper.CommissionReversalMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 双端分润只读查询服务：所有查询强制限定当前租户，分销商端强制限定本人 beneficiary_distributor_id。
 */
@Service
public class CommissionQueryService {

    private static final String DEFAULT_SORT_BY = "createdAt";
    private static final String SORT_ASC = "asc";
    private static final String SORT_DESC = "desc";

    private static final String SUMMARY_PENDING_AMOUNT =
            "COALESCE(SUM(CASE WHEN status = 'PENDING' THEN commission_amount - reversed_amount ELSE 0 END), 0) AS pending_amount";
    private static final String SUMMARY_SETTLED_NET_AMOUNT =
            "COALESCE(SUM(CASE WHEN status = 'SETTLED' THEN commission_amount - reversed_amount ELSE 0 END), 0) AS settled_net_amount";
    private static final String SUMMARY_TOTAL_REVERSED_AMOUNT =
            "COALESCE(SUM(reversed_amount), 0) AS total_reversed_amount";
    private static final String SUMMARY_PENDING_COUNT =
            "COALESCE(SUM(CASE WHEN status = 'PENDING' THEN 1 ELSE 0 END), 0) AS pending_count";
    private static final String SUMMARY_SETTLED_COUNT =
            "COALESCE(SUM(CASE WHEN status = 'SETTLED' THEN 1 ELSE 0 END), 0) AS settled_count";

    private final CommissionRecordMapper commissionRecordMapper;
    private final CommissionReversalMapper commissionReversalMapper;

    public CommissionQueryService(CommissionRecordMapper commissionRecordMapper,
                                  CommissionReversalMapper commissionReversalMapper) {
        this.commissionRecordMapper = commissionRecordMapper;
        this.commissionReversalMapper = commissionReversalMapper;
    }

    public PageResult<CommissionRecordView> pageRecords(CommissionRecordQuery query) {
        long tenantId = TenantContext.requireTenantId();
        CommissionRecordQuery q = query == null
                ? new CommissionRecordQuery(null, null, null, null, null, null, null, null, null, null)
                : query;
        PageQuery page = PageQuery.of(q.pageNo(), q.pageSize()).validate();
        validateRange(q.createdFrom(), q.createdTo());
        RecordSort sort = RecordSort.from(q.sortBy());
        boolean asc = resolveAsc(q.sortOrder());

        QueryWrapper<CommissionRecordEntity> wrapper =
                recordWrapper(tenantId, q.beneficiaryDistributorId(), q, sort, asc);
        Page<CommissionRecordEntity> pageResult = commissionRecordMapper.selectPage(
                new Page<>(page.pageNo(), page.pageSize()), wrapper);
        long totalCount = pageResult == null ? 0L : pageResult.getTotal();
        List<CommissionRecordEntity> rows = pageResult == null ? null : pageResult.getRecords();
        List<CommissionRecordView> items = rows == null ? List.of()
                : rows.stream().map(CommissionViewConverter::toRecord).toList();
        return new PageResult<>(items, totalCount, page.pageNo(), page.pageSize());
    }

    public CommissionRecordDetailView getRecordDetail(long recordId) {
        long tenantId = TenantContext.requireTenantId();
        CommissionRecordEntity record = commissionRecordMapper.selectOne(
                new QueryWrapper<CommissionRecordEntity>()
                        .eq("tenant_id", tenantId)
                        .eq("id", recordId));
        if (record == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "分润明细不存在");
        }
        List<CommissionReversalEntity> reversalRows = commissionReversalMapper.selectList(
                new QueryWrapper<CommissionReversalEntity>()
                        .eq("tenant_id", tenantId)
                        .eq("commission_record_id", recordId)
                        .orderByDesc("created_at")
                        .orderByDesc("id"));
        return new CommissionRecordDetailView(
                CommissionViewConverter.toRecord(record),
                CommissionViewConverter.toReversals(reversalRows));
    }

    public PageResult<CommissionReversalView> pageReversals(CommissionReversalQuery query) {
        long tenantId = TenantContext.requireTenantId();
        CommissionReversalQuery q = query == null
                ? new CommissionReversalQuery(null, null, null, null, null, null, null, null, null, null)
                : query;
        PageQuery page = PageQuery.of(q.pageNo(), q.pageSize()).validate();
        validateRange(q.createdFrom(), q.createdTo());
        ReversalSort sort = ReversalSort.from(q.sortBy());
        boolean asc = resolveAsc(q.sortOrder());

        QueryWrapper<CommissionReversalEntity> wrapper =
                reversalWrapper(tenantId, q.beneficiaryDistributorId(), q, sort, asc);
        Page<CommissionReversalEntity> pageResult = commissionReversalMapper.selectPage(
                new Page<>(page.pageNo(), page.pageSize()), wrapper);
        long totalCount = pageResult == null ? 0L : pageResult.getTotal();
        List<CommissionReversalEntity> rows = pageResult == null ? null : pageResult.getRecords();
        List<CommissionReversalView> items = CommissionViewConverter.toReversals(rows);
        return new PageResult<>(items, totalCount, page.pageNo(), page.pageSize());
    }

    public PageResult<CommissionRecordView> pageDistributorRecords(long distributorId,
                                                                   CommissionRecordQuery query) {
        long tenantId = TenantContext.requireTenantId();
        CommissionRecordQuery q = query == null
                ? new CommissionRecordQuery(null, null, null, null, null, null, null, null, null, null)
                : query;
        PageQuery page = PageQuery.of(q.pageNo(), q.pageSize()).validate();
        validateRange(q.createdFrom(), q.createdTo());
        RecordSort sort = RecordSort.from(q.sortBy());
        boolean asc = resolveAsc(q.sortOrder());

        QueryWrapper<CommissionRecordEntity> wrapper =
                recordWrapper(tenantId, distributorId, q, sort, asc);
        Page<CommissionRecordEntity> pageResult = commissionRecordMapper.selectPage(
                new Page<>(page.pageNo(), page.pageSize()), wrapper);
        long totalCount = pageResult == null ? 0L : pageResult.getTotal();
        List<CommissionRecordEntity> rows = pageResult == null ? null : pageResult.getRecords();
        List<CommissionRecordView> items = rows == null ? List.of()
                : rows.stream().map(CommissionViewConverter::toRecord).toList();
        return new PageResult<>(items, totalCount, page.pageNo(), page.pageSize());
    }

    public PageResult<CommissionReversalView> pageDistributorReversals(long distributorId,
                                                                       CommissionReversalQuery query) {
        long tenantId = TenantContext.requireTenantId();
        CommissionReversalQuery q = query == null
                ? new CommissionReversalQuery(null, null, null, null, null, null, null, null, null, null)
                : query;
        PageQuery page = PageQuery.of(q.pageNo(), q.pageSize()).validate();
        validateRange(q.createdFrom(), q.createdTo());
        ReversalSort sort = ReversalSort.from(q.sortBy());
        boolean asc = resolveAsc(q.sortOrder());

        QueryWrapper<CommissionReversalEntity> wrapper =
                reversalWrapper(tenantId, distributorId, q, sort, asc);
        Page<CommissionReversalEntity> pageResult = commissionReversalMapper.selectPage(
                new Page<>(page.pageNo(), page.pageSize()), wrapper);
        long totalCount = pageResult == null ? 0L : pageResult.getTotal();
        List<CommissionReversalEntity> rows = pageResult == null ? null : pageResult.getRecords();
        List<CommissionReversalView> items = CommissionViewConverter.toReversals(rows);
        return new PageResult<>(items, totalCount, page.pageNo(), page.pageSize());
    }

    public DistributorCommissionSummaryView getDistributorSummary(long distributorId) {
        long tenantId = TenantContext.requireTenantId();
        QueryWrapper<CommissionRecordEntity> wrapper = new QueryWrapper<CommissionRecordEntity>()
                .eq("tenant_id", tenantId)
                .eq("beneficiary_distributor_id", distributorId)
                .select(SUMMARY_PENDING_AMOUNT,
                        SUMMARY_SETTLED_NET_AMOUNT,
                        SUMMARY_TOTAL_REVERSED_AMOUNT,
                        SUMMARY_PENDING_COUNT,
                        SUMMARY_SETTLED_COUNT);
        List<Map<String, Object>> rows = commissionRecordMapper.selectMaps(wrapper);
        if (rows == null || rows.isEmpty() || rows.get(0) == null) {
            return new DistributorCommissionSummaryView(0L, 0L, 0L, 0L, 0L);
        }
        Map<String, Object> summary = rows.get(0);
        return new DistributorCommissionSummaryView(
                longValue(summary, "pending_amount"),
                longValue(summary, "settled_net_amount"),
                longValue(summary, "total_reversed_amount"),
                longValue(summary, "pending_count"),
                longValue(summary, "settled_count"));
    }

    private static QueryWrapper<CommissionRecordEntity> recordWrapper(long tenantId,
                                                                      Long beneficiaryDistributorId,
                                                                      CommissionRecordQuery q,
                                                                      RecordSort sort,
                                                                      boolean asc) {
        QueryWrapper<CommissionRecordEntity> wrapper = new QueryWrapper<CommissionRecordEntity>()
                .eq("tenant_id", tenantId)
                .eq(beneficiaryDistributorId != null, "beneficiary_distributor_id", beneficiaryDistributorId)
                .eq(q.orderId() != null, "order_id", q.orderId())
                .eq(q.status() != null, "status", q.status())
                .eq(q.commissionType() != null, "commission_type", q.commissionType())
                .ge(q.createdFrom() != null, "created_at", q.createdFrom())
                .lt(q.createdTo() != null, "created_at", q.createdTo())
                .orderBy(true, asc, sort.column);
        if (sort != RecordSort.ID) {
            wrapper.orderBy(true, asc, "id");
        }
        return wrapper;
    }

    private static QueryWrapper<CommissionReversalEntity> reversalWrapper(long tenantId,
                                                                          Long beneficiaryDistributorId,
                                                                          CommissionReversalQuery q,
                                                                          ReversalSort sort,
                                                                          boolean asc) {
        QueryWrapper<CommissionReversalEntity> wrapper = new QueryWrapper<CommissionReversalEntity>()
                .eq("tenant_id", tenantId)
                .eq(beneficiaryDistributorId != null, "beneficiary_distributor_id", beneficiaryDistributorId)
                .eq(q.orderId() != null, "order_id", q.orderId())
                .eq(q.reverseOrderId() != null, "reverse_order_id", q.reverseOrderId())
                .eq(q.sourceStatus() != null, "source_status", q.sourceStatus())
                .ge(q.createdFrom() != null, "created_at", q.createdFrom())
                .lt(q.createdTo() != null, "created_at", q.createdTo())
                .orderBy(true, asc, sort.column);
        if (sort != ReversalSort.ID) {
            wrapper.orderBy(true, asc, "id");
        }
        return wrapper;
    }

    private static void validateRange(LocalDateTime from, LocalDateTime to) {
        if (from != null && to != null && !from.isBefore(to)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "时间范围必须满足 from < to");
        }
    }

    private static boolean resolveAsc(String sortOrder) {
        if (sortOrder == null || sortOrder.isBlank()) {
            return false;
        }
        String normalized = sortOrder.trim().toLowerCase(Locale.ROOT);
        if (SORT_ASC.equals(normalized)) {
            return true;
        }
        if (SORT_DESC.equals(normalized)) {
            return false;
        }
        throw new BusinessException(ErrorCode.BAD_REQUEST, "sortOrder 仅支持 asc 或 desc");
    }

    private static long longValue(Map<String, Object> summary, String key) {
        Object value = summary.get(key);
        if (value == null) {
            String normalizedKey = normalizeKey(key);
            for (Map.Entry<String, Object> entry : summary.entrySet()) {
                if (entry.getKey() != null && normalizeKey(entry.getKey()).equals(normalizedKey)) {
                    value = entry.getValue();
                    break;
                }
            }
        }
        if (value == null) {
            return 0L;
        }
        if (value instanceof Number number) {
            return number.longValue();
        }
        return Long.parseLong(value.toString());
    }

    private static String normalizeKey(String key) {
        return key.replace("_", "").toLowerCase(Locale.ROOT);
    }

    private enum RecordSort {
        CREATED_AT(DEFAULT_SORT_BY, "created_at"),
        COMMISSION_AMOUNT("commissionAmount", "commission_amount"),
        REVERSED_AMOUNT("reversedAmount", "reversed_amount"),
        SETTLED_AT("settledAt", "settled_at"),
        UPDATED_AT("updatedAt", "updated_at"),
        ID("id", "id");

        private final String apiName;
        private final String column;

        RecordSort(String apiName, String column) {
            this.apiName = apiName;
            this.column = column;
        }

        static RecordSort from(String sortBy) {
            if (sortBy == null || sortBy.isBlank()) {
                return CREATED_AT;
            }
            String trimmed = sortBy.trim();
            for (RecordSort sort : values()) {
                if (sort.apiName.equals(trimmed)) {
                    return sort;
                }
            }
            throw new BusinessException(ErrorCode.BAD_REQUEST,
                    "sortBy 仅支持 createdAt、commissionAmount、reversedAmount、settledAt、updatedAt、id");
        }
    }

    private enum ReversalSort {
        CREATED_AT(DEFAULT_SORT_BY, "created_at"),
        REVERSAL_AMOUNT("reversalAmount", "reversal_amount"),
        UPDATED_AT("updatedAt", "updated_at"),
        ID("id", "id");

        private final String apiName;
        private final String column;

        ReversalSort(String apiName, String column) {
            this.apiName = apiName;
            this.column = column;
        }

        static ReversalSort from(String sortBy) {
            if (sortBy == null || sortBy.isBlank()) {
                return CREATED_AT;
            }
            String trimmed = sortBy.trim();
            for (ReversalSort sort : values()) {
                if (sort.apiName.equals(trimmed)) {
                    return sort;
                }
            }
            throw new BusinessException(ErrorCode.BAD_REQUEST,
                    "sortBy 仅支持 createdAt、reversalAmount、updatedAt、id");
        }
    }
}
