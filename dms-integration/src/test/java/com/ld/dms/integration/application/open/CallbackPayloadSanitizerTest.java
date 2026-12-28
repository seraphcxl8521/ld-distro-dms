package com.ld.dms.integration.application.open;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CallbackPayloadSanitizerTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final CallbackPayloadSanitizer sanitizer = new CallbackPayloadSanitizer(objectMapper);

    @Test
    void masksSensitiveKeysRecursivelyAndKeepsBusinessFields() throws Exception {
        String raw = """
                {
                  "externalOrderNo": "SO-20261228-1",
                  "paidAmount": 12345,
                  "buyerMobile": "13800138000",
                  "buyer": {
                    "name": "Alice",
                    "phone": "13900139000",
                    "idCard": "110101199001011234",
                    "bankCard": "6222021234567890123"
                  },
                  "items": [
                    {"skuCode": "SKU-1", "qty": 2},
                    {"skuCode": "SKU-2", "payee_account": "6222000011112222"}
                  ],
                  "meta": {
                    "Secret_Key": "s3cr3t",
                    "accessToken": "tok-123",
                    "Password": "p@ss",
                    "passwd": "p@ss2"
                  }
                }
                """;

        JsonNode result = objectMapper.readTree(sanitizer.sanitizeJson(raw));

        assertThat(result.get("externalOrderNo").asText()).isEqualTo("SO-20261228-1");
        assertThat(result.get("paidAmount").asLong()).isEqualTo(12345);
        assertThat(result.get("buyerMobile").asText()).isEqualTo("***");
        assertThat(result.at("/buyer/name").asText()).isEqualTo("Alice");
        assertThat(result.at("/buyer/phone").asText()).isEqualTo("***");
        assertThat(result.at("/buyer/idCard").asText()).isEqualTo("***");
        assertThat(result.at("/buyer/bankCard").asText()).isEqualTo("***");
        assertThat(result.at("/items/0/skuCode").asText()).isEqualTo("SKU-1");
        assertThat(result.at("/items/0/qty").asInt()).isEqualTo(2);
        assertThat(result.at("/items/1/payee_account").asText()).isEqualTo("***");
        assertThat(result.at("/meta/Secret_Key").asText()).isEqualTo("***");
        assertThat(result.at("/meta/accessToken").asText()).isEqualTo("***");
        assertThat(result.at("/meta/Password").asText()).isEqualTo("***");
        assertThat(result.at("/meta/passwd").asText()).isEqualTo("***");
    }

    @Test
    void masksNestedSensitiveValuesRegardlessOfOriginalType() throws Exception {
        String raw = "{\"token\":{\"value\":\"abc\"},\"phones\":[\"13800138000\",\"13900139000\"],"
                + "\"contacts\":[{\"phone\":\"13800138000\"},{\"name\":\"Bob\"}]}";

        JsonNode result = objectMapper.readTree(sanitizer.sanitizeJson(raw));

        assertThat(result.get("token").asText()).isEqualTo("***");
        assertThat(result.get("phones").asText()).isEqualTo("***");
        assertThat(result.at("/contacts/0/phone").asText()).isEqualTo("***");
        assertThat(result.at("/contacts/1/name").asText()).isEqualTo("Bob");
    }

    @Test
    void returnsEmptyObjectForNullOrBlank() {
        assertThat(sanitizer.sanitizeJson(null)).isEqualTo("{}");
        assertThat(sanitizer.sanitizeJson("")).isEqualTo("{}");
        assertThat(sanitizer.sanitizeJson("   ")).isEqualTo("{}");
    }

    @Test
    void returnsSafePlaceholderForInvalidJson() throws Exception {
        String result = sanitizer.sanitizeJson("not-json {mobile=13800138000");

        JsonNode node = objectMapper.readTree(result);
        assertThat(node.size()).isEqualTo(1);
        assertThat(node.get("_raw").asText()).isEqualTo("<non-json-redacted>");
    }
}
