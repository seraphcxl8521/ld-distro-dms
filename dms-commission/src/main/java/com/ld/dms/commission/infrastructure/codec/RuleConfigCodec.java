package com.ld.dms.commission.infrastructure.codec;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.ld.dms.commission.domain.CalculationMode;
import com.ld.dms.commission.domain.CommissionRuleSpec;
import com.ld.dms.commission.domain.CommissionStrategyType;
import com.ld.dms.commission.domain.RateBps;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.money.Money;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 分润规则配置 JSON 编解码器：负责强类型载荷解析、序列化及向纯领域 CommissionRuleSpec 转换。
 */
@Component
public class RuleConfigCodec {

    private static final String KEY_STRATEGY_TYPE = "strategyType";
    private static final String KEY_CALCULATION_MODE = "calculationMode";
    private static final String KEY_LEVEL_RATES = "levelRates";
    private static final String KEY_TIER_DIFF_RATES = "tierDiffRates";
    private static final String KEY_LEVEL_FIXED = "levelFixedPerUnit";
    private static final String KEY_TIER_DIFF_FIXED = "tierDiffFixedPerUnit";
    private static final int MAX_RATE_BPS = 10000;

    private static final ObjectMapper MAPPER = new ObjectMapper();

    public RuleConfigPayload parse(String json) {
        if (json == null || json.isBlank()) {
            throw invalid("规则配置 JSON 不能为空");
        }
        JsonNode root;
        try {
            root = MAPPER.readTree(json);
        } catch (JsonProcessingException e) {
            throw invalid("规则配置 JSON 解析失败: " + e.getOriginalMessage());
        }
        if (root == null || !root.isObject()) {
            throw invalid("规则配置 JSON 必须为对象");
        }
        CommissionStrategyType strategyType = parseEnum(root, KEY_STRATEGY_TYPE, CommissionStrategyType.class);
        CalculationMode calculationMode = parseEnum(root, KEY_CALCULATION_MODE, CalculationMode.class);
        if (calculationMode == null) {
            calculationMode = CalculationMode.RATE_BPS;
        }
        Map<Integer, Integer> levelRates = parseRateMap(root.get(KEY_LEVEL_RATES), KEY_LEVEL_RATES);
        Map<Integer, Integer> tierDiffRates = parseRateMap(root.get(KEY_TIER_DIFF_RATES), KEY_TIER_DIFF_RATES);
        Map<Integer, Long> levelFixed = parseFixedMap(root.get(KEY_LEVEL_FIXED), KEY_LEVEL_FIXED);
        Map<Integer, Long> tierDiffFixed = parseFixedMap(root.get(KEY_TIER_DIFF_FIXED), KEY_TIER_DIFF_FIXED);
        return new RuleConfigPayload(strategyType, calculationMode, levelRates, tierDiffRates, levelFixed, tierDiffFixed);
    }

    public String serialize(RuleConfigPayload payload) {
        if (payload == null) {
            throw invalid("规则配置载荷不能为空");
        }
        ObjectNode root = MAPPER.createObjectNode();
        if (payload.strategyType() == null) {
            root.putNull(KEY_STRATEGY_TYPE);
        } else {
            root.put(KEY_STRATEGY_TYPE, payload.strategyType().name());
        }
        CalculationMode mode = payload.calculationMode() == null
                ? CalculationMode.RATE_BPS : payload.calculationMode();
        root.put(KEY_CALCULATION_MODE, mode.name());
        writeRateMap(root, KEY_LEVEL_RATES, payload.levelRates());
        writeRateMap(root, KEY_TIER_DIFF_RATES, payload.tierDiffRates());
        writeFixedMap(root, KEY_LEVEL_FIXED, payload.levelFixedPerUnit());
        writeFixedMap(root, KEY_TIER_DIFF_FIXED, payload.tierDiffFixedPerUnit());
        try {
            return MAPPER.writeValueAsString(root);
        } catch (JsonProcessingException e) {
            throw invalid("规则配置 JSON 序列化失败: " + e.getOriginalMessage());
        }
    }

    public CommissionRuleSpec toRuleSpec(long ruleId, CommissionStrategyType strategyType, String ruleConfigJson) {
        if (strategyType == null) {
            throw invalid("主规则 strategyType 不能为空");
        }
        RuleConfigPayload payload = parse(ruleConfigJson);
        if (payload.calculationMode() == CalculationMode.FIXED_AMOUNT) {
            throw invalid("主规则仅允许 RATE_BPS 计算模式");
        }
        return buildSpec(ruleId, strategyType, payload);
    }

    public CommissionRuleSpec toOverrideRuleSpec(long ruleId,
                                                 CommissionStrategyType fallbackStrategy,
                                                 String overrideConfigJson) {
        RuleConfigPayload payload = parse(overrideConfigJson);
        CommissionStrategyType strategyType = payload.strategyType() != null
                ? payload.strategyType() : fallbackStrategy;
        if (strategyType == null) {
            throw invalid("覆盖规则 strategyType 缺失且无法继承主规则策略");
        }
        return buildSpec(ruleId, strategyType, payload);
    }

