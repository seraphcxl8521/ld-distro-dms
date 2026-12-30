package com.ld.dms.integration.application.callback;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.AbstractWrapper;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.integration.domain.CallbackEventType;
import com.ld.dms.integration.domain.CallbackLogEntity;
import com.ld.dms.integration.domain.CallbackProcessStatus;
import com.ld.dms.integration.infrastructure.mapper.CallbackLogMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.lang.reflect.RecordComponent;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class IntegrationQueryFacadeImplTest {

    private static final long TENANT_ID = 9L;
    private static final long OTHER_TENANT_ID = 8L;
    private static final String CHANNEL = "MALL_A";
    private static final String EVENT_ID = "evt-1001";
    private static final LocalDateTime FROM = LocalDateTime.of(2026, 12, 1, 0, 0, 0);
    private static final LocalDateTime TO = LocalDateTime.of(2026, 12, 31, 0, 0, 0);

    private CallbackLogMapper callbackLogMapper;
    private IntegrationQueryFacadeImpl facade;

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, CallbackLogEntity.class);
    }

    @BeforeEach
    void setUp() {
        callbackLogMapper = mock(CallbackLogMapper.class);
        facade = new IntegrationQueryFacadeImpl(new CallbackLogTransactionService(callbackLogMapper));
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    @SuppressWarnings("unchecked")
    void pageFailedCallbacksForcesFailedStatusAndReturnsSafeSummary() {
        CallbackLogEntity entity = log(88L);
        entity.setPayloadJson("{\"sign\":\"SIGNATURE-MUST-NOT-LEAK\"}");
        entity.setExtraJson("{\"result\":\"secret\"}");
        AtomicLong capturedTenant = new AtomicLong();
        when(callbackLogMapper.selectPage(any(Page.class), any(Wrapper.class))).thenAnswer(invocation -> {
            capturedTenant.set(TenantContext.getTenantId());
            Page<CallbackLogEntity> pageArg = invocation.getArgument(0);
            pageArg.setRecords(List.of(entity));
            pageArg.setTotal(1L);
            return pageArg;
        });
        TenantContext.setTenantId(OTHER_TENANT_ID);

        PageResult<CallbackLogItemView> page = facade.pageFailedCallbacks(TENANT_ID, new CallbackLogQuery(
                CHANNEL, CallbackEventType.ORDER_PAID, CallbackProcessStatus.PROCESSED, EVENT_ID,
                FROM, TO, null, null, 2, 50));

        assertThat(capturedTenant.get()).isEqualTo(TENANT_ID);
        assertThat(TenantContext.getTenantId()).isEqualTo(OTHER_TENANT_ID);
        assertThat(page.pageNo()).isEqualTo(2);
        assertThat(page.pageSize()).isEqualTo(50);
        CallbackLogItemView item = page.items().get(0);
        assertThat(item.id()).isEqualTo(88L);
        assertThat(item.channelCode()).isEqualTo(CHANNEL);
        assertThat(item.eventId()).isEqualTo(EVENT_ID);
        assertThat(item.processStatus()).isEqualTo(CallbackProcessStatus.FAILED);
        assertThat(item.errorMessage()).isEqualTo("boom");

        assertThat(Arrays.stream(CallbackLogItemView.class.getRecordComponents())
                .map(RecordComponent::getName).toList())
                .doesNotContain("payloadJson", "resultSummaryJson", "extraJson", "signature", "secret");

        ArgumentCaptor<AbstractWrapper<CallbackLogEntity, ?, ?>> wrapperCaptor =
                ArgumentCaptor.forClass(AbstractWrapper.class);
        ArgumentCaptor<Page<CallbackLogEntity>> pageCaptor = ArgumentCaptor.forClass(Page.class);
        verify(callbackLogMapper).selectPage(pageCaptor.capture(), wrapperCaptor.capture());
        assertThat(pageCaptor.getValue().getCurrent()).isEqualTo(2);
        assertThat(pageCaptor.getValue().getSize()).isEqualTo(50);
        assertThat(wrapperCaptor.getValue().getSqlSegment())
                .contains("tenant_id").contains("process_status")
                .doesNotContain("payload_json").doesNotContain("extra_json");
        assertThat(wrapperCaptor.getValue().getParamNameValuePairs().values())
                .contains(TENANT_ID, "FAILED", CHANNEL, "ORDER_PAID", EVENT_ID)
                .doesNotContain(CallbackProcessStatus.PROCESSED)
                .doesNotContain("SIGNATURE-MUST-NOT-LEAK");
    }

    @Test
    void pageFailedCallbacksRejectsOversizedPageAndInvalidTenant() {
        assertThatThrownBy(() -> facade.pageFailedCallbacks(TENANT_ID, new CallbackLogQuery(
                null, null, null, null, null, null, null, null, 1, 51)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        assertThatThrownBy(() -> facade.pageFailedCallbacks(TENANT_ID, new CallbackLogQuery(
                null, null, null, null, null, null, null, null, 0, 20)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        assertThatThrownBy(() -> facade.pageFailedCallbacks(0L, null))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        verifyNoInteractions(callbackLogMapper);
    }

    private static CallbackLogEntity log(long id) {
        CallbackLogEntity entity = new CallbackLogEntity();
        entity.setId(id);
        entity.setTenantId(TENANT_ID);
        entity.setChannelCode(CHANNEL);
        entity.setEventId(EVENT_ID);
        entity.setEventType(CallbackEventType.ORDER_PAID.name());
        entity.setProcessStatus(CallbackProcessStatus.FAILED.name());
        entity.setErrorMessage("boom");
        entity.setCreatedAt(FROM);
        entity.setUpdatedAt(FROM.plusHours(1));
        return entity;
    }
}
