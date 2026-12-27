package com.ld.dms.app.controller.tenant;

import cn.dev33.satoken.context.mock.SaTokenContextMockUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.app.web.GlobalExceptionHandler;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.slf4j.MDC;
import com.ld.dms.common.trace.TraceConstants;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.concurrent.Callable;

final class TenantControllerTestSupport {

    static final String TRACE_ID = "trace-controller-test";

    private TenantControllerTestSupport() {
    }

    static MockMvc mockMvc(Object controller) {
        return MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    static ObjectMapper json() {
        return new ObjectMapper().findAndRegisterModules();
    }

    static void withLogin(long userId, Callable<?> action) throws Exception {
        SaTokenContextMockUtil.setMockContext();
        try {
            IamStpKit.TENANT.login(userId);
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