    private CommissionRuleSpec buildSpec(long ruleId, CommissionStrategyType strategyType, RuleConfigPayload payload) {
        CalculationMode mode = payload.calculationMode();
        if (mode == null) {
            throw invalid("calculationMode 不能为空");
        }
        boolean hasFixed = !payload.levelFixedPerUnit().isEmpty() || !payload.tierDiffFixedPerUnit().isEmpty();
        boolean hasRate = !payload.levelRates().isEmpty() || !payload.tierDiffRates().isEmpty();
        if (mode == CalculationMode.RATE_BPS && hasFixed) {
            throw invalid("RATE_BPS 模式不允许配置固定金额字段");
        }
        if (mode == CalculationMode.FIXED_AMOUNT && hasRate) {
            throw invalid("FIXED_AMOUNT 模式不允许配置费率字段");
        }
        return new CommissionRuleSpec(
                ruleId,
                strategyType,
                mode,
                toRateMap(payload.levelRates()),
                toRateMap(payload.tierDiffRates()),
                toFixedMap(payload.levelFixedPerUnit()),
                toFixedMap(payload.tierDiffFixedPerUnit()));
    }

    private static Map<Integer, RateBps> toRateMap(Map<Integer, Integer> source) {
        Map<Integer, RateBps> result = new LinkedHashMap<>();
        for (Map.Entry<Integer, Integer> entry : source.entrySet()) {
            result.put(entry.getKey(), RateBps.of(entry.getValue()));
        }
        return result;
    }

    private static Map<Integer, Money> toFixedMap(Map<Integer, Long> source) {
        Map<Integer, Money> result = new LinkedHashMap<>();
        for (Map.Entry<Integer, Long> entry : source.entrySet()) {
            result.put(entry.getKey(), Money.ofCents(entry.getValue()));
        }
        return result;
    }

    private static <E extends Enum<E>> E parseEnum(JsonNode root, String field, Class<E> enumType) {
        JsonNode node = root.get(field);
        if (node == null || node.isNull()) {
            return null;
        }
        if (!node.isTextual()) {
            throw invalid(field + " 必须为字符串");
        }
        try {
            return Enum.valueOf(enumType, node.asText());
        } catch (IllegalArgumentException e) {
            throw invalid(field + " 非法取值: " + node.asText());
        }
    }

    private static Map<Integer, Integer> parseRateMap(JsonNode node, String field) {
        Map<Integer, Integer> result = new LinkedHashMap<>();
        if (node == null || node.isNull()) {
            return result;
        }
        if (!node.isObject()) {
            throw invalid(field + " 必须为 JSON 对象");
        }
        var fields = node.fields();
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> entry = fields.next();
            int key = parseKey(entry.getKey(), field);
            JsonNode valueNode = entry.getValue();
            if (valueNode == null || !valueNode.isIntegralNumber() || !valueNode.canConvertToInt()) {
                throw invalid(field + " 的值必须为整数");
            }
            int value = valueNode.intValue();
            if (value < 0 || value > MAX_RATE_BPS) {
                throw invalid(field + " 费率必须在 0.." + MAX_RATE_BPS + " 之间, key=" + key + ", value=" + value);
            }
            result.put(key, value);
        }
        return result;
    }

    private static Map<Integer, Long> parseFixedMap(JsonNode node, String field) {
        Map<Integer, Long> result = new LinkedHashMap<>();
        if (node == null || node.isNull()) {
            return result;
        }
        if (!node.isObject()) {
            throw invalid(field + " 必须为 JSON 对象");
        }
        var fields = node.fields();
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> entry = fields.next();
            int key = parseKey(entry.getKey(), field);
            JsonNode valueNode = entry.getValue();
            if (valueNode == null || !valueNode.isIntegralNumber() || !valueNode.canConvertToLong()) {
                throw invalid(field + " 的值必须为整数");
            }
            long value = valueNode.longValue();
            if (value < 0) {
                throw invalid(field + " 固定金额不得为负数, key=" + key + ", value=" + value);
            }
            result.put(key, value);
        }
        return result;
    }

    private static int parseKey(String rawKey, String field) {
        int key;
        try {
            key = Integer.parseInt(rawKey);
        } catch (NumberFormatException e) {
            throw invalid(field + " 的 key 必须为数字字符串: " + rawKey);
        }
        if (key < 1) {
            throw invalid(field + " 的 key 必须 >= 1: " + rawKey);
        }
        return key;
    }

    private static void writeRateMap(ObjectNode root, String field, Map<Integer, Integer> map) {
        Map<Integer, Integer> source = map == null ? Map.of() : map;
        ObjectNode node = MAPPER.createObjectNode();
        for (Map.Entry<Integer, Integer> entry : source.entrySet()) {
            Integer key = entry.getKey();
            Integer value = entry.getValue();
            if (key == null || key < 1) {
                throw invalid(field + " 的 key 必须 >= 1");
            }
            if (value == null || value < 0 || value > MAX_RATE_BPS) {
                throw invalid(field + " 费率必须在 0.." + MAX_RATE_BPS + " 之间, key=" + key);
            }
            node.put(String.valueOf(key), value);
        }
        root.set(field, node);
    }

    private static void writeFixedMap(ObjectNode root, String field, Map<Integer, Long> map) {
        Map<Integer, Long> source = map == null ? Map.of() : map;
        ObjectNode node = MAPPER.createObjectNode();
        for (Map.Entry<Integer, Long> entry : source.entrySet()) {
            Integer key = entry.getKey();
            Long value = entry.getValue();
            if (key == null || key < 1) {
                throw invalid(field + " 的 key 必须 >= 1");
            }
            if (value == null || value < 0) {
                throw invalid(field + " 固定金额不得为负数, key=" + key);
            }
            node.put(String.valueOf(key), value);
        }
        root.set(field, node);
    }

    private static BusinessException invalid(String message) {
        return new BusinessException(ErrorCode.COMMISSION_RULE_INVALID, message);
    }
}
