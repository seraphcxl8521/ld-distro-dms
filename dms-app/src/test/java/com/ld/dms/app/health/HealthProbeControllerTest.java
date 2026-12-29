package com.ld.dms.app.health;

import com.ld.dms.app.web.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.boot.actuate.health.CompositeHealth;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthComponent;
import org.springframework.boot.actuate.health.HealthEndpoint;
import org.springframework.boot.actuate.health.Status;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class HealthProbeControllerTest {

    private static final String TRACE_ID = "trace-health-1";

    @Test
    void livenessReturns200Up() throws Exception {
        MockMvc mockMvc = mockMvcWith(providerWith(null));

        mockMvc.perform(get("/internal/health/liveness").header("X-Trace-Id", TRACE_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.status").value("UP"))
                .andExpect(jsonPath("$.traceId").value(TRACE_ID));
    }

    @Test
    void readinessReturns200ReadyWithComponentsWhenAllDependenciesUp() throws Exception {
        HealthEndpoint healthEndpoint = mock(HealthEndpoint.class);
        CompositeHealth composite = mock(CompositeHealth.class);
        when(composite.getStatus()).thenReturn(Status.UP);
        when(composite.getComponents()).thenReturn(Map.of(
                "db", Health.up().build(),
                "redis", Health.up().build()));
        when(healthEndpoint.health()).thenReturn(composite);
        MockMvc mockMvc = mockMvcWith(providerWith(healthEndpoint));

        mockMvc.perform(get("/internal/health/readiness").header("X-Trace-Id", TRACE_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.status").value("READY"))
                .andExpect(jsonPath("$.data.components.db").value("UP"))
                .andExpect(jsonPath("$.data.components.redis").value("UP"))
                .andExpect(jsonPath("$.traceId").value(TRACE_ID));
    }

    @Test
    void readinessReturns503NotReadyAndHidesInternalDetailsWhenDependencyDown() throws Exception {
        HealthEndpoint healthEndpoint = mock(HealthEndpoint.class);
        CompositeHealth composite = mock(CompositeHealth.class);
        String secretMessage = "jdbc:mysql://secret-host:3306/ld_distro_dms?password=super-secret-password";
        when(composite.getStatus()).thenReturn(Status.DOWN);
        when(composite.getComponents()).thenReturn(Map.of(
                "db", Health.down(new IllegalStateException(secretMessage)).build(),
                "redis", Health.up().build()));
        when(healthEndpoint.health()).thenReturn(composite);
        MockMvc mockMvc = mockMvcWith(providerWith(healthEndpoint));

        String body = mockMvc.perform(get("/internal/health/readiness").header("X-Trace-Id", TRACE_ID))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.data.status").value("NOT_READY"))
                .andExpect(jsonPath("$.data.components.db").value("DOWN"))
                .andExpect(jsonPath("$.data.components.redis").value("UP"))
                .andExpect(jsonPath("$.traceId").value(TRACE_ID))
                .andReturn().getResponse().getContentAsString();

        assertThat(body).doesNotContain("super-secret-password");
        assertThat(body).doesNotContain("jdbc:mysql");
        assertThat(body).doesNotContain("secret-host");
        assertThat(body).doesNotContain("IllegalStateException");
    }

    @Test
    void readinessReturns503NotReadyAndHidesExceptionWhenHealthProbeThrows() throws Exception {
        HealthEndpoint healthEndpoint = mock(HealthEndpoint.class);
        when(healthEndpoint.health()).thenThrow(new IllegalStateException("redis://:top-secret@redis-host:6379"));
        MockMvc mockMvc = mockMvcWith(providerWith(healthEndpoint));

        String body = mockMvc.perform(get("/internal/health/readiness").header("X-Trace-Id", TRACE_ID))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.data.status").value("NOT_READY"))
                .andReturn().getResponse().getContentAsString();

        assertThat(body).doesNotContain("top-secret");
        assertThat(body).doesNotContain("redis-host");
        assertThat(body).doesNotContain("IllegalStateException");
    }

    @Test
    void readinessReturns503NotReadyWhenActuatorHealthEndpointUnavailable() throws Exception {
        MockMvc mockMvc = mockMvcWith(new StaticListableBeanFactory().getBeanProvider(HealthEndpoint.class));

        mockMvc.perform(get("/internal/health/readiness").header("X-Trace-Id", TRACE_ID))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.data.status").value("NOT_READY"));
    }

    private static MockMvc mockMvcWith(ObjectProvider<HealthEndpoint> healthEndpointProvider) {
        return MockMvcBuilders.standaloneSetup(new HealthProbeController(healthEndpointProvider))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    private static ObjectProvider<HealthEndpoint> providerWith(HealthEndpoint healthEndpoint) {
        StaticListableBeanFactory beanFactory = new StaticListableBeanFactory();
        if (healthEndpoint != null) {
            beanFactory.addBean("healthEndpoint", healthEndpoint);
        }
        return beanFactory.getBeanProvider(HealthEndpoint.class);
    }
}
