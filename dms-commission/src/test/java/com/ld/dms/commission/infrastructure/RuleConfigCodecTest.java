package com.ld.dms.commission.infrastructure;

import com.ld.dms.commission.domain.CalculationMode;
import com.ld.dms.commission.domain.CommissionRuleSpec;
import com.ld.dms.commission.domain.CommissionStrategyType;
import com.ld.dms.commission.infrastructure.codec.RuleConfigCodec;
import com.ld.dms.commission.infrastructure.codec.RuleConfigPayload;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RuleConfigCodecTest {

    private final RuleConfigCodec codec = new RuleConfigCodec();

    @Test
    void mainRateBpsRuleIsDecodedAndSerializedRoundTrip() {
        String json = "{\"strategyType\":\"HYBRID\",\"calculationMode\":\"RATE_BPS\","
                + "\"levelRates\":{\"1\":500,\"2\":200},"
                + "\"tierDiffRates\":{\"1\":300,\"2\":500},"
                + "\"levelFixedPerUnit\":null,\"tierDiffFixedPerUnit\":null}";

        CommissionRuleSpec spec = codec.toRuleSpec(11L, CommissionStrategyType.HYBRID, json);

        assertThat(spec.ruleId()).isEqualTo(11L);
        assertThat(spec.strategyType()).isEqualTo(CommissionStrategyType.HYBRID);
        assertThat(spec.mode()).isEqualTo(CalculationMode.RATE_BPS);
        assertThat(spec.levelRates()).containsOnlyKeys(1, 2);
        assertThat(spec.levelRates().get(1).value()).isEqualTo(500);
        assertThat(spec.levelRates().get(2).value()).isEqualTo(200);
        assertThat(spec.tierDiffRates().get(2).value()).isEqualTo(500);
        assertThat(spec.levelFixedPerUnit()).isEmpty();
        assertThat(spec.tierDiffFixedPerUnit()).isEmpty();

        RuleConfigPayload payload = codec.parse(json);
        String serialized = codec.serialize(payload);
        assertThat(codec.parse(serialized)).isEqualTo(payload);
    }

    @Test
    void overrideFixedAmountRuleIsDecoded() {
        String json = "{\"strategyType\":\"MULTI_LEVEL_RATE\",\"calculationMode\":\"FIXED_AMOUNT\","
                + "\"levelFixedPerUnit\":{\"1\":500,\"2\":200},"
                + "\"tierDiffFixedPerUnit\":{\"2\":100}}";

        CommissionRuleSpec spec = codec.toOverrideRuleSpec(11L, CommissionStrategyType.HYBRID, json);

        assertThat(spec.ruleId()).isEqualTo(11L);
        assertThat(spec.strategyType()).isEqualTo(CommissionStrategyType.MULTI_LEVEL_RATE);
        assertThat(spec.mode()).isEqualTo(CalculationMode.FIXED_AMOUNT);
        assertThat(spec.levelFixedPerUnit().get(1).cents()).isEqualTo(500L);
        assertThat(spec.levelFixedPerUnit().get(2).cents()).isEqualTo(200L);
        assertThat(spec.tierDiffFixedPerUnit().get(2).cents()).isEqualTo(100L);
        assertThat(spec.levelRates()).isEmpty();
    }

    @Test
    void overrideWithoutStrategyTypeInheritsMainRuleStrategy() {
        String json = "{\"calculationMode\":\"FIXED_AMOUNT\",\"levelFixedPerUnit\":{\"1\":300}}";

        CommissionRuleSpec spec = codec.toOverrideRuleSpec(11L, CommissionStrategyType.TIER_DIFF, json);

        assertThat(spec.strategyType()).isEqualTo(CommissionStrategyType.TIER_DIFF);
        assertThat(spec.mode()).isEqualTo(CalculationMode.FIXED_AMOUNT);
        assertThat(spec.levelFixedPerUnit().get(1).cents()).isEqualTo(300L);
    }

    @Test
    void overrideStrategyTypeOverridesFallback() {
        String json = "{\"strategyType\":\"HYBRID\",\"calculationMode\":\"RATE_BPS\",\"levelRates\":{\"1\":100}}";

        CommissionRuleSpec spec = codec.toOverrideRuleSpec(11L, CommissionStrategyType.MULTI_LEVEL_RATE, json);

        assertThat(spec.strategyType()).isEqualTo(CommissionStrategyType.HYBRID);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "",
            "not-json",
            "[]",
            "{\"calculationMode\":\"UP_UNKNOWN\"}",
            "{\"strategyType\":\"UNKNOWN\",\"calculationMode\":\"RATE_BPS\"}",
            "{\"calculationMode\":\"RATE_BPS\",\"levelRates\":{\"1\":10001}}",
            "{\"calculationMode\":\"RATE_BPS\",\"levelRates\":{\"1\":-1}}",
            "{\"calculationMode\":\"RATE_BPS\",\"levelRates\":{\"x\":100}}",
            "{\"calculationMode\":\"RATE_BPS\",\"levelRates\":{\"0\":100}}",
            "{\"calculationMode\":\"RATE_BPS\",\"levelRates\":{\"1\":\"100\"}}",
            "{\"calculationMode\":\"FIXED_AMOUNT\",\"levelFixedPerUnit\":{\"1\":-10}}",
            "{\"calculationMode\":\"FIXED_AMOUNT\",\"levelFixedPerUnit\":{\"1\":1.5}}"
    })
    void invalidJsonOrOutOfRangeValuesRaiseCommissionRuleInvalid(String json) {
        assertThatThrownBy(() -> codec.parse(json))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.COMMISSION_RULE_INVALID);
    }

    @Test
    void mainRuleRejectsFixedAmountMode() {
        String json = "{\"calculationMode\":\"FIXED_AMOUNT\",\"levelFixedPerUnit\":{\"1\":500}}";

        assertThatThrownBy(() -> codec.toRuleSpec(11L, CommissionStrategyType.MULTI_LEVEL_RATE, json))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.COMMISSION_RULE_INVALID);
    }

    @Test
    void serializeRejectsOutOfRangePayload() {
        RuleConfigPayload payload = new RuleConfigPayload(
                CommissionStrategyType.MULTI_LEVEL_RATE,
                CalculationMode.RATE_BPS,
                Map.of(1, 10001),
                Map.of(),
                Map.of(),
                Map.of());

        assertThatThrownBy(() -> codec.serialize(payload))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.COMMISSION_RULE_INVALID);
    }
}
