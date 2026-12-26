package com.ld.dms.app.web;

import com.ld.dms.common.trace.TraceConstants;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

class TraceIdFilterTest {

    private final TraceIdFilter filter = new TraceIdFilter();

    @Test
    void reusesIncomingTraceIdAndClearsMdcAfterRequest() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(TraceConstants.TRACE_ID_HEADER, "trace-123");
        MockHttpServletResponse response = new MockHttpServletResponse();
        String[] mdcInsideChain = new String[1];
        FilterChain chain = (req, res) -> mdcInsideChain[0] = MDC.get(TraceConstants.MDC_TRACE_ID);

        filter.doFilter(request, response, chain);

        assertThat(mdcInsideChain[0]).isEqualTo("trace-123");
        assertThat(response.getHeader(TraceConstants.TRACE_ID_HEADER)).isEqualTo("trace-123");
        assertThat(MDC.get(TraceConstants.MDC_TRACE_ID)).isNull();
    }

    @Test
    void generatesTraceIdWhenMissingAndStillClearsMdcOnException() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = (req, res) -> {
            throw new IllegalStateException("boom");
        };

        Throwable thrown = catchThrowable(() -> filter.doFilter(request, response, chain));

        assertThat(thrown).isInstanceOf(IllegalStateException.class);
        assertThat(response.getHeader(TraceConstants.TRACE_ID_HEADER)).isNotBlank();
        assertThat(MDC.get(TraceConstants.MDC_TRACE_ID)).isNull();
    }

    private static Throwable catchThrowable(ThrowingRunnable runnable) {
        try {
            runnable.run();
            return null;
        } catch (Throwable t) {
            return t;
        }
    }

    @FunctionalInterface
    private interface ThrowingRunnable {
        void run() throws Exception;
    }
}
