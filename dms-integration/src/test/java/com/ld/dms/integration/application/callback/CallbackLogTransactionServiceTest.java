package com.ld.dms.integration.application.callback;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.AbstractWrapper;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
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
import org.springframework.dao.DuplicateKeyException;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class CallbackLogTransactionServiceTest {

    private static final long TENANT_ID = 9L;
    private static final String CHANNEL = "MALL_A";
    private static final String EVENT_ID = "evt-1001";
    private static final LocalDateTime FROM = LocalDateTime.of(2026, 12, 1, 0, 0, 0);
    private static final LocalDateTime TO = LocalDateTime.of(2026, 12, 31, 0, 0, 0);

    private CallbackLogMapper callbackLogMapper;
    private CallbackLogTransactionService service;

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, CallbackLogEntity.class);
    }

    @BeforeEach
    void setUp() {
        TenantContext.setTenantId(TENANT_ID);
        callbackLogMapper = mock(CallbackLogMapper.class);
        service = new CallbackLogTransactionService(callbackLogMapper);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void claimInsertsReceivedLogAndReturnsProceed() {
        doAnswer(invocation -> {
            invocation.<CallbackLogEntity>getArgument(0).setId(501L);
            return 1;
        }).when(callbackLogMapper).insert(any(CallbackLogEntity.class));

        CallbackClaimResult result = service.claimOrReplay(TENANT_ID, CHANNEL, EVENT_ID,
                CallbackEventType.ORDER_PAID, "{\"orderNo\":\"O1\"}");

        assertThat(result.action()).isEqualTo(CallbackClaimAction.PROCEED);
        assertThat(result.logId()).isEqualTo(501L);
        assertThat(result.cachedResultJson()).isNull();
        ArgumentCaptor<CallbackLogEntity> captor = ArgumentCaptor.forClass(CallbackLogEntity.class);
        verify(callbackLogMapper).insert(captor.capture());
        CallbackLogEntity inserted = captor.getValue();
        assertThat(inserted.getTenantId()).isEqualTo(TENANT_ID);
        assertThat(inserted.getChannelCode()).isEqualTo(CHANNEL);
        assertThat(inserted.getEventId()).isEqualTo(EVENT_ID);
        assertThat(inserted.getEventType()).isEqualTo("ORDER_PAID");
        assertThat(inserted.getPayloadJson()).isEqualTo("{\"orderNo\":\"O1\"}");
        assertThat(inserted.getProcessStatus()).isEqualTo("RECEIVED");
    }

    @Test
    @SuppressWarnings("unchecked")
    void claimReplaysProcessedLogWithCachedResult() {
        when(callbackLogMapper.insert(any(CallbackLogEntity.class))).thenThrow(new DuplicateKeyException("dup"));
        when(callbackLogMapper.selectOne(any(Wrapper.class)))
                .thenReturn(log(88L, CallbackProcessStatus.PROCESSED, null, "{\"orderId\":100}"));

        CallbackClaimResult result = service.claimOrReplay(TENANT_ID, CHANNEL, EVENT_ID,
                CallbackEventType.ORDER_PAID, "{}");

        assertThat(result.action()).isEqualTo(CallbackClaimAction.REPLAY_PROCESSED);
        assertThat(result.logId()).isEqualTo(88L);
        assertThat(result.cachedResultJson()).isEqualTo("{\"orderId\":100}");
        ArgumentCaptor<Wrapper<CallbackLogEntity>> captor = ArgumentCaptor.forClass(Wrapper.class);
        verify(callbackLogMapper).selectOne(captor.capture());
        assertThat(captor.getValue().getSqlSegment())
                .contains("tenant_id").contains("channel_code").contains("event_id");
        verify(callbackLogMapper, never()).update(any(), any());
    }

    @Test
    void claimThrowsConflictWhenDuplicateIsStillReceived() {
        when(callbackLogMapper.insert(any(CallbackLogEntity.class))).thenThrow(new DuplicateKeyException("dup"));
        when(callbackLogMapper.selectOne(any(Wrapper.class)))
                .thenReturn(log(88L, CallbackProcessStatus.RECEIVED, null, null));

        assertBusinessError(() -> service.claimOrReplay(TENANT_ID, CHANNEL, EVENT_ID,
                CallbackEventType.ORDER_PAID, "{}"), ErrorCode.CONFLICT);
        verify(callbackLogMapper, never()).update(any(), any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void claimRerunsFailedLogWithConditionalUpdate() {
        when(callbackLogMapper.insert(any(CallbackLogEntity.class))).thenThrow(new DuplicateKeyException("dup"));
        when(callbackLogMapper.selectOne(any(Wrapper.class)))
                .thenReturn(log(88L, CallbackProcessStatus.FAILED, "boom", null));
        when(callbackLogMapper.update(isNull(), any())).thenReturn(1);

        CallbackClaimResult result = service.claimOrReplay(TENANT_ID, CHANNEL, EVENT_ID,
                CallbackEventType.ORDER_PAID, "{\"fresh\":true}");

        assertThat(result.action()).isEqualTo(CallbackClaimAction.PROCEED);
        assertThat(result.logId()).isEqualTo(88L);
        ArgumentCaptor<AbstractWrapper<CallbackLogEntity, ?, ?>> captor =
                ArgumentCaptor.forClass(AbstractWrapper.class);
        verify(callbackLogMapper).update(isNull(), captor.capture());
        LambdaUpdateWrapper<CallbackLogEntity> wrapper =
                (LambdaUpdateWrapper<CallbackLogEntity>) (Object) captor.getValue();
        assertThat(wrapper.getSqlSet())
                .contains("process_status=").contains("payload_json=").contains("error_message=");
        assertThat(wrapper.getSqlSegment())
                .contains("id").contains("process_status").doesNotContain("tenant_id");
        assertThat(wrapper.getParamNameValuePairs().values())
                .contains(88L, "RECEIVED", "{\"fresh\":true}").containsNull();
    }

    @Test
    void claimThrowsConflictWhenFailedLogAlreadyClaimedConcurrently() {
        when(callbackLogMapper.insert(any(CallbackLogEntity.class))).thenThrow(new DuplicateKeyException("dup"));
        when(callbackLogMapper.selectOne(any(Wrapper.class)))
                .thenReturn(log(88L, CallbackProcessStatus.FAILED, "boom", null));
        when(callbackLogMapper.update(isNull(), any())).thenReturn(0);

        assertBusinessError(() -> service.claimOrReplay(TENANT_ID, CHANNEL, EVENT_ID,
                CallbackEventType.ORDER_PAID, "{}"), ErrorCode.CONFLICT);
    }

    @Test
    @SuppressWarnings("unchecked")
    void markProcessedSetsStatusClearsErrorAndStoresSummary() {
        service.markProcessed(88L, "{\"orderId\":100}");

        ArgumentCaptor<AbstractWrapper<CallbackLogEntity, ?, ?>> captor =
                ArgumentCaptor.forClass(AbstractWrapper.class);
        verify(callbackLogMapper).update(isNull(), captor.capture());
        LambdaUpdateWrapper<CallbackLogEntity> wrapper =
                (LambdaUpdateWrapper<CallbackLogEntity>) (Object) captor.getValue();
        assertThat(wrapper.getSqlSet())
                .contains("process_status=").contains("error_message=").contains("extra_json=");
        assertThat(wrapper.getSqlSegment()).contains("id");
        assertThat(wrapper.getParamNameValuePairs().values())
                .contains(88L, "PROCESSED", "{\"orderId\":100}").containsNull();
    }

    @Test
    @SuppressWarnings("unchecked")
    void markFailedTruncatesErrorMessageAndStripsStackLines() {
        String longMessage = "invalid state " + "x".repeat(600)
                + "\n\tat com.ld.dms.Foo.bar(Foo.java:10)\n"
                + "Caused by: java.lang.IllegalStateException";

        service.markFailed(88L, longMessage);

        ArgumentCaptor<AbstractWrapper<CallbackLogEntity, ?, ?>> captor =
                ArgumentCaptor.forClass(AbstractWrapper.class);
        verify(callbackLogMapper).update(isNull(), captor.capture());
        LambdaUpdateWrapper<CallbackLogEntity> wrapper =
                (LambdaUpdateWrapper<CallbackLogEntity>) (Object) captor.getValue();
        assertThat(wrapper.getSqlSet()).contains("process_status=").contains("error_message=");
        assertThat(wrapper.getSqlSegment()).contains("id");
        String stored = wrapper.getParamNameValuePairs().values().stream()
                .filter(v -> v instanceof String s && s.startsWith("invalid state"))
                .map(String.class::cast)
                .findFirst().orElseThrow();
        assertThat(stored).hasSize(500).startsWith("invalid state").doesNotContain("\n").doesNotContain("at com.ld.dms");
        assertThat(wrapper.getParamNameValuePairs().values()).contains("FAILED");
        assertThat(wrapper.getParamNameValuePairs().values())
                .anyMatch(v -> v instanceof Number n && n.longValue() == 88L);
    }

    @Test
    void markFailedKeepsShortMessageAndNullSafe() {
        assertThat(CallbackLogTransactionService.truncateErrorMessage("bad amount")).isEqualTo("bad amount");
        assertThat(CallbackLogTransactionService.truncateErrorMessage("a".repeat(500))).hasSize(500);
        assertThat(CallbackLogTransactionService.truncateErrorMessage(null)).isNull();
    }

    @Test
    void pageCallbacksRejectsPageSizeAboveOneHundredAndInvalidSortBy() {
        assertBusinessError(() -> service.pageCallbacks(new CallbackLogQuery(
                null, null, null, null, null, null, null, null, 1, 101)), ErrorCode.BAD_REQUEST);
        assertBusinessError(() -> service.pageCallbacks(new CallbackLogQuery(
                null, null, null, null, null, null, null, null, 0, 20)), ErrorCode.BAD_REQUEST);
        assertBusinessError(() -> service.pageCallbacks(new CallbackLogQuery(
                null, null, null, null, null, null, "payloadJson", "desc", 1, 20)), ErrorCode.BAD_REQUEST);
        assertBusinessError(() -> service.pageCallbacks(new CallbackLogQuery(
                null, null, null, null, null, null, "id; DROP TABLE", "desc", 1, 20)), ErrorCode.BAD_REQUEST);
        assertBusinessError(() -> service.pageCallbacks(new CallbackLogQuery(
                null, null, null, null, TO, FROM, null, null, 1, 20)), ErrorCode.BAD_REQUEST);
        verifyNoInteractions(callbackLogMapper);
    }

    @Test
    @SuppressWarnings("unchecked")
    void pageCallbacksAppliesTenantFiltersHalfOpenRangeAndDefaultSort() {
        CallbackLogEntity entity = log(88L, CallbackProcessStatus.FAILED, "boom", null);
        entity.setCreatedAt(FROM);
        entity.setUpdatedAt(FROM.plusHours(1));
        when(callbackLogMapper.selectPage(any(Page.class), any(Wrapper.class))).thenAnswer(invocation -> {
            Page<CallbackLogEntity> pageArg = invocation.getArgument(0);
            pageArg.setRecords(List.of(entity));
            pageArg.setTotal(1L);
            return pageArg;
        });

        PageResult<CallbackLogItemView> page = service.pageCallbacks(new CallbackLogQuery(
                CHANNEL, CallbackEventType.ORDER_PAID, CallbackProcessStatus.FAILED, EVENT_ID,
                FROM, TO, null, null, 2, 10));

        assertThat(page.total()).isEqualTo(1L);
        assertThat(page.pageNo()).isEqualTo(2);
        assertThat(page.pageSize()).isEqualTo(10);
        assertThat(page.items()).hasSize(1);
        CallbackLogItemView item = page.items().get(0);
        assertThat(item.id()).isEqualTo(88L);
        assertThat(item.channelCode()).isEqualTo(CHANNEL);
        assertThat(item.eventId()).isEqualTo(EVENT_ID);
        assertThat(item.eventType()).isEqualTo(CallbackEventType.ORDER_PAID);
        assertThat(item.processStatus()).isEqualTo(CallbackProcessStatus.FAILED);
        assertThat(item.errorMessage()).isEqualTo("boom");
        assertThat(item.createdAt()).isEqualTo(FROM);
        assertThat(item.updatedAt()).isEqualTo(FROM.plusHours(1));

        ArgumentCaptor<Page<CallbackLogEntity>> pageCaptor = ArgumentCaptor.forClass(Page.class);
        ArgumentCaptor<AbstractWrapper<CallbackLogEntity, ?, ?>> wrapperCaptor = ArgumentCaptor.forClass(AbstractWrapper.class);
        verify(callbackLogMapper).selectPage(pageCaptor.capture(), wrapperCaptor.capture());
        assertThat(pageCaptor.getValue().getCurrent()).isEqualTo(2);
        assertThat(pageCaptor.getValue().getSize()).isEqualTo(10);
        String sql = wrapperCaptor.getValue().getSqlSegment();
        assertThat(sql)
                .contains("tenant_id").contains("channel_code").contains("event_type")
                .contains("process_status").contains("event_id")
                .contains("created_at >=").contains("created_at <")
                .contains("ORDER BY id DESC")
                .doesNotContain("LIMIT");
        assertThat(wrapperCaptor.getValue().getParamNameValuePairs().values())
                .contains(TENANT_ID, CHANNEL, "ORDER_PAID", "FAILED", EVENT_ID, FROM, TO);
    }

    @Test
    @SuppressWarnings("unchecked")
    void pageCallbacksHonorsCreatedAtSortAscending() {
        when(callbackLogMapper.selectPage(any(Page.class), any(Wrapper.class))).thenAnswer(invocation -> {
            Page<CallbackLogEntity> pageArg = invocation.getArgument(0);
            pageArg.setRecords(List.of());
            pageArg.setTotal(0L);
            return pageArg;
        });

        PageResult<CallbackLogItemView> page = service.pageCallbacks(new CallbackLogQuery(
                null, null, null, null, null, null, "createdAt", "asc", 1, 20));

        assertThat(page.items()).isEmpty();
        ArgumentCaptor<AbstractWrapper<CallbackLogEntity, ?, ?>> wrapperCaptor = ArgumentCaptor.forClass(AbstractWrapper.class);
        verify(callbackLogMapper).selectPage(any(Page.class), wrapperCaptor.capture());
        assertThat(wrapperCaptor.getValue().getSqlSegment())
                .contains("ORDER BY created_at ASC,id ASC");
    }

    @Test
    @SuppressWarnings("unchecked")
    void getCallbackDetailReturnsViewAndThrowsNotFoundWhenMissing() {
        when(callbackLogMapper.selectOne(any(Wrapper.class))).thenReturn(null);
        assertBusinessError(() -> service.getCallbackDetail(404L), ErrorCode.NOT_FOUND);

        CallbackLogEntity entity = log(88L, CallbackProcessStatus.PROCESSED, null, "{\"orderId\":100}");
        entity.setPayloadJson("{\"orderNo\":\"O1\"}");
        entity.setCreatedAt(FROM);
        entity.setUpdatedAt(TO);
        when(callbackLogMapper.selectOne(any(Wrapper.class))).thenReturn(entity);

        CallbackLogDetailView detail = service.getCallbackDetail(88L);

        assertThat(detail.id()).isEqualTo(88L);
        assertThat(detail.payloadJson()).isEqualTo("{\"orderNo\":\"O1\"}");
        assertThat(detail.resultSummaryJson()).isEqualTo("{\"orderId\":100}");
        assertThat(detail.processStatus()).isEqualTo(CallbackProcessStatus.PROCESSED);
        ArgumentCaptor<AbstractWrapper<CallbackLogEntity, ?, ?>> captor = ArgumentCaptor.forClass(AbstractWrapper.class);
        verify(callbackLogMapper, org.mockito.Mockito.times(2)).selectOne(captor.capture());
        assertThat(captor.getValue().getSqlSegment()).contains("tenant_id").contains("id");
        assertThat(captor.getValue().getParamNameValuePairs().values()).contains(TENANT_ID, 88L);
    }

    private static CallbackLogEntity log(long id, CallbackProcessStatus status, String error, String extraJson) {
        CallbackLogEntity entity = new CallbackLogEntity();
        entity.setId(id);
        entity.setTenantId(TENANT_ID);
        entity.setChannelCode(CHANNEL);
        entity.setEventId(EVENT_ID);
        entity.setEventType("ORDER_PAID");
        entity.setProcessStatus(status.name());
        entity.setErrorMessage(error);
        entity.setExtraJson(extraJson);
        return entity;
    }

    private static void assertBusinessError(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, ErrorCode expected) {
        assertThatThrownBy(call)
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(expected);
    }
}
