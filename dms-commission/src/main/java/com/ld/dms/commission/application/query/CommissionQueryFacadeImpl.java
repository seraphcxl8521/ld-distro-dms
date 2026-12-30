package com.ld.dms.commission.application.query;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.ld.dms.commission.api.CommissionQueryFacade;
import com.ld.dms.commission.application.rule.CommissionRuleCommandService;
import com.ld.dms.commission.application.rule.CommissionRuleOverrideView;
import com.ld.dms.commission.application.rule.CommissionRuleView;
import com.ld.dms.commission.application.rule.CommissionSimulateService;
import com.ld.dms.commission.application.rule.SimulateCommissionCommand;
import com.ld.dms.commission.application.rule.SimulateCommissionResult;
import com.ld.dms.commission.domain.CommissionStatus;
import com.ld.dms.commission.infrastructure.entity.CommissionRecordEntity;
import com.ld.dms.commission.infrastructure.entity.RuleStatus;
import com.ld.dms.commission.infrastructure.mapper.CommissionRecordMapper;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.page.PageQuery;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.tenant.TenantContext;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 分润查询对外 Facade：按幂等唯一键查询单条分润明细状态，并补齐规则/覆盖/试算/明细/冲正的只读查询。
 */
@Service
public class CommissionQueryFacadeImpl implements CommissionQueryFacade {

    private static final CommissionRecordQuery EMPTY_RECORD_QUERY =
            new CommissionRecordQuery(null, null, null, null, null, null, null, null, null, null, null);
    private static final CommissionReversalQuery EMPTY_REVERSAL_QUERY =
            new CommissionReversalQuery(null, null, null, null, null, null, null, null, null, null, null);

    private final CommissionRecordMapper commissionRecordMapper;
    private final CommissionQueryService commissionQueryService;
    private final CommissionRuleCommandService commissionRuleCommandService;
    private final CommissionSimulateService commissionSimulateService;

    public CommissionQueryFacadeImpl(CommissionRecordMapper commissionRecordMapper,
                                     CommissionQueryService commissionQueryService,
                                     CommissionRuleCommandService commissionRuleCommandService,
                                     CommissionSimulateService commissionSimulateService) {
        this.commissionRecordMapper = commissionRecordMapper;
        this.commissionQueryService = commissionQueryService;
        this.commissionRuleCommandService = commissionRuleCommandService;
        this.commissionSimulateService = commissionSimulateService;
    }

    @Override
    public CommissionStatus statusOf(long tenantId, long orderItemId,
                                     long beneficiaryDistributorId, String commissionType) {
        requireTenantId(tenantId);
        if (commissionType == null || commissionType.isBlank()) {
            return null;
        }
        return TenantContext.runInTenant(tenantId, () -> {
            CommissionRecordEntity record = commissionRecordMapper.selectOne(
                    new QueryWrapper<CommissionRecordEntity>()
                            .eq("tenant_id", tenantId)
                            .eq("order_item_id", orderItemId)
                            .eq("beneficiary_distributor_id", beneficiaryDistributorId)
                            .eq("commission_type", commissionType.trim()));
            return record == null ? null : record.getStatus();
        });
    }

    @Override
    public PageResult<CommissionRuleView> listRules(long tenantId, RuleStatus status,
                                                    Integer pageNo, Integer pageSize) {
        requireTenantId(tenantId);
        PageQuery page = validatePage(pageNo, pageSize);
        return TenantContext.runInTenant(tenantId,
                () -> commissionRuleCommandService.listRules(status, page.pageNo(), page.pageSize()));
    }

    @Override
    public List<CommissionRuleOverrideView> listRuleOverrides(long tenantId, long ruleId) {
        requireTenantId(tenantId);
        return TenantContext.runInTenant(tenantId,
                () -> commissionRuleCommandService.listOverrides(ruleId));
    }

    @Override
    public SimulateCommissionResult simulate(long tenantId, long ruleId, SimulateCommissionCommand command) {
        requireTenantId(tenantId);
        return TenantContext.runInTenant(tenantId,
                () -> commissionSimulateService.simulate(ruleId, command));
    }

    @Override
    public PageResult<CommissionRecordView> pageRecords(long tenantId, CommissionRecordQuery query) {
        requireTenantId(tenantId);
        CommissionRecordQuery q = query == null ? EMPTY_RECORD_QUERY : query;
        PageQuery page = validatePage(q.pageNo(), q.pageSize());
        CommissionRecordQuery normalized = new CommissionRecordQuery(
                q.orderId(), q.beneficiaryDistributorId(), q.status(), q.commissionType(),
                q.timeField(), q.from(), q.to(), page.pageNo(), page.pageSize(), q.sortBy(), q.sortDir());
        return TenantContext.runInTenant(tenantId, () -> commissionQueryService.pageRecords(normalized));
    }

    @Override
    public PageResult<CommissionReversalView> pageReversals(long tenantId, CommissionReversalQuery query) {
        requireTenantId(tenantId);
        CommissionReversalQuery q = query == null ? EMPTY_REVERSAL_QUERY : query;
        PageQuery page = validatePage(q.pageNo(), q.pageSize());
        CommissionReversalQuery normalized = new CommissionReversalQuery(
                q.orderId(), q.reverseOrderId(), q.beneficiaryDistributorId(), q.sourceStatus(),
                q.timeField(), q.from(), q.to(), page.pageNo(), page.pageSize(), q.sortBy(), q.sortDir());
        return TenantContext.runInTenant(tenantId, () -> commissionQueryService.pageReversals(normalized));
    }

    private static void requireTenantId(long tenantId) {
        if (tenantId <= 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "tenantId 必须大于 0");
        }
    }

    private static PageQuery validatePage(Integer pageNo, Integer pageSize) {
        PageQuery page = PageQuery.of(pageNo, pageSize);
        if (page.pageNo() < 1) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "pageNo 必须大于等于 1");
        }
        if (page.pageSize() < 1 || page.pageSize() > MAX_PAGE_SIZE) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "pageSize 必须在 1 到 50 之间");
        }
        return page;
    }
}
