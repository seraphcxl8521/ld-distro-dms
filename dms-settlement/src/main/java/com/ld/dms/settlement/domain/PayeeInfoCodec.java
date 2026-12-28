package com.ld.dms.settlement.domain;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.security.PiiCryptoService;
import org.springframework.stereotype.Component;

import java.util.regex.Pattern;

/**
 * 收款信息校验、加密落库与脱敏摘要编解码器。
 */
@Component
public class PayeeInfoCodec {

    private static final Pattern CARD_NO = Pattern.compile("\\d{12,25}");

    private final PiiCryptoService piiCryptoService;
    private final ObjectMapper objectMapper;

    public PayeeInfoCodec(PiiCryptoService piiCryptoService, ObjectMapper objectMapper) {
        this.piiCryptoService = piiCryptoService;
        this.objectMapper = objectMapper;
    }

    public EncodedPayeeInfo validateAndEncode(PayoutChannel channel, PayeeInfo raw) {
        if (channel == null || raw == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "收款渠道与收款信息不能为空");
        }
        PayeeInfo normalized = normalize(channel, raw);
        String json = toJson(normalized);
        String encrypted = piiCryptoService.encrypt(json);
        String masked = mask(channel, normalized);
        return new EncodedPayeeInfo(encrypted, masked);
    }

    public PayeeInfo decrypt(String encrypted) {
        String json = piiCryptoService.decrypt(encrypted);
        try {
            return objectMapper.readValue(json, PayeeInfo.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("收款信息解析失败");
        }
    }

    private PayeeInfo normalize(PayoutChannel channel, PayeeInfo raw) {
        String openId = trimToNull(raw.openId());
        String account = trimToNull(raw.account());
        String bankName = trimToNull(raw.bankName());
        String cardNo = trimToNull(raw.cardNo());
        String realName = trimToNull(raw.realName());
        String accountName = trimToNull(raw.accountName());
        switch (channel) {
            case WECHAT -> {
                requireField(openId, "openId");
                requireField(realName, "realName");
            }
            case ALIPAY -> {
                requireField(account, "account");
                requireField(realName, "realName");
            }
            case BANK -> {
                requireField(bankName, "bankName");
                requireField(cardNo, "cardNo");
                requireField(accountName, "accountName");
                cardNo = normalizeCardNo(cardNo);
            }
        }
        return new PayeeInfo(openId, account, bankName, cardNo, realName, accountName);
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static void requireField(String value, String field) {
        if (value == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "收款信息缺少必填字段: " + field);
        }
    }

    private static String normalizeCardNo(String raw) {
        String digits = raw.replaceAll("\\s+", "");
        if (!CARD_NO.matcher(digits).matches()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "银行卡号格式非法");
        }
        return digits;
    }

    private String toJson(PayeeInfo info) {
        try {
            return objectMapper.writeValueAsString(info);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("收款信息序列化失败");
        }
    }

    private static String mask(PayoutChannel channel, PayeeInfo info) {
        return switch (channel) {
            case WECHAT -> maskOpenId(info.openId()) + " (" + maskName(info.realName()) + ")";
            case ALIPAY -> maskAccount(info.account()) + " (" + maskName(info.realName()) + ")";
            case BANK -> maskBank(info.bankName(), info.cardNo(), info.accountName());
        };
    }

    private static String maskBank(String bankName, String cardNo, String accountName) {
        String first4 = cardNo.substring(0, 4);
        String last4 = cardNo.substring(cardNo.length() - 4);
        return bankName + " " + first4 + "****" + last4 + " (" + maskName(accountName) + ")";
    }

    static String maskName(String name) {
        if (name == null || name.isBlank()) {
            return "";
        }
        String value = name.trim();
        int length = value.length();
        if (length == 1) {
            return "*";
        }
        if (length == 2) {
            return "*" + value.substring(1);
        }
        return value.charAt(0) + "*" + value.charAt(length - 1);
    }

    static String maskOpenId(String openId) {
        if (openId == null || openId.isBlank()) {
            return "";
        }
        String value = openId.trim();
        int length = value.length();
        if (length > 8) {
            return value.substring(0, 4) + "****" + value.substring(length - 4);
        }
        if (length >= 2) {
            return value.charAt(0) + "****" + value.charAt(length - 1);
        }
        return "****";
    }

    static String maskAccount(String account) {
        if (account == null || account.isBlank()) {
            return "";
        }
        String value = account.trim();
        int at = value.indexOf('@');
        if (at > 0) {
            String local = value.substring(0, at);
            String domain = value.substring(at);
            String maskedLocal = local.length() <= 1 ? "*" : local.charAt(0) + "***";
            return maskedLocal + domain;
        }
        int length = value.length();
        if (length >= 6) {
            return value.substring(0, 2) + "****" + value.substring(length - 2);
        }
        if (length >= 3) {
            return value.charAt(0) + "****" + value.charAt(length - 1);
        }
        if (length == 2) {
            return value.charAt(0) + "*";
        }
        return "*";
    }
}
