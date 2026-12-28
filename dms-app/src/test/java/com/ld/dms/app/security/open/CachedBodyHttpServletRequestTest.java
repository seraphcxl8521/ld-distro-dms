package com.ld.dms.app.security.open;

import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CachedBodyHttpServletRequestTest {

    @Test
    void emptyBodyReadsEmpty() throws IOException {
        CachedBodyHttpServletRequest wrapper = new CachedBodyHttpServletRequest(new MockHttpServletRequest());

        assertThat(wrapper.getCachedBody()).isEmpty();
        assertThat(wrapper.getInputStream().readAllBytes()).isEmpty();
        assertThat(wrapper.getReader().readLine()).isNull();
    }

    @Test
    void jsonBodyCanBeReadMultipleTimes() throws IOException {
        MockHttpServletRequest raw = new MockHttpServletRequest();
        raw.setContent("{\"orderNo\":\"A1\"}".getBytes(StandardCharsets.UTF_8));
        CachedBodyHttpServletRequest wrapper = new CachedBodyHttpServletRequest(raw);

        assertThat(new String(wrapper.getCachedBody(), StandardCharsets.UTF_8)).isEqualTo("{\"orderNo\":\"A1\"}");
        assertThat(new String(wrapper.getInputStream().readAllBytes(), StandardCharsets.UTF_8))
                .isEqualTo("{\"orderNo\":\"A1\"}");
        assertThat(wrapper.getReader().readLine()).isEqualTo("{\"orderNo\":\"A1\"}");
        assertThat(wrapper.getContentLength()).isEqualTo(16);
        assertThat(wrapper.getContentLengthLong()).isEqualTo(16L);
    }

    @Test
    void bodyExactlyAtLimitIsAccepted() throws IOException {
        byte[] body = new byte[CachedBodyHttpServletRequest.MAX_BODY_BYTES];
        MockHttpServletRequest raw = new MockHttpServletRequest();
        raw.setContent(body);

        CachedBodyHttpServletRequest wrapper = new CachedBodyHttpServletRequest(raw);

        assertThat(wrapper.getCachedBody()).hasSize(CachedBodyHttpServletRequest.MAX_BODY_BYTES);
        assertThat(wrapper.getInputStream().readAllBytes()).hasSize(CachedBodyHttpServletRequest.MAX_BODY_BYTES);
    }

    @Test
    void bodyOneByteOverLimitIsRejectedAsBadRequest() {
        byte[] body = new byte[CachedBodyHttpServletRequest.MAX_BODY_BYTES + 1];
        MockHttpServletRequest raw = new MockHttpServletRequest();
        raw.setContent(body);

        assertThatThrownBy(() -> new CachedBodyHttpServletRequest(raw))
                .isInstanceOf(BusinessException.class)
                .hasMessage("请求体大小超过 1MB 上限")
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
    }

    @Test
    void oversizedContentLengthIsRejectedBeforeReadingStream() {
        MockHttpServletRequest raw = new MockHttpServletRequest() {
            @Override
            public long getContentLengthLong() {
                return CachedBodyHttpServletRequest.MAX_BODY_BYTES + 1L;
            }

            @Override
            public int getContentLength() {
                return CachedBodyHttpServletRequest.MAX_BODY_BYTES + 1;
            }

            @Override
            public jakarta.servlet.ServletInputStream getInputStream() {
                throw new AssertionError("stream must not be read when Content-Length exceeds limit");
            }
        };

        assertThatThrownBy(() -> new CachedBodyHttpServletRequest(raw))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
    }
}
