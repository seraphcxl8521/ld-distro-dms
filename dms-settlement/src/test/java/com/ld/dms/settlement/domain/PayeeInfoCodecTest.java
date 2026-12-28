package com.ld.dms.settlement.domain;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.security.PiiCryptoService;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PayeeInfoCodecTest {

    private final PiiCryptoService crypto = new PiiCryptoService("test-master-key", "test-hmac-salt");
    private final PayeeInfoCodec codec = new PayeeInfoCodec(crypto, new ObjectMapper());

    @Test
    void wechatRoundTripAndMask() {
        PayeeInfo raw = new PayeeInfo("oAuthOpenId1234567890", null, null, null, "张三丰", null);

        EncodedPayeeInfo encoded = codec.validateAndEncode(PayoutChannel.WECHAT, raw);

        assertThat(encoded.encrypted()).isNotBlank();
        assertThat(encoded.masked()).contains("oAut****7890").doesNotContain("oAuthOpenId1234567890");
        assertThat(encoded.masked()).contains("张*丰").doesNotContain("张三丰");
        assertThat(codec.decrypt(encoded.encrypted())).isEqualTo(raw);
    }

    @Test
    void alipayRoundTripAndMask() {
        PayeeInfo phone = new PayeeInfo(null, "13812345678", null, null, "李四", null);
        EncodedPayeeInfo encodedPhone = codec.validateAndEncode(PayoutChannel.ALIPAY, phone);
        assertThat(encodedPhone.masked()).contains("13****78").doesNotContain("13812345678");
        assertThat(encodedPhone.masked()).contains("*四").doesNotContain("李四");
        assertThat(codec.decrypt(encodedPhone.encrypted())).isEqualTo(phone);

        PayeeInfo email = new PayeeInfo(null, "alice@example.com", null, null, "王五", null);
        EncodedPayeeInfo encodedEmail = codec.validateAndEncode(PayoutChannel.ALIPAY, email);
        assertThat(encodedEmail.masked()).contains("a***@example.com").doesNotContain("alice@example.com");
        assertThat(codec.decrypt(encodedEmail.encrypted())).isEqualTo(email);
    }

    @Test
    void bankRoundTripAndMask() {
        PayeeInfo raw = new PayeeInfo(null, null, "招商银行", "6225 8800 1234 8899", null, "张三丰");

        EncodedPayeeInfo encoded = codec.validateAndEncode(PayoutChannel.BANK, raw);

        assertThat(encoded.encrypted()).isNotBlank();
        assertThat(encoded.masked())
                .isEqualTo("招商银行 6225****8899 (张*丰)")
                .doesNotContain("6225880012348899")
                .doesNotContain("6225 8800 1234 8899")
                .doesNotContain("张三丰");
        PayeeInfo decrypted = codec.decrypt(encoded.encrypted());
        assertThat(decrypted.cardNo()).isEqualTo("6225880012348899");
        assertThat(decrypted.bankName()).isEqualTo("招商银行");
        assertThat(decrypted.accountName()).isEqualTo("张三丰");
    }

    @Test
    void missingRequiredFieldsThrowBadRequest() {
        assertBadRequest(PayoutChannel.WECHAT, new PayeeInfo("openid", null, null, null, null, null));
        assertBadRequest(PayoutChannel.WECHAT, new PayeeInfo("openid", null, null, null, "  ", null));
        assertBadRequest(PayoutChannel.ALIPAY, new PayeeInfo(null, null, null, null, "张三", null));
        assertBadRequest(PayoutChannel.ALIPAY, new PayeeInfo(null, "13812345678", null, null, null, null));
        assertBadRequest(PayoutChannel.BANK, new PayeeInfo(null, null, null, "6225880012348899", null, "张三"));
        assertBadRequest(PayoutChannel.BANK, new PayeeInfo(null, null, "招商银行", null, null, "张三"));
        assertBadRequest(PayoutChannel.BANK, new PayeeInfo(null, null, "招商银行", "6225880012348899", null, " "));
    }

    @Test
    void invalidBankCardNoThrowsBadRequest() {
        assertBadRequest(PayoutChannel.BANK, new PayeeInfo(null, null, "招商银行", "6225abcd12348899", null, "张三"));
        assertBadRequest(PayoutChannel.BANK, new PayeeInfo(null, null, "招商银行", "12345678901", null, "张三"));
        assertBadRequest(PayoutChannel.BANK, new PayeeInfo(null, null, "招商银行", "12345678901234567890123456", null, "张三"));
    }

    @Test
    void exceptionMessageDoesNotLeakPlaintext() {
        assertThatThrownBy(() -> codec.validateAndEncode(PayoutChannel.WECHAT,
                new PayeeInfo("secretOpenIdValue", null, null, null, null, null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageNotContaining("secretOpenIdValue");
    }

    private void assertBadRequest(PayoutChannel channel, PayeeInfo raw) {
        assertThatThrownBy(() -> codec.validateAndEncode(channel, raw))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
    }
}
