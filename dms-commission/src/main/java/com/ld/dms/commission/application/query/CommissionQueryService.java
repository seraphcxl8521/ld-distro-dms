package com.ld.dms.commission.application.query;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.page.PageQuery;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.query.SortDir;
import com.ld.dms.common.query.TimeRangeValidator;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.commission.infrastructure.entity.CommissionRecordEntity;
import com.ld.dms.commission.infrastructure.entity.CommissionReversalEntity;
import com.ld.dms.commission.infrastructure.mapper.CommissionRecordMapper;
import com.ld.dms.commission.infrastructure.mapper.CommissionReversalMapper;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 双端分润只读查询服务：所有查询强制限定当前租户，分销商端强制限定本人 beneficiary_distributor_id。
 * 查询与计数方法共用同一套过滤/时间字段/排序白名单，供列表分页与导出复用。
 */
@Service
public class CommissionQueryService {

    private static final String DEFAULT_SORT_BY = "createdAt";

    private static final CommissionRecordQuery EMPTY_RECORD_QUERY =
            new CommissionRecordQuery(null, null, null, null, null, null, null, null, null, null, null);
    private static final CommissionReversalQuery EMPTY_REVERSAL_QUERY =
            new CommissionReversalQuery(null, null, null, null, null, null, null, null, null, null, null);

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
        return pageRecords(query, true);
    }

    public PageResult<CommissionRecordView> pageRecords(CommissionRecordQuery query, boolean searchCount) {
        long tenantId = TenantContext.requireTenantId();
        CommissionRecordQuery q = query == null ? EMPTY_RECORD_QUERY : query;
        PageQuery page = PageQuery.of(q.pageNo(), q.pageSize()).validate();
        RecordPlan plan = planRecordQuery(q);
        return pageRecords(tenantId, q.beneficiaryDistributorId(), q, plan, page.pageNo(), page.pageSize(),
                searchCount);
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
        return pageReversals(query, true);
    }

    public PageResult<CommissionReversalView> pageReversals(CommissionReversalQuery query, boolean searchCount) {
        long tenantId = TenantContext.requireTenantId();
        CommissionReversalQuery q = query == null ? EMPTY_REVERSAL_QUERY : query;
        PageQuery page = PageQuery.of(q.pageNo(), q.pageSize()).validate();
        ReversalPlan plan = planReversalQuery(q);
        return pageReversals(tenantId, q.beneficiaryDistributorId(), q, plan, page.pageNo(), page.pageSize(),
                searchCount);
    }

    public PageResult<CommissionRecordView> pageDistributorRecords(long distributorId,
                                                                   CommissionRecordQuery query) {
        long tenantId = TenantContext.requireTenantId();
        CommissionRecordQuery q = query == null ? EMPTY_RECORD_QUERY : query;
        PageQuery page = PageQuery.of(q.pageNo(), q.pageSize()).validate();
        RecordPlan plan = planRecordQuery(q);
        return pageRecords(tenantId, distributorId, q, plan, page.pageNo(), page.pageSize(), true);
    }

    public PageResult<CommissionReversalView> pageDistributorReversals(long distributorId,
                                                                       CommissionReversalQuery query) {
        long tenantId = TenantContext.requireTenantId();
        CommissionReversalQuery q = query == null ? EMPTY_REVERSAL_QUERY : query;
        PageQuery page = PageQuery.of(q.pageNo(), q.pageSize()).validate();
        ReversalPlan plan = planReversalQuery(q);
        return pageReversals(tenantId, distributorId, q, plan, page.pageNo(), page.pageSize(), true);
    }

    /**
     * 租户端分润明细计数：过滤条件与列表查询一致，供导出预检使用。
     */
    public long countRecords(CommissionRecordQuery query) {
        long tenantId = TenantContext.requireTenantId();
        CommissionRecordQuery q = query == null ? EMPTY_RECORD_QUERY : query;
        RecordPlan plan = planRecordQuery(q);
        return countRecords(tenantId, q.beneficiaryDistributorId(), q, plan);
    }

    /**
     * 分销商端分润明细计数：强制限定当前分销商，供导出预检使用。
     */
    public long countDistributorRecords(long distributorId, CommissionRecordQuery query) {
        long tenantId = TenantContext.requireTenantId();
        CommissionRecordQuery q = query == null ? EMPTY_RECORD_QUERY : query;
        RecordPlan plan = planRecordQuery(q);
        return countRecords(tenantId, distributorId, q, plan);
    }

    /**
     * 租户端分润明细分批读取：忽略 query 内的分页字段，按 pageNo/pageSize 顺序读取，供导出分批写出使用。
     */
    public List<CommissionRecordView> listRecordBatch(CommissionRecordQuery query, int pageNo, int pageSize) {
        long tenantId = TenantContext.requireTenantId();
        CommissionRecordQuery q = query == null ? EMPTY_RECORD_QUERY : query;
        validateBatchPage(pageNo, pageSize);
        RecordPlan plan = planRecordQuery(q);
        return listRecordBatch(tenantId, q.beneficiaryDistributorId(), q, plan, pageNo, pageSize);
    }

    /**
     * 分销商端分润明细分批读取：强制限定当前分销商，供导出分批写出使用。
     */
    public List<CommissionRecordView> listDistributorRecordBatch(long distributorId,
                                                                 CommissionRecordQuery query,
                                                                 int pageNo,
                                                                 int pageSize) {
        long tenantId = TenantContext.requireTenantId();
        CommissionRecordQuery q = query == null ? EMPTY_RECORD_QUERY : query;
        validateBatchPage(pageNo, pageSize);
        RecordPlan plan = planRecordQuery(q);
        return listRecordBatch(tenantId, distributorId, q, plan, pageNo, pageSize);
    }

    /**
     * 租户端冲正流水计数：过滤条件与列表查询一致，供导出预检使用。
     */
    public long countReversals(CommissionReversalQuery query) {
        long tenantId = TenantContext.requireTenantId();
        CommissionReversalQuery q = query == null ? EMPTY_REVERSAL_QUERY : query;
        ReversalPlan plan = planReversalQuery(q);
        return countReversals(tenantId, q.beneficiaryDistributorId(), q, plan);
    }

    /**
     * 分销商端冲正流水计数：强制限定当前分销商，供导出预检使用。
     */
    public long countDistributorReversals(long distributorId, CommissionReversalQuery query) {
        long tenantId = TenantContext.requireTenantId();
        CommissionReversalQuery q = query == null ? EMPTY_REVERSAL_QUERY : query;
        ReversalPlan plan = planReversalQuery(q);
        return countReversals(tenantId, distributorId, q, plan);
    }

    /**
     * 租户端冲正流水分批读取：忽略 query 内的分页字段，按 pageNo/pageSize 顺序读取，供导出分批写出使用。
     */
    public List<CommissionReversalView> listReversalBatch(CommissionReversalQuery query, int pageNo, int pageSize) {
        long tenantId = TenantContext.requireTenantId();
        CommissionReversalQuery q = query == null ? EMPTY_REVERSAL_QUERY : query;
        validateBatchPage(pageNo, pageSize);
        ReversalPlan plan = planReversalQuery(q);
        return listReversalBatch(tenantId, q.beneficiaryDistributorId(), q, plan, pageNo, pageSize);
    }

    /**
     * 分销商端冲正流水分批读取：强制限定当前分销商，供导出分批写出使用。
     */
    public List<CommissionReversalView> listDistributorReversalBatch(long distributorId,
                                                                     CommissionReversalQuery query,
                                                                     int pageNo,
                                                                     int pageSize) {
        long tenantId = TenantContext.requireTenantId();
        CommissionReversalQuery q = query == null ? EMPTY_REVERSAL_QUERY : query;
        validateBatchPage(pageNo, pageSize);
        ReversalPlan plan = planReversalQuery(q);
        return listReversalBatch(tenantId, distributorId, q, plan, pageNo, pageSize);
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

    private PageResult<CommissionRecordView> pageRecords(long tenantId,
                                                         Long beneficiaryDistributorId,
                                                         CommissionRecordQuery q,
                                                         RecordPlan plan,
                                                         int pageNo,
                                                         int pageSize,
                                                         boolean searchCount) {
        Page<CommissionRecordEntity> pageResult = commissionRecordMapper.selectPage(
                new Page<>(pageNo, pageSize, searchCount),
                recordWrapper(tenantId, beneficiaryDistributorId, q, plan));
        long totalCount = pageResult == null ? 0L : pageResult.getTotal();
        List<CommissionRecordEntity> rows = pageResult == null ? null : pageResult.getRecords();
        return new PageResult<>(toRecordViews(rows), totalCount, pageNo, pageSize);
    }

    private PageResult<CommissionReversalView> pageReversals(long tenantId,
                                                             Long beneficiaryDistributorId,
                                                             CommissionReversalQuery q,
                                                             ReversalPlan plan,
                                                             int pageNo,
                                                             int pageSize,
                                                             boolean searchCount) {
        Page<CommissionReversalEntity> pageResult = commissionReversalMapper.selectPage(
                new Page<>(pageNo, pageSize, searchCount),
                reversalWrapper(tenantId, beneficiaryDistributorId, q, plan));
        long totalCount = pageResult == null ? 0L : pageResult.getTotal();
        List<CommissionReversalEntity> rows = pageResult == null ? null : pageResult.getRecords();
        return new PageResult<>(CommissionViewConverter.toReversals(rows), totalCount, pageNo, pageSize);
    }

    private long countRecords(long tenantId,
                              Long beneficiaryDistributorId,
                              CommissionRecordQuery q,
                              RecordPlan plan) {
        Long count = commissionRecordMapper.selectCount(
                recordFilterWrapper(tenantId, beneficiaryDistributorId, q, plan.timeField()));
        return count == null ? 0L : count;
    }

    private long countReversals(long tenantId,
                                Long beneficiaryDistributorId,
                                CommissionReversalQuery q,
                                ReversalPlan plan) {
        Long count = commissionReversalMapper.selectCount(
                reversalFilterWrapper(tenantId, beneficiaryDistributorId, q, plan.timeField()));
        return count == null ? 0L : count;
    }

    private List<CommissionRecordView> listRecordBatch(long tenantId,
                                                       Long beneficiaryDistributorId,
                                                       CommissionRecordQuery q,
                                                       RecordPlan plan,
                                                       int pageNo,
                                                       int pageSize) {
        Page<CommissionRecordEntity> pageResult = commissionRecordMapper.selectPage(
                new Page<>(pageNo, pageSize),
                recordWrapper(tenantId, beneficiaryDistributorId, q, plan));
        return toRecordViews(pageResult == null ? null : pageResult.getRecords());
    }

    private List<CommissionReversalView> listReversalBatch(long tenantId,
                                                           Long beneficiaryDistributorId,
                                                           CommissionReversalQuery q,
                                                           ReversalPlan plan,
                                                           int pageNo,
                                                           int pageSize) {
        Page<CommissionReversalEntity> pageResult = commissionReversalMapper.selectPage(
                new Page<>(pageNo, pageSize),
                reversalWrapper(tenantId, beneficiaryDistributorId, q, plan));
        return CommissionViewConverter.toReversals(pageResult == null ? null : pageResult.getRecords());
    }

    private static List<CommissionRecordView> toRecordViews(List<CommissionRecordEntity> rows) {
        return rows == null ? List.of() : rows.stream().map(CommissionViewConverter::toRecord).toList();
    }

    private static QueryWrapper<CommissionRecordEntity> recordFilterWrapper(long tenantId,
                                                                            Long beneficiaryDistributorId,
                                                                            CommissionRecordQuery q,
                                                                            RecordTimeField timeField) {
        return new QueryWrapper<CommissionRecordEntity>()
                .eq("tenant_id", tenantId)
                .eq(beneficiaryDistributorId != null, "beneficiary_distributor_id", beneficiaryDistributorId)
                .eq(q.orderId() != null, "order_id", q.orderId())
                .eq(q.status() != null, "status", q.status())
                .eq(q.commissionType() != null, "commission_type", q.commissionType())
                .ge(q.from() != null, timeField.column, q.from())
                .lt(q.to() != null, timeField.column, q.to());
    }

    private static QueryWrapper<CommissionRecordEntity> recordWrapper(long tenantId,
                                                                      Long beneficiaryDistributorId,
                                                                      CommissionRecordQuery q,
                                                                      RecordPlan plan) {
        QueryWrapper<CommissionRecordEntity> wrapper =
                recordFilterWrapper(tenantId, beneficiaryDistributorId, q, plan.timeField());
        wrapper.orderBy(true, plan.asc(), plan.sort().column);
        if (plan.sort() != RecordSort.ID) {
            wrapper.orderBy(true, plan.asc(), "id");
        }
        return wrapper;
    }

    private static QueryWrapper<CommissionReversalEntity> reversalFilterWrapper(long tenantId,
                                                                                 Long beneficiaryDistributorId,
                                                                                 CommissionReversalQuery q,
                                                                                 ReversalTimeField timeField) {
        return new QueryWrapper<CommissionReversalEntity>()
                .eq("tenant_id", tenantId)
                .eq(beneficiaryDistributorId != null, "beneficiary_distributor_id", beneficiaryDistributorId)
                .eq(q.orderId() != null, "order_id", q.orderId())
                .eq(q.reverseOrderId() != null, "reverse_order_id", q.reverseOrderId())
                .eq(q.sourceStatus() != null, "source_status", q.sourceStatus())
                .ge(q.from() != null, timeField.column, q.from())
                .lt(q.to() != null, timeField.column, q.to());
    }

    private static QueryWrapper<CommissionReversalEntity> reversalWrapper(long tenantId,
                                                                          Long beneficiaryDistributorId,
                                                                          CommissionReversalQuery q,
                                                                          ReversalPlan plan) {
        QueryWrapper<CommissionReversalEntity> wrapper =
                reversalFilterWrapper(tenantId, beneficiaryDistributorId, q, plan.timeField());
        wrapper.orderBy(true, plan.asc(), plan.sort().column);
        if (plan.sort() != ReversalSort.ID) {
            wrapper.orderBy(true, plan.asc(), "id");
        }
        return wrapper;
    }

    private static RecordPlan planRecordQuery(CommissionRecordQuery q) {
        TimeRangeValidator.validateOptionalRange(q.from(), q.to());
        return new RecordPlan(
                RecordTimeField.from(q.timeField()),
                RecordSort.from(q.sortBy()),
                SortDir.parse(q.sortDir()) == SortDir.ASC);
    }

    private static ReversalPlan planReversalQuery(CommissionReversalQuery q) {
        TimeRangeValidator.validateOptionalRange(q.from(), q.to());
        return new ReversalPlan(
                ReversalTimeField.from(q.timeField()),
                ReversalSort.from(q.sortBy()),
                SortDir.parse(q.sortDir()) == SortDir.ASC);
    }

    private static void validateBatchPage(int pageNo, int pageSize) {
        if (pageNo < 1) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "pageNo 必须大于等于 1");
        }
        if (pageSize < 1) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "pageSize 必须大于等于 1");
        }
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

    private record RecordPlan(RecordTimeField timeField, RecordSort sort, boolean asc) {
    }

    private record ReversalPlan(ReversalTimeField timeField, ReversalSort sort, boolean asc) {
    }

    private enum RecordTimeField {
        CREATED_AT("createdAt", "created_at"),
        SETTLED_AT("settledAt", "settled_at"),
        REVERSED_AT("reversedAt", "reversed_at");

        private final String apiName;
        private final String column;

        RecordTimeField(String apiName, String column) {
            this.apiName = apiName;
            this.column = column;
        }

        static RecordTimeField from(String timeField) {
            if (timeField == null || timeField.isBlank()) {
                return CREATED_AT;
            }
            String trimmed = timeField.trim();
            for (RecordTimeField field : values()) {
                if (field.apiName.equals(trimmed)) {
                    return field;
                }
            }
            throw new BusinessException(ErrorCode.BAD_REQUEST, "timeField 仅支持 createdAt、settledAt、reversedAt");
        }
    }

    private enum ReversalTimeField {
        CREATED_AT("createdAt", "created_at");

        private final String apiName;
        private final String column;

        ReversalTimeField(String apiName, String column) {
            this.apiName = apiName;
            this.column = column;
        }

        static ReversalTimeField from(String timeField) {
            if (timeField == null || timeField.isBlank()) {
                return CREATED_AT;
            }
            String trimmed = timeField.trim();
            for (ReversalTimeField field : values()) {
                if (field.apiName.equals(trimmed)) {
                    return field;
                }
            }
            throw new BusinessException(ErrorCode.BAD_REQUEST, "timeField 仅支持 createdAt");
        }
    }

    private enum RecordSort {
        CREATED_AT(DEFAULT_SORT_BY, "created_at"),
        ORDER_ID("orderId", "order_id"),
        ORDER_ITEM_ID("orderItemId", "order_item_id"),
        BENEFICIARY_DISTRIBUTOR_ID("beneficiaryDistributorId", "beneficiary_distributor_id"),
        COMMISSION_TYPE("commissionType", "commission_type"),
        DEPTH_LEVEL("depthLevel", "depth_level"),
        COMMISSIONABLE_AMOUNT("commissionableAmount", "commissionable_amount"),
        RATE_BPS("rateBps", "rate_bps"),
        COMMISSION_AMOUNT("commissionAmount", "commission_amount"),
        REVERSED_AMOUNT("reversedAmount", "reversed_amount"),
        STATUS("status", "status"),
        SETTLED_AT("settledAt", "settled_at"),
        REVERSED_AT("reversedAt", "reversed_at"),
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
            throw new BusinessException(ErrorCode.BAD_REQUEST, "sortBy 仅支持 " + Arrays.stream(values())
                    .map(sort -> sort.apiName).collect(Collectors.joining("、")));
        }
    }

    private enum ReversalSort {
        CREATED_AT(DEFAULT_SORT_BY, "created_at"),
        REVERSE_ORDER_ID("reverseOrderId", "reverse_order_id"),
        ORDER_ID("orderId", "order_id"),
        ORDER_ITEM_ID("orderItemId", "order_item_id"),
        COMMISSION_RECORD_ID("commissionRecordId", "commission_record_id"),
        BENEFICIARY_DISTRIBUTOR_ID("beneficiaryDistributorId", "beneficiary_distributor_id"),
        REVERSAL_AMOUNT("reversalAmount", "reversal_amount"),
        SOURCE_STATUS("sourceStatus", "source_status"),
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
            throw new BusinessException(ErrorCode.BAD_REQUEST, "sortBy 仅支持 " + Arrays.stream(values())
                    .map(sort -> sort.apiName).collect(Collectors.joining("、")));
        }
    }
}
