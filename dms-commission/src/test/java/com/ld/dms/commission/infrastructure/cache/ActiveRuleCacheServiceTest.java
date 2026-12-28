package com.ld.dms.commission.infrastructure.cache;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.commission.application.event.ActiveRuleProvider;
import com.ld.dms.commission.application.event.ActiveRuleSnapshot;
import com.ld.dms.commission.domain.CalculationMode;
import com.ld.dms.commission.domain.CommissionRuleSpec;
import com.ld.dms.commission.domain.CommissionStrategyType;
import com.ld.dms.commission.domain.ItemOverrideSpec;
import com.ld.dms.commission.domain.OverrideScopeType;
import com.ld.dms.commission.domain.RateBps;
import com.ld.dms.commission.infrastructure.config.CommissionProperties;
import com.ld.dms.common.money.Money;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ActiveRuleCacheServiceTest {

    private static final long TENANT_ID = 77L;
    private static final String KEY = "dms:commission:active-rule:77";

    private StringRedisTemplate redisTemplate;
    private ValueOperations<String, String> valueOps;
    private ObjectProvider<StringRedisTemplate> redisTemplateProvider;
    private ActiveRuleProvider databaseRuleProvider;
    private ActiveRuleCacheService service;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        redisTemplate = mock(StringRedisTemplate.class);
        valueOps = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        redisTemplateProvider = mock(ObjectProvider.class);
        when(redisTemplateProvider.getIfAvailable()).thenReturn(redisTemplate);
        databaseRuleProvider = mock(ActiveRuleProvider.class);
        service = new ActiveRuleCacheService(redisTemplateProvider, databaseRuleProvider, new CommissionProperties());
    }

    @AfterEach
    void tearDown() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
        TransactionSynchronizationManager.setActualTransactionActive(false);
    }

    @Test
    void cacheHitReturnsSnapshotWithoutQueryingDatabase() throws Exception {
        ActiveRuleSnapshot snapshot = snapshot();
        when(valueOps.get(KEY)).thenReturn(cacheJson(snapshot));

        Optional<ActiveRuleSnapshot> result = service.getActiveDefaultRule(TENANT_ID);

        assertThat(result).contains(snapshot);
        verify(databaseRuleProvider, never()).getActiveDefaultRule(TENANT_ID);
        verify(valueOps, never()).set(anyString(), anyString(), eq(Duration.ofSeconds(600)));
    }

    @Test
    void cacheMissQueriesDatabaseAndWritesSixHundredSecondTtl() {
        ActiveRuleSnapshot snapshot = snapshot();
        when(valueOps.get(KEY)).thenReturn(null);
        when(databaseRuleProvider.getActiveDefaultRule(TENANT_ID)).thenReturn(Optional.of(snapshot));

        Optional<ActiveRuleSnapshot> result = service.getActiveDefaultRule(TENANT_ID);

        assertThat(result).contains(snapshot);
        verify(databaseRuleProvider).getActiveDefaultRule(TENANT_ID);
        ArgumentCaptor<String> json = ArgumentCaptor.forClass(String.class);
        verify(valueOps).set(eq(KEY), json.capture(), eq(Duration.ofSeconds(600)));
        assertThat(json.getValue()).contains("\"ruleId\":10");
    }

    @Test
    void cacheMissWithOverridesRoundTripsThroughSerializedPayload() {
        ActiveRuleSnapshot snapshot = snapshotWithOverrides();
        when(valueOps.get(KEY)).thenReturn(null);
        when(databaseRuleProvider.getActiveDefaultRule(TENANT_ID)).thenReturn(Optional.of(snapshot));

        service.getActiveDefaultRule(TENANT_ID);

        ArgumentCaptor<String> json = ArgumentCaptor.forClass(String.class);
        verify(valueOps).set(eq(KEY), json.capture(), eq(Duration.ofSeconds(600)));
        String cached = json.getValue();

        ActiveRuleCacheService secondService = new ActiveRuleCacheService(
                redisTemplateProvider, databaseRuleProvider, new CommissionProperties());
        when(valueOps.get(KEY)).thenReturn(cached);
        Optional<ActiveRuleSnapshot> result = secondService.getActiveDefaultRule(TENANT_ID);
        assertThat(result).contains(snapshot);
    }

    @Test
    void noActiveRuleWritesEmptyMarkerWithSixtySecondTtlAndNextHitSkipsDatabase() {
        when(valueOps.get(KEY)).thenReturn(null);
        when(databaseRuleProvider.getActiveDefaultRule(TENANT_ID)).thenReturn(Optional.empty());

        Optional<ActiveRuleSnapshot> first = service.getActiveDefaultRule(TENANT_ID);

        assertThat(first).isEmpty();
        verify(databaseRuleProvider).getActiveDefaultRule(TENANT_ID);
        verify(valueOps).set(KEY, ActiveRuleCacheService.EMPTY_MARKER, Duration.ofSeconds(60));

        when(valueOps.get(KEY)).thenReturn(ActiveRuleCacheService.EMPTY_MARKER);
        Optional<ActiveRuleSnapshot> second = service.getActiveDefaultRule(TENANT_ID);

        assertThat(second).isEmpty();
        verify(databaseRuleProvider).getActiveDefaultRule(TENANT_ID);
    }

    @Test
    void evictAfterCommitRegistersSynchronizationAndDeletesOnlyOnCommit() {
        TransactionSynchronizationManager.setActualTransactionActive(true);
        TransactionSynchronizationManager.initSynchronization();

        service.evictAfterCommit(TENANT_ID);

        verify(redisTemplate, never()).delete(KEY);
        List<TransactionSynchronization> synchronizations = TransactionSynchronizationManager.getSynchronizations();
        assertThat(synchronizations).hasSize(1);
        synchronizations.forEach(TransactionSynchronization::afterCommit);
        verify(redisTemplate).delete(KEY);
    }

    @Test
    void evictAfterCommitDoesNotDeleteOnRollback() {
        TransactionSynchronizationManager.setActualTransactionActive(true);
        TransactionSynchronizationManager.initSynchronization();

        service.evictAfterCommit(TENANT_ID);

        List<TransactionSynchronization> synchronizations = TransactionSynchronizationManager.getSynchronizations();
        synchronizations.forEach(sync -> sync.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));
        verify(redisTemplate, never()).delete(KEY);
    }

    @Test
    void evictWithoutActiveTransactionDeletesImmediately() {
        service.evictAfterCommit(TENANT_ID);

        verify(redisTemplate).delete(KEY);
    }

    @Test
    void evictRegisteredDuringAfterCommitStillDeletesOnCommittedCompletion() {
        TransactionSynchronizationManager.setActualTransactionActive(true);
        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                service.evictAfterCommit(TENANT_ID);
            }
        });

        List<TransactionSynchronization> afterCommitSnapshot = TransactionSynchronizationManager.getSynchronizations();
        afterCommitSnapshot.forEach(TransactionSynchronization::afterCommit);
        verify(redisTemplate, never()).delete(KEY);

        TransactionSynchronizationManager.getSynchronizations()
                .forEach(sync -> sync.afterCompletion(TransactionSynchronization.STATUS_COMMITTED));
        verify(redisTemplate).delete(KEY);
    }

    @Test
    void redisReadExceptionDegradesToDatabaseAndLogsWarn() {
        when(valueOps.get(KEY)).thenThrow(new RedisConnectionFailureException("redis down"));
        ActiveRuleSnapshot snapshot = snapshot();
        when(databaseRuleProvider.getActiveDefaultRule(TENANT_ID)).thenReturn(Optional.of(snapshot));

        Logger logger = (Logger) LoggerFactory.getLogger(ActiveRuleCacheService.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            Optional<ActiveRuleSnapshot> result = service.getActiveDefaultRule(TENANT_ID);

            assertThat(result).contains(snapshot);
            verify(databaseRuleProvider).getActiveDefaultRule(TENANT_ID);
            assertThat(appender.list).hasSize(1);
            ILoggingEvent event = appender.list.get(0);
            assertThat(event.getLevel().toString()).isEqualTo("WARN");
            assertThat(event.getFormattedMessage())
                    .contains("COMMISSION_RULE_CACHE_READ_FAILED")
                    .contains("tenantId=77");
        } finally {
            logger.detachAppender(appender);
        }
    }

    @Test
    void redisWriteExceptionReturnsDatabaseResultWithoutFailing() {
        ActiveRuleSnapshot snapshot = snapshot();
        when(valueOps.get(KEY)).thenReturn(null);
        when(databaseRuleProvider.getActiveDefaultRule(TENANT_ID)).thenReturn(Optional.of(snapshot));
        org.mockito.Mockito.doThrow(new RedisConnectionFailureException("write failed"))
                .when(valueOps).set(eq(KEY), anyString(), eq(Duration.ofSeconds(600)));

        assertThatCode(() -> {
            Optional<ActiveRuleSnapshot> result = service.getActiveDefaultRule(TENANT_ID);
            assertThat(result).contains(snapshot);
        }).doesNotThrowAnyException();
        verify(databaseRuleProvider).getActiveDefaultRule(TENANT_ID);
    }

    @Test
    void redisDeleteExceptionIsSwallowed() {
        when(valueOps.get(KEY)).thenReturn(null);
        when(databaseRuleProvider.getActiveDefaultRule(TENANT_ID)).thenReturn(Optional.empty());
        org.mockito.Mockito.doThrow(new RedisConnectionFailureException("delete failed"))
                .when(redisTemplate).delete(KEY);

        assertThatCode(() -> {
            service.getActiveDefaultRule(TENANT_ID);
            service.evictAfterCommit(TENANT_ID);
        }).doesNotThrowAnyException();
    }

    @Test
    void missingRedisTemplateFallsBackToDatabase() {
        when(redisTemplateProvider.getIfAvailable()).thenReturn(null);
        ActiveRuleSnapshot snapshot = snapshot();
        when(databaseRuleProvider.getActiveDefaultRule(TENANT_ID)).thenReturn(Optional.of(snapshot));

        Optional<ActiveRuleSnapshot> result = service.getActiveDefaultRule(TENANT_ID);
        assertThat(result).contains(snapshot);
        assertThatCode(() -> service.evictAfterCommit(TENANT_ID)).doesNotThrowAnyException();
    }

    @Test
    void corruptCachePayloadEvictsKeyAndReloadsFromDatabase() {
        when(valueOps.get(KEY)).thenReturn("{not-json");
        ActiveRuleSnapshot snapshot = snapshot();
        when(databaseRuleProvider.getActiveDefaultRule(TENANT_ID)).thenReturn(Optional.of(snapshot));

        Optional<ActiveRuleSnapshot> result = service.getActiveDefaultRule(TENANT_ID);

        assertThat(result).contains(snapshot);
        verify(redisTemplate).delete(KEY);
        verify(databaseRuleProvider).getActiveDefaultRule(TENANT_ID);
    }

    private static ActiveRuleSnapshot snapshot() {
        CommissionRuleSpec rule = new CommissionRuleSpec(
                10L,
                CommissionStrategyType.HYBRID,
                CalculationMode.RATE_BPS,
                Map.of(1, RateBps.of(500), 2, RateBps.of(200)),
                Map.of(1, RateBps.of(300)),
                Map.of(),
                Map.of());
        return new ActiveRuleSnapshot(10L, rule, List.of());
    }

    private static ActiveRuleSnapshot snapshotWithOverrides() {
        CommissionRuleSpec rule = snapshot().defaultRule();
        CommissionRuleSpec fixedOverride = new CommissionRuleSpec(
                21L,
                CommissionStrategyType.MULTI_LEVEL_RATE,
                CalculationMode.FIXED_AMOUNT,
                Map.of(),
                Map.of(),
                Map.of(1, Money.ofCents(150)),
                Map.of());
        List<ItemOverrideSpec> overrides = List.of(
                new ItemOverrideSpec(OverrideScopeType.SKU, "SKU-1", true, fixedOverride),
                new ItemOverrideSpec(OverrideScopeType.CATEGORY, "CAT-1", false, null));
        return new ActiveRuleSnapshot(10L, rule, overrides);
    }

    private static String cacheJson(ActiveRuleSnapshot snapshot) throws Exception {
        return new ObjectMapper().writeValueAsString(ActiveRuleSnapshotCache.from(snapshot));
    }
}
