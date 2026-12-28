package com.ld.dms.distributor.domain;

import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UpgradeRuleCodecTest {

    @Test
    void roundTripsRule() {
        UpgradeRule rule = new UpgradeRule(UpgradeRule.MatchMode.ANY, 123_45L, 2, 4);

        String json = UpgradeRuleCodec.serialize(rule);

        assertThat(json).contains("\"matchMode\":\"ANY\"").contains("\"minSettledSalesAmount\":12345");
        assertThat(UpgradeRuleCodec.deserialize(json)).isEqualTo(rule);
    }

    @Test
    void missingMatchModeOrBlankJsonFallsBackToEmptyRule() {
        assertThat(UpgradeRuleCodec.deserialize("{\"minSettledOrderCount\":3}").matchMode())
                .isEqualTo(UpgradeRule.MatchMode.ALL);
        assertThat(UpgradeRuleCodec.deserialize(null)).isEqualTo(UpgradeRule.empty());
        assertThat(UpgradeRuleCodec.deserialize("   ")).isEqualTo(UpgradeRule.empty());
        assertThat(UpgradeRuleCodec.deserialize("null")).isEqualTo(UpgradeRule.empty());
    }

    @Test
    void invalidJsonThrowsBadRequest() {
        for (String invalid : new String[]{"not-json", "{\"matchMode\":\"INVALID\"}", "{\"minSettledOrderCount\":\"x\"}"}) {
            assertThatThrownBy(() -> UpgradeRuleCodec.deserialize(invalid))
                    .isInstanceOf(BusinessException.class)
                    .extracting(e -> ((BusinessException) e).getErrorCode())
                    .isEqualTo(ErrorCode.BAD_REQUEST);
        }
    }
}
