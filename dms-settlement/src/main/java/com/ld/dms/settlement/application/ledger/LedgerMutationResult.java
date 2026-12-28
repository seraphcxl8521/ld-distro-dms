package com.ld.dms.settlement.application.ledger;

import com.ld.dms.settlement.api.SettlementAccountSnapshot;
import com.ld.dms.settlement.domain.LedgerEntryEntity;

import java.util.List;

/**
 * 账本变更结果：duplicate=true 表示幂等命中，未重复变更余额且 entries 为空。
 */
public record LedgerMutationResult(
        boolean duplicate,
        SettlementAccountSnapshot accountSnapshot,
        List<LedgerEntryEntity> entries) {

    public LedgerMutationResult {
        entries = entries == null ? List.of() : List.copyOf(entries);
    }
}
