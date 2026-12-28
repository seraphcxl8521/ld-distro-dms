package com.ld.dms.integration.application.open;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.stereotype.Component;

import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 回调报文入库前脱敏：递归替换常见敏感键名的值，非法 JSON 兜底为安全占位对象。
 */
@Component
public class CallbackPayloadSanitizer {

    private static final String MASK = "***";
    private static final String NON_JSON_PLACEHOLDER = "<non-json-redacted>";

    private static final List<String> SENSITIVE_KEYWORDS = List.of(
            "mobile", "phone", "idcard", "bankcard", "secret", "token",
            "password", "passwd", "payeeaccount");

    private final ObjectMapper objectMapper;

    public CallbackPayloadSanitizer(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public String sanitizeJson(String rawJson) {
        if (rawJson == null || rawJson.isBlank()) {
            return "{}";
        }
        JsonNode root;
        try {
            root = objectMapper.readTree(rawJson);
        } catch (JsonProcessingException e) {
            return toJson(objectMapper.createObjectNode().put("_raw", NON_JSON_PLACEHOLDER));
        }
        if (root == null || root.isMissingNode()) {
            return "{}";
        }
        redact(root);
        return toJson(root);
    }

    private void redact(JsonNode node) {
        if (node instanceof ObjectNode objectNode) {
            Iterator<Map.Entry<String, JsonNode>> fields = objectNode.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> field = fields.next();
                if (isSensitiveKey(field.getKey())) {
                    objectNode.put(field.getKey(), MASK);
                } else {
                    redact(field.getValue());
                }
            }
        } else if (node instanceof ArrayNode arrayNode) {
            for (JsonNode element : arrayNode) {
                redact(element);
            }
        }
    }

    private static boolean isSensitiveKey(String key) {
        if (key == null) {
            return false;
        }
        String normalized = key.toLowerCase(Locale.ROOT).replace("_", "").replace("-", "");
        for (String keyword : SENSITIVE_KEYWORDS) {
            if (normalized.contains(keyword)) {
                return true;
            }
        }
        return false;
    }

    private String toJson(JsonNode node) {
        try {
            return objectMapper.writeValueAsString(node);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize sanitized JSON", e);
        }
    }
}
