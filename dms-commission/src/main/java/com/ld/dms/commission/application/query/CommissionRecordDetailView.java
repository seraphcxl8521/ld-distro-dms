package com.ld.dms.commission.application.query;

import java.util.List;

/**
 * 单条分润明细详情视图：明细内容与关联冲正流水。
 */
public record CommissionRecordDetailView(CommissionRecordView record,
                                         List<CommissionReversalView> reversals) {

    public CommissionRecordDetailView {
        reversals = reversals == null ? List.of() : List.copyOf(reversals);
    }
}
