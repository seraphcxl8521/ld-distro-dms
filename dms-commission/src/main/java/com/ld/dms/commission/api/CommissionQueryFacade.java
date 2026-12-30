package com.ld.dms.commission.api;

import com.ld.dms.commission.application.query.CommissionRecordQuery;
import com.ld.dms.commission.application.query.CommissionRecordView;
import com.ld.dms.commission.application.query.CommissionReversalQuery;
import com.ld.dms.commission.application.query.CommissionReversalView;
import com.ld.dms.commission.application.rule.CommissionRuleOverrideView;
import com.ld.dms.commission.application.rule.CommissionRuleView;
import com.ld.dms.commission.application.rule.SimulateCommissionCommand;
import com.ld.dms.commission.application.rule.SimulateCommissionResult;
import com.ld.dms.commission.domain.CommissionStatus;
import com.ld.dms.commission.infrastructure.entity.RuleStatus;
import com.ld.dms.common.page.PageResult;

import java.util.List;

/**
 * 分润查询对外 Facade：只读规则/明细/冲正查询与纯内存试算，不提供任何写路径，单页上限 50。
 */
public interface CommissionQueryFacade {

    int MAX_PAGE_SIZE = 50;

    CommissionStatus statusOf(long tenantId, long orderItemId, long beneficiaryDistributorId, String commissionType);

    /**
     * 分页查询租户分润规则列表。
     */
    PageResult<CommissionRuleView> listRules(long tenantId, RuleStatus status, Integer pageNo, Integer pageSize);

    /**
     * 查询指定规则的 SKU/类目覆盖规则。
     */
    List<CommissionRuleOverrideView> listRuleOverrides(long tenantId, long ruleId);

    /**
     * 纯内存分润试算：不落库、不发事件。
     */
    SimulateCommissionResult simulate(long tenantId, long ruleId, SimulateCommissionCommand command);

    /**
     * 分页检索正向分润明细。
     */
    PageResult<CommissionRecordView> pageRecords(long tenantId, CommissionRecordQuery query);

    /**
     * 分页检索分润冲正流水。
     */
    PageResult<CommissionReversalView> pageReversals(long tenantId, CommissionReversalQuery query);
}
