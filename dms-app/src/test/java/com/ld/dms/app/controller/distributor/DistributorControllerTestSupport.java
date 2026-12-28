package com.ld.dms.app.controller.distributor;

import cn.dev33.satoken.context.mock.SaTokenContextMockUtil;
import com.ld.dms.app.web.GlobalExceptionHandler;
import com.ld.dms.common.trace.TraceConstants;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.slf4j.MDC;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.concurrent.Callable;

final class DistributorControllerTestSupport {

    static final String TRACE_ID = "trace-distributor-controller-test";

    private DistributorControllerTestSupport() {
    }

    static MockMvc mockMvc(Object controller) {
        return MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    static void withLogin(long distributorId, Callable<?> action) throws Exception {
        SaTokenContextMockUtil.setMockContext();
        try {
            IamStpKit.DISTRIBUTOR.login(distributorId);
            action.call();
        } finally {
            SaTokenContextMockUtil.clearContext();
        }
    }

    static void putTraceId() {
        MDC.put(TraceConstants.MDC_TRACE_ID, TRACE_ID);
    }

    static void clearTraceId() {
        MDC.remove(TraceConstants.MDC_TRACE_ID);
    }
}
