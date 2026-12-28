package com.ld.dms.distributor.domain;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;

/**
 * 晋升规则 JSON 编解码：非法 JSON 统一转换为 BusinessException(BAD_REQUEST)。
 */
public final class UpgradeRuleCodec {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private UpgradeRuleCodec() {
    }

    public static String serialize(UpgradeRule rule) {
        try {
            return MAPPER.writeValueAsString(rule);
        } catch (JsonProcessingException e) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "晋升规则序列化失败");
        }
    }

    public static UpgradeRule deserialize(String json) {
        if (json == null || json.isBlank()) {
            return UpgradeRule.empty();
        }
        try {
            UpgradeRule rule = MAPPER.readValue(json, UpgradeRule.class);
            return rule == null ? UpgradeRule.empty() : rule;
        } catch (JsonProcessingException e) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "晋升规则 JSON 格式非法");
        }
    }
}
