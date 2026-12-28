package com.ld.dms.integration.application.channel;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.AbstractWrapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.common.audit.SecurityAuditLogger;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.security.PiiCryptoService;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.integration.domain.ChannelConfigEntity;
import com.ld.dms.integration.domain.ChannelStatus;
import com.ld.dms.integration.domain.ChannelType;
import com.ld.dms.integration.infrastructure.mapper.ChannelConfigMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ChannelConfigServiceTest {

    private static final long TENANT_ID = 31L;
    private static final long OPERATOR_ID = 100L;

    private ChannelConfigMapper mapper;
    private PiiCryptoService piiCryptoService;
    private ChannelConfigService service;
    private ListAppender<ILoggingEvent> auditAppender;

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, ChannelConfigEntity.class);
    }

    @BeforeEach
    void setUp() {
        TenantContext.setTenantId(TENANT_ID);
        mapper = mock(ChannelConfigMapper.class);
        piiCryptoService = new PiiCryptoService("test-master-key", "test-hmac-salt");
        service = new ChannelConfigService(mapper, piiCryptoService, new ObjectMapper());
        auditAppender = new ListAppender<>();
        auditAppender.start();
        ((Logger) LoggerFactory.getLogger(SecurityAuditLogger.LOGGER_NAME)).addAppender(auditAppender);
    }

    @AfterEach
    void tearDown() {
        ((Logger) LoggerFactory.getLogger(SecurityAuditLogger.LOGGER_NAME)).detachAppender(auditAppender);
        TenantContext.clear();
    }

    @Test
    void createMallWebhookGeneratesHighEntropyCredentialsAndReturnsOneTimeSecret() {
        AtomicReference<ChannelConfigEntity> insertedRef = new AtomicReference<>();
        doAnswer(invocation -> {
            ChannelConfigEntity entity = invocation.getArgument(0);
            entity.setId(6001L);
            insertedRef.set(entity);
            return 1;
        }).when(mapper).insert(any(ChannelConfigEntity.class));

        ChannelSecretCreatedView result = service.createChannel(new CreateChannelCommand(
                ChannelType.MALL_WEBHOOK, "MALL_A", "please-ignore", "please-ignore", "{\"shopId\":1}"), OPERATOR_ID);

        ChannelConfigEntity inserted = insertedRef.get();
        assertThat(inserted.getTenantId()).isEqualTo(TENANT_ID);
        assertThat(inserted.getChannelType()).isEqualTo("MALL_WEBHOOK");
        assertThat(inserted.getChannelCode()).isEqualTo("MALL_A");
        assertThat(inserted.getAppKey()).matches("^ak_[0-9a-f]{24}$");
        assertThat(inserted.getStatus()).isEqualTo("ACTIVE");
        assertThat(inserted.getDeleteToken()).isZero();
        assertThat(inserted.getDeletedAt()).isNull();
        assertThat(inserted.getSecretEncrypted()).startsWith("v1:").doesNotContain("please-ignore");

        assertThat(result.plainSecret()).matches("^[0-9a-f]{64}$");
        assertThat(piiCryptoService.decrypt(inserted.getSecretEncrypted())).isEqualTo(result.plainSecret());
        ChannelConfigView view = result.channel();
        assertThat(view.id()).isEqualTo(6001L);
        assertThat(view.secretConfigured()).isTrue();
        assertThat(view.extraConfigJson()).isEqualTo("{\"shopId\":1}");
        assertThat(auditAppender.list).hasSize(1);
        assertThat(auditAppender.list.get(0).getFormattedMessage())
                .contains("\"action\":\"CHANNEL_CREATE\"")
                .contains("\"tenantId\":31")
                .contains("\"operatorId\":100")
                .doesNotContain(result.plainSecret());
    }

    @Test
    void createMallWebhookTwiceProducesDifferentCredentials() {
        doAnswer(invocation -> {
            invocation.<ChannelConfigEntity>getArgument(0).setId(1L);
            return 1;
        }).when(mapper).insert(any(ChannelConfigEntity.class));

        ChannelSecretCreatedView first = service.createChannel(new CreateChannelCommand(
                ChannelType.MALL_WEBHOOK, "MALL_A", null, null, null), OPERATOR_ID);
        ChannelSecretCreatedView second = service.createChannel(new CreateChannelCommand(
                ChannelType.MALL_WEBHOOK, "MALL_A", null, null, null), OPERATOR_ID);

        assertThat(first.channel().appKey()).isNotEqualTo(second.channel().appKey());
        assertThat(first.plainSecret()).isNotEqualTo(second.plainSecret());
    }

    @Test
    void createPayoutEncryptsSecretAndNeverReturnsPlaintext() {
        AtomicReference<ChannelConfigEntity> insertedRef = new AtomicReference<>();
        doAnswer(invocation -> {
            ChannelConfigEntity entity = invocation.getArgument(0);
            entity.setId(6002L);
            insertedRef.set(entity);
            return 1;
        }).when(mapper).insert(any(ChannelConfigEntity.class));

        ChannelSecretCreatedView result = service.createChannel(new CreateChannelCommand(
                ChannelType.PAYOUT_WECHAT, "WX_PAYOUT", " wx-app-key ", "payout-secret", null), OPERATOR_ID);

        assertThat(result.plainSecret()).isNull();
        assertThat(result.channel().appKey()).isEqualTo("wx-app-key");
        assertThat(result.channel().secretConfigured()).isTrue();
        ChannelConfigEntity inserted = insertedRef.get();
        assertThat(inserted.getSecretEncrypted()).startsWith("v1:").doesNotContain("payout-secret");
        assertThat(piiCryptoService.decrypt(inserted.getSecretEncrypted())).isEqualTo("payout-secret");
        assertThat(auditAppender.list).hasSize(1);
        assertThat(auditAppender.list.get(0).getFormattedMessage()).doesNotContain("payout-secret");
    }

    @Test
    void createPayoutRequiresAppKeyAndSecret() {
        assertBusinessError(() -> service.createChannel(new CreateChannelCommand(
                ChannelType.PAYOUT_ALIPAY, "ALI", null, "secret", null), OPERATOR_ID), ErrorCode.BAD_REQUEST);
        assertBusinessError(() -> service.createChannel(new CreateChannelCommand(
                ChannelType.PAYOUT_ALIPAY, "ALI", "ak", " ", null), OPERATOR_ID), ErrorCode.BAD_REQUEST);
        assertBusinessError(() -> service.createChannel(new CreateChannelCommand(
                ChannelType.PAYOUT_ALIPAY, "ALI", "", "secret", null), OPERATOR_ID), ErrorCode.BAD_REQUEST);
        verify(mapper, never()).insert(any(ChannelConfigEntity.class));
    }

    @Test
    void createRejectsBlankOrInvalidChannelCodeAndInvalidJson() {
        assertBusinessError(() -> service.createChannel(new CreateChannelCommand(
                ChannelType.MALL_WEBHOOK, null, null, null, null), OPERATOR_ID), ErrorCode.BAD_REQUEST);
        assertBusinessError(() -> service.createChannel(new CreateChannelCommand(
                ChannelType.MALL_WEBHOOK, " ", null, null, null), OPERATOR_ID), ErrorCode.BAD_REQUEST);
        assertBusinessError(() -> service.createChannel(new CreateChannelCommand(
                ChannelType.MALL_WEBHOOK, "a", null, null, null), OPERATOR_ID), ErrorCode.BAD_REQUEST);
        assertBusinessError(() -> service.createChannel(new CreateChannelCommand(
                ChannelType.MALL_WEBHOOK, "bad code!", null, null, null), OPERATOR_ID), ErrorCode.BAD_REQUEST);
        assertBusinessError(() -> service.createChannel(new CreateChannelCommand(
                ChannelType.MALL_WEBHOOK, "x".repeat(65), null, null, null), OPERATOR_ID), ErrorCode.BAD_REQUEST);
        assertBusinessError(() -> service.createChannel(new CreateChannelCommand(
                ChannelType.MALL_WEBHOOK, "MALL_A", null, null, "{bad"), OPERATOR_ID), ErrorCode.BAD_REQUEST);
        assertBusinessError(() -> service.createChannel(null, OPERATOR_ID), ErrorCode.BAD_REQUEST);
        verify(mapper, never()).insert(any(ChannelConfigEntity.class));
        assertThat(auditAppender.list).isEmpty();
    }

    @Test
    void createMapsDuplicateKeyToConflict() {
        when(mapper.insert(any(ChannelConfigEntity.class))).thenThrow(new DuplicateKeyException("dup"));

        assertThatThrownBy(() -> service.createChannel(new CreateChannelCommand(
                ChannelType.MALL_WEBHOOK, "MALL_A", null, null, null), OPERATOR_ID))
                .isInstanceOf(BusinessException.class)
                .hasMessage("渠道编码或 AppKey 已存在")
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.CONFLICT);
        assertThat(auditAppender.list).isEmpty();
    }

    @Test
    void listChannelsFiltersByDeleteTokenAndOptionalTypeStatusOrderedByIdDesc() {
        ChannelConfigEntity first = entity(2L, ChannelType.MALL_WEBHOOK, "MALL_B", "ak_b", "v1:cipher", "ACTIVE");
        ChannelConfigEntity second = entity(1L, ChannelType.PAYOUT_BANK, "BANK_A", "bank-key", "v1:cipher", "INACTIVE");
        when(mapper.selectList(any())).thenReturn(List.of(first, second));

        List<ChannelConfigView> rows = service.listChannels(ChannelType.PAYOUT_BANK, ChannelStatus.INACTIVE);

        assertThat(rows).extracting(ChannelConfigView::id).containsExactly(2L, 1L);
        assertThat(rows).allSatisfy(view -> assertThat(view.secretConfigured()).isTrue());
        @SuppressWarnings("unchecked")
        ArgumentCaptor<LambdaQueryWrapper<ChannelConfigEntity>> captor = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(mapper).selectList(captor.capture());
        String sql = captor.getValue().getSqlSegment();
        assertThat(sql).contains("tenant_id")
                .contains("delete_token")
                .contains("channel_type")
                .contains("status")
                .contains("ORDER BY id DESC");
        assertThat(captor.getValue().getParamNameValuePairs())
                .containsValues(TENANT_ID, 0L, "PAYOUT_BANK", "INACTIVE");
    }

    @Test
    void getChannelThrowsNotFoundWhenMissingOrDeleted() {
        when(mapper.selectOne(any())).thenReturn(null);

        assertBusinessError(() -> service.getChannel(404L), ErrorCode.NOT_FOUND);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<LambdaQueryWrapper<ChannelConfigEntity>> captor = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(mapper).selectOne(captor.capture());
        assertThat(captor.getValue().getSqlSegment()).contains("tenant_id").contains("delete_token");
        assertThat(captor.getValue().getParamNameValuePairs()).containsValues(TENANT_ID, 404L, 0L);
    }

    @Test
    void updateMallWebhookAllowsOnlyExtraConfigJson() {
        ChannelConfigEntity existing = entity(7L, ChannelType.MALL_WEBHOOK, "MALL_A", "ak_original", "v1:original", "ACTIVE");
        when(mapper.selectOne(any())).thenReturn(existing);

        ChannelConfigView view = service.updateChannel(7L,
                new UpdateChannelCommand(null, null, "{\"timeout\":3}"), OPERATOR_ID);

        assertThat(view.extraConfigJson()).isEqualTo("{\"timeout\":3}");
        assertThat(view.appKey()).isEqualTo("ak_original");
        captureSet(wrapper -> {
            assertThat(wrapper.getSqlSet()).contains("app_key").contains("secret_encrypted")
                    .contains("extra_config_json").contains("updated_at");
            assertThat(wrapper.getSqlSegment()).contains("tenant_id").contains("delete_token");
            assertThat(wrapper.getParamNameValuePairs())
                    .containsValue("ak_original").containsValue("v1:original");
        });
        assertThat(auditAppender.list).hasSize(1);
        assertThat(auditAppender.list.get(0).getFormattedMessage()).contains("\"action\":\"CHANNEL_UPDATE\"");
        verify(mapper, never()).insert(any(ChannelConfigEntity.class));
    }

    @Test
    void updateMallWebhookRejectsAppKeyOrSecretOverride() {
        ChannelConfigEntity existing = entity(7L, ChannelType.MALL_WEBHOOK, "MALL_A", "ak_original", "v1:original", "ACTIVE");
        when(mapper.selectOne(any())).thenReturn(existing);

        assertBusinessError(() -> service.updateChannel(7L,
                new UpdateChannelCommand("ak_new", null, null), OPERATOR_ID), ErrorCode.UNPROCESSABLE_ENTITY);
        assertBusinessError(() -> service.updateChannel(7L,
                new UpdateChannelCommand(null, "new-secret", null), OPERATOR_ID), ErrorCode.UNPROCESSABLE_ENTITY);
        verify(mapper, never()).update(any(), any());
        assertThat(auditAppender.list).isEmpty();
    }

    @Test
    void updatePayoutReplacesAppKeyAndKeepsSecretWhenBlank() {
        ChannelConfigEntity existing = entity(8L, ChannelType.PAYOUT_ALIPAY, "ALI_A", "old-key", "v1:keep-me", "ACTIVE");
        when(mapper.selectOne(any())).thenReturn(existing);

        ChannelConfigView kept = service.updateChannel(8L,
                new UpdateChannelCommand(" new-key ", "  ", null), OPERATOR_ID);

        assertThat(kept.appKey()).isEqualTo("new-key");
        assertThat(kept.extraConfigJson()).isEqualTo("{\"k\":1}");
        captureSet(wrapper -> {
            assertThat(wrapper.getParamNameValuePairs()).containsValue("new-key").containsValue("v1:keep-me");
        });
    }

    @Test
    void updatePayoutReencryptsSecretWhenProvidedAndRejectsInvalidJson() {
        ChannelConfigEntity existing = entity(8L, ChannelType.PAYOUT_BANK, "BANK_A", "old-key", "v1:old", "ACTIVE");
        when(mapper.selectOne(any())).thenReturn(existing);
        AtomicReference<Object> capturedCipher = new AtomicReference<>();
        doAnswer(invocation -> {
            AbstractWrapper<?, ?, ?> wrapper = invocation.getArgument(1);
            wrapper.getParamNameValuePairs().values().stream()
                    .filter(value -> value instanceof String s && s.startsWith("v1:"))
                    .forEach(capturedCipher::set);
            return 1;
        }).when(mapper).update(isNull(), any());

        service.updateChannel(8L, new UpdateChannelCommand(null, "brand-new-secret", "{\"a\":true}"), OPERATOR_ID);

        assertThat(piiCryptoService.decrypt((String) capturedCipher.get())).isEqualTo("brand-new-secret");

        assertBusinessError(() -> service.updateChannel(8L,
                new UpdateChannelCommand(null, null, "{not-json"), OPERATOR_ID), ErrorCode.BAD_REQUEST);
    }

    @Test
    void updateStatusPersistsTargetStatusAndAudits() {
        ChannelConfigEntity existing = entity(9L, ChannelType.PAYOUT_WECHAT, "WX", "wx-key", "v1:c", "ACTIVE");
        when(mapper.selectOne(any())).thenReturn(existing);

        ChannelConfigView view = service.updateStatus(9L, ChannelStatus.INACTIVE, OPERATOR_ID);

        assertThat(view.status()).isEqualTo(ChannelStatus.INACTIVE);
        captureSet(wrapper -> {
            assertThat(wrapper.getSqlSet()).contains("status");
            assertThat(wrapper.getParamNameValuePairs()).containsValue("INACTIVE");
        });
        assertThat(auditAppender.list).hasSize(1);
        assertThat(auditAppender.list.get(0).getFormattedMessage())
                .contains("\"action\":\"CHANNEL_STATUS_UPDATE\"").contains("status=INACTIVE");
        assertBusinessError(() -> service.updateStatus(9L, null, OPERATOR_ID), ErrorCode.BAD_REQUEST);
    }

    @Test
    void rotateSecretOverwritesCipherImmediatelyAndReturnsOneTimeSecret() {
        String oldSecret = "old-secret-value";
        String oldCipher = piiCryptoService.encrypt(oldSecret);
        ChannelConfigEntity existing = entity(7L, ChannelType.MALL_WEBHOOK, "MALL_A", "ak_original", oldCipher, "ACTIVE");
        when(mapper.selectOne(any())).thenReturn(existing);

        ChannelSecretCreatedView result = service.rotateSecret(7L, OPERATOR_ID);

        assertThat(result.plainSecret()).matches("^[0-9a-f]{64}$").isNotEqualTo(oldSecret);
        assertThat(result.channel().secretConfigured()).isTrue();
        captureSet(wrapper -> {
            assertThat(wrapper.getSqlSet()).contains("secret_encrypted");
            Object newCipher = wrapper.getParamNameValuePairs().values().stream()
                    .filter(value -> value instanceof String s && s.startsWith("v1:"))
                    .findFirst().orElseThrow();
            assertThat(newCipher).isNotEqualTo(oldCipher);
            assertThat(piiCryptoService.decrypt((String) newCipher)).isEqualTo(result.plainSecret());
        });
        assertThat(auditAppender.list).hasSize(1);
        assertThat(auditAppender.list.get(0).getFormattedMessage())
                .contains("\"action\":\"CHANNEL_SECRET_ROTATE\"")
                .doesNotContain(result.plainSecret())
                .doesNotContain(oldSecret);
    }

    @Test
    void rotateSecretRejectsPayoutChannels() {
        when(mapper.selectOne(any())).thenReturn(
                entity(8L, ChannelType.PAYOUT_WECHAT, "WX", "wx-key", "v1:c", "ACTIVE"));

        assertBusinessError(() -> service.rotateSecret(8L, OPERATOR_ID), ErrorCode.UNPROCESSABLE_ENTITY);
        verify(mapper, never()).update(any(), any());
        assertThat(auditAppender.list).isEmpty();
    }

    @Test
    void deleteChannelSoftDeletesWithDeleteTokenAndInactiveStatus() {
        ChannelConfigEntity existing = entity(7L, ChannelType.MALL_WEBHOOK, "MALL_A", "ak", "v1:c", "ACTIVE");
        when(mapper.selectOne(any())).thenReturn(existing);

        service.deleteChannel(7L, OPERATOR_ID);

        captureSet(wrapper -> {
            assertThat(wrapper.getSqlSet()).contains("deleted_at").contains("delete_token").contains("status");
            assertThat(wrapper.getSqlSegment()).contains("tenant_id").contains("delete_token");
            Map<String, Object> params = wrapper.getParamNameValuePairs();
            assertThat(params).containsValue(7L).containsValue("INACTIVE");
            assertThat(params.values()).anySatisfy(value -> assertThat(value).isInstanceOf(LocalDateTime.class));
        });
        assertThat(auditAppender.list).hasSize(1);
        assertThat(auditAppender.list.get(0).getFormattedMessage()).contains("\"action\":\"CHANNEL_DELETE\"");
    }

    @Test
    void findActiveMallWebhookByAppKeyRunsInsideIgnoreTenantScope() {
        ChannelConfigEntity found = entity(7L, ChannelType.MALL_WEBHOOK, "MALL_A", "ak_lookup", "v1:c", "ACTIVE");
        AtomicReference<Boolean> ignoredDuringQuery = new AtomicReference<>();
        when(mapper.selectOne(any())).thenAnswer(invocation -> {
            ignoredDuringQuery.set(TenantContext.isIgnoreTenant());
            return found;
        });

        assertThat(service.findActiveMallWebhookByAppKey("ak_lookup")).contains(found);
        assertThat(ignoredDuringQuery.get()).isTrue();
        assertThat(TenantContext.isIgnoreTenant()).isFalse();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<LambdaQueryWrapper<ChannelConfigEntity>> captor = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(mapper).selectOne(captor.capture());
        String sql = captor.getValue().getSqlSegment();
        assertThat(sql).contains("channel_type").contains("app_key").contains("delete_token")
                .contains("status").doesNotContain("tenant_id");
        assertThat(captor.getValue().getParamNameValuePairs())
                .containsValues("MALL_WEBHOOK", "ak_lookup", 0L, "ACTIVE");
    }

    @Test
    void findActiveMallWebhookByAppKeyReturnsEmptyForBlankAppKey() {
        assertThat(service.findActiveMallWebhookByAppKey(null)).isEmpty();
        assertThat(service.findActiveMallWebhookByAppKey(" ")).isEmpty();
        verify(mapper, never()).selectOne(any());
    }

    private void captureSet(java.util.function.Consumer<LambdaUpdateWrapper<ChannelConfigEntity>> assertions) {
        @SuppressWarnings("unchecked")
        ArgumentCaptor<LambdaUpdateWrapper<ChannelConfigEntity>> captor = ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(mapper).update(isNull(), captor.capture());
        assertions.accept(captor.getValue());
    }

    private static ChannelConfigEntity entity(long id, ChannelType type, String code, String appKey,
                                              String secretEncrypted, String status) {
        ChannelConfigEntity entity = new ChannelConfigEntity();
        entity.setId(id);
        entity.setTenantId(TENANT_ID);
        entity.setChannelType(type.name());
        entity.setChannelCode(code);
        entity.setAppKey(appKey);
        entity.setSecretEncrypted(secretEncrypted);
        entity.setExtraConfigJson("{\"k\":1}");
        entity.setStatus(status);
        entity.setDeleteToken(0L);
        entity.setCreatedAt(LocalDateTime.of(2026, 12, 28, 10, 0));
        entity.setUpdatedAt(LocalDateTime.of(2026, 12, 28, 10, 0));
        return entity;
    }

    private static void assertBusinessError(Runnable action, ErrorCode expected) {
        assertThatThrownBy(action::run)
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(expected);
    }
}
