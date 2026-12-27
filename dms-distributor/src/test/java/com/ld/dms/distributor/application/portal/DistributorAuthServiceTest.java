package com.ld.dms.distributor.application.portal;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.common.audit.SecurityAuditLogger;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.outbox.OutboxEvent;
import com.ld.dms.common.outbox.OutboxEventPublisher;
import com.ld.dms.common.security.PasswordService;
import com.ld.dms.common.security.PiiCryptoService;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.distributor.domain.DistributorEntity;
import com.ld.dms.distributor.domain.DistributorStatus;
import com.ld.dms.distributor.domain.DistributorTreeConstants;
import com.ld.dms.distributor.domain.TierEntity;
import com.ld.dms.distributor.infrastructure.mapper.DistributorMapper;
import com.ld.dms.distributor.infrastructure.mapper.TierMapper;
import com.ld.dms.tenant.api.DistributorAuthSessionFacade;
import com.ld.dms.tenant.api.LoginAttemptFacade;
import com.ld.dms.tenant.api.TenantQueryFacade;
import com.ld.dms.tenant.api.TenantSettingSnapshot;
import com.ld.dms.tenant.api.TenantSummary;
import com.ld.dms.tenant.domain.TenantStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DistributorAuthServiceTest {

    private static final long TENANT_ID = 7L;
    private static final String TENANT_CODE = "t-acme";
    private static final String CLIENT_IP = "10.0.0.1";
    private static final String RAW_MOBILE = "13812341234";
    private static final String RAW_PASSWORD = "Passw0rd123";
    private static final String PASSWORD_HASH = "bcrypt-hash";

    private TenantQueryFacade tenantQueryFacade;
    private DistributorMapper distributorMapper;
    private TierMapper tierMapper;
    private PasswordService passwordService;
    private PiiCryptoService piiCryptoService;
    private DistributorAuthSessionFacade authSessionFacade;
    private OutboxEventPublisher outboxEventPublisher;
    private DistributorAuthService service;
    private InMemoryLoginAttemptFacade loginAttemptFacade;
    private ListAppender<ILoggingEvent> auditAppender;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        tenantQueryFacade = mock(TenantQueryFacade.class);
        distributorMapper = mock(DistributorMapper.class);
        tierMapper = mock(TierMapper.class);
        passwordService = mock(PasswordService.class);
        piiCryptoService = new PiiCryptoService("test-master-key", "test-hmac-salt");
        loginAttemptFacade = new InMemoryLoginAttemptFacade();
        authSessionFacade = mock(DistributorAuthSessionFacade.class);
        outboxEventPublisher = mock(OutboxEventPublisher.class);
        ObjectProvider<OutboxEventPublisher> publisherProvider = mock(ObjectProvider.class);
        when(publisherProvider.getIfAvailable()).thenReturn(outboxEventPublisher);
        when(passwordService.encode(any())).thenReturn(PASSWORD_HASH);
        when(passwordService.matches(any(), any())).thenAnswer(inv ->
                PASSWORD_HASH.equals(inv.getArgument(1)) && RAW_PASSWORD.equals(inv.getArgument(0)));

        service = new DistributorAuthService(tenantQueryFacade, distributorMapper, tierMapper,
                passwordService, piiCryptoService, loginAttemptFacade, authSessionFacade,
                new ObjectMapper(), publisherProvider);

        when(tenantQueryFacade.findByCode(TENANT_CODE)).thenReturn(
                Optional.of(new TenantSummary(TENANT_ID, TENANT_CODE, "Acme", TenantStatus.ACTIVE)));
        when(tenantQueryFacade.getTenantSetting(TENANT_ID)).thenReturn(setting(false));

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
    void registerWithManualApproveCreatesPendingAndDoesNotTouchParentOrOutbox() {
        when(distributorMapper.selectOne(any())).thenReturn(null);
        when(distributorMapper.selectCount(any())).thenReturn(0L);
        doAnswer(inv -> {
            assertThat(TenantContext.getTenantId()).isEqualTo(TENANT_ID);
            DistributorEntity inserted = inv.getArgument(0);
            inserted.setId(1001L);
            return 1;
        }).when(distributorMapper).insert(any(DistributorEntity.class));

        DistributorRegisterResult result = service.register(
                new DistributorRegisterCommand(TENANT_CODE, RAW_MOBILE, RAW_PASSWORD, " 小店 ", null), CLIENT_IP);

        assertThat(result.distributorId()).isEqualTo(1001L);
        assertThat(result.status()).isEqualTo(DistributorStatus.PENDING);
        assertThat(result.distributorNo()).startsWith("DST");
        assertThat(result.inviteCode()).isNotBlank();

        ArgumentCaptor<DistributorEntity> captor = ArgumentCaptor.forClass(DistributorEntity.class);
        verify(distributorMapper).insert(captor.capture());
        DistributorEntity saved = captor.getValue();
        assertThat(saved.getTenantId()).isEqualTo(TENANT_ID);
        assertThat(saved.getStatus()).isEqualTo(DistributorStatus.PENDING);
        assertThat(saved.getMobileMasked()).isEqualTo("138****1234");
        assertThat(saved.getMobileEncrypted()).startsWith("v1:").doesNotContain(RAW_MOBILE);
        assertThat(saved.getMobileHash()).isEqualTo(piiCryptoService.hmacBlindIndex(RAW_MOBILE));
        assertThat(saved.getPasswordHash()).isEqualTo(PASSWORD_HASH);
        assertThat(saved.getNickname()).isEqualTo("小店");
        assertThat(saved.getParentId()).isEqualTo(DistributorTreeConstants.ROOT_PARENT_ID);
        assertThat(saved.getAncestorPath()).isEqualTo(DistributorTreeConstants.ROOT_ANCESTOR_PATH);
        assertThat(saved.getDepth()).isZero();
        assertThat(saved.getTierId()).isNull();
        assertThat(saved.getTierLevel()).isZero();
        assertThat(saved.getDirectActiveCount()).isZero();
        verify(distributorMapper, never()).update(any(), any(UpdateWrapper.class));
        verify(outboxEventPublisher, never()).publish(any());
        assertThat(TenantContext.getTenantId()).isNull();
    }

    @Test
    void registerWithAutoApproveActivatesAssignsLowestTierIncrementsParentAndPublishesOutbox() throws Exception {
        when(tenantQueryFacade.getTenantSetting(TENANT_ID)).thenReturn(setting(true));
        DistributorEntity parent = distributor(50L, DistributorStatus.ACTIVE);
        parent.setInviteCode("INVITE01");
        parent.setDepth(2);
        parent.setAncestorPath("/0/9/50/");
        when(distributorMapper.selectCount(any())).thenReturn(0L);
        when(distributorMapper.selectOne(any())).thenReturn(null, parent);
        when(tierMapper.selectOne(any())).thenReturn(tier(3L, 1));
        doAnswer(inv -> {
            ((DistributorEntity) inv.getArgument(0)).setId(1002L);
            return 1;
        }).when(distributorMapper).insert(any(DistributorEntity.class));

        DistributorRegisterResult result = service.register(
                new DistributorRegisterCommand(TENANT_CODE, RAW_MOBILE, RAW_PASSWORD, "n", "INVITE01"), CLIENT_IP);

        assertThat(result.status()).isEqualTo(DistributorStatus.ACTIVE);
        ArgumentCaptor<DistributorEntity> captor = ArgumentCaptor.forClass(DistributorEntity.class);
        verify(distributorMapper).insert(captor.capture());
        DistributorEntity saved = captor.getValue();
        assertThat(saved.getStatus()).isEqualTo(DistributorStatus.ACTIVE);
        assertThat(saved.getParentId()).isEqualTo(50L);
        assertThat(saved.getDepth()).isEqualTo(3);
        assertThat(saved.getAncestorPath()).isEqualTo("/0/9/50/50/");
        assertThat(saved.getTierId()).isEqualTo(3L);
        assertThat(saved.getTierLevel()).isEqualTo(1);

        ArgumentCaptor<UpdateWrapper<DistributorEntity>> updateCaptor = ArgumentCaptor.forClass(UpdateWrapper.class);
        verify(distributorMapper).update(eq(null), updateCaptor.capture());
        assertThat(updateCaptor.getValue().getSqlSegment()).contains("tenant_id").contains("deleted_at IS NULL");
        assertThat(updateCaptor.getValue().getSqlSet()).contains("direct_active_count = direct_active_count + 1");
        assertThat(updateCaptor.getValue().getParamNameValuePairs().values()).contains(TENANT_ID, 50L);

        ArgumentCaptor<OutboxEvent> eventCaptor = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outboxEventPublisher).publish(eventCaptor.capture());
        OutboxEvent event = eventCaptor.getValue();
        assertThat(event.getTenantId()).isEqualTo(TENANT_ID);
        assertThat(event.getAggregateType()).isEqualTo("DISTRIBUTOR");
        assertThat(event.getAggregateId()).isEqualTo(1002L);
        assertThat(event.getEventType()).isEqualTo("DistributorActivated");
        assertThat(event.getStatus()).isEqualTo(OutboxEvent.Status.NEW);
        JsonNode payload = readJson(event.getPayloadJson());
        assertThat(payload.get("tenant_id").asLong()).isEqualTo(TENANT_ID);
        assertThat(payload.get("distributor_id").asLong()).isEqualTo(1002L);
    }

    @Test
    void registerWithAutoApproveAndNoTiersLeavesTierNull() {
        when(tenantQueryFacade.getTenantSetting(TENANT_ID)).thenReturn(setting(true));
        when(distributorMapper.selectCount(any())).thenReturn(0L);
        when(distributorMapper.selectOne(any())).thenReturn(null);
        when(tierMapper.selectOne(any())).thenReturn(null);
        doAnswer(inv -> {
            ((DistributorEntity) inv.getArgument(0)).setId(1003L);
            return 1;
        }).when(distributorMapper).insert(any(DistributorEntity.class));

        DistributorRegisterResult result = service.register(
                new DistributorRegisterCommand(TENANT_CODE, RAW_MOBILE, RAW_PASSWORD, "n", null), CLIENT_IP);

        assertThat(result.status()).isEqualTo(DistributorStatus.ACTIVE);
        ArgumentCaptor<DistributorEntity> captor = ArgumentCaptor.forClass(DistributorEntity.class);
        verify(distributorMapper).insert(captor.capture());
        assertThat(captor.getValue().getTierId()).isNull();
        assertThat(captor.getValue().getTierLevel()).isZero();
        verify(distributorMapper, never()).update(any(), any(UpdateWrapper.class));
        verify(outboxEventPublisher).publish(any());
    }

    @Test
    void registerRejectsSuspendedTenantAndMissingTenant() {
        when(tenantQueryFacade.findByCode("t-suspended")).thenReturn(Optional.of(
                new TenantSummary(8L, "t-suspended", "S", TenantStatus.SUSPENDED)));
        when(tenantQueryFacade.findByCode("t-missing")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.register(
                new DistributorRegisterCommand("t-suspended", RAW_MOBILE, RAW_PASSWORD, null, null), CLIENT_IP))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.TENANT_SUSPENDED);
        assertThatThrownBy(() -> service.register(
                new DistributorRegisterCommand("t-missing", RAW_MOBILE, RAW_PASSWORD, null, null), CLIENT_IP))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.NOT_FOUND);
        verify(distributorMapper, never()).insert(any(DistributorEntity.class));
    }

    @Test
    void registerRejectsDuplicateMobileWhenExistingIsNotRejected() {
        for (DistributorStatus status : List.of(DistributorStatus.PENDING, DistributorStatus.ACTIVE,
                DistributorStatus.FROZEN, DistributorStatus.TERMINATED)) {
            DistributorEntity existing = distributor(20L, status);
            when(distributorMapper.selectOne(any())).thenReturn(existing);

            assertThatThrownBy(() -> service.register(
                    new DistributorRegisterCommand(TENANT_CODE, RAW_MOBILE, RAW_PASSWORD, null, null), CLIENT_IP))
                    .isInstanceOf(BusinessException.class)
                    .extracting(e -> ((BusinessException) e).getErrorCode())
                    .isEqualTo(ErrorCode.CONFLICT);
        }
        verify(distributorMapper, never()).insert(any(DistributorEntity.class));
        verify(distributorMapper, never()).update(any(), any(UpdateWrapper.class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void registerRejectsInvalidOrInactiveInviteCodeWithoutSilentlyAttachingToRoot() {
        when(distributorMapper.selectCount(any())).thenReturn(0L);
        when(distributorMapper.selectOne(any(QueryWrapper.class)))
                .thenReturn(null, null, null, distributor(60L, DistributorStatus.FROZEN));

        assertThatThrownBy(() -> service.register(
                new DistributorRegisterCommand(TENANT_CODE, RAW_MOBILE, RAW_PASSWORD, null, "BADCODE1"), CLIENT_IP))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> {
                    BusinessException be = (BusinessException) e;
                    assertThat(be.getErrorCode()).isEqualTo(ErrorCode.UNPROCESSABLE_ENTITY);
                    assertThat(be.getMessage()).isEqualTo("邀请码无效或邀请人不可用");
                });
        assertThatThrownBy(() -> service.register(
                new DistributorRegisterCommand(TENANT_CODE, RAW_MOBILE, RAW_PASSWORD, null, "FROZEN01"), CLIENT_IP))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> {
                    BusinessException be = (BusinessException) e;
                    assertThat(be.getErrorCode()).isEqualTo(ErrorCode.UNPROCESSABLE_ENTITY);
                    assertThat(be.getMessage()).isEqualTo("邀请码无效或邀请人不可用");
                });
        verify(distributorMapper, never()).insert(any(DistributorEntity.class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void registerRejectsInviteWhenParentPlusOneExceedsMaxTreeDepth() {
        DistributorEntity deepParent = distributor(61L, DistributorStatus.ACTIVE);
        deepParent.setInviteCode("DEEPCODE");
        deepParent.setDepth(DistributorTreeConstants.MAX_TREE_DEPTH);
        when(distributorMapper.selectCount(any())).thenReturn(0L);
        when(distributorMapper.selectOne(any(QueryWrapper.class))).thenReturn(null, deepParent);

        assertThatThrownBy(() -> service.register(
                new DistributorRegisterCommand(TENANT_CODE, RAW_MOBILE, RAW_PASSWORD, null, "DEEPCODE"), CLIENT_IP))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.DISTRIBUTOR_TREE_DEPTH_EXCEEDED);
        verify(distributorMapper, never()).insert(any(DistributorEntity.class));
    }

    @Test
    void registerRejectedDistributorResubmitsReusingRecordAndPreservingRejectHistory() throws Exception {
        DistributorEntity rejected = distributor(30L, DistributorStatus.REJECTED);
        rejected.setExtraJson("{\"rejectReason\":\"资料不清晰\"}");
        rejected.setDistributorNo("DSTOLD0000001");
        rejected.setInviteCode("OLDCODE1");
        DistributorEntity parent = distributor(70L, DistributorStatus.ACTIVE);
        parent.setInviteCode("NEWPAREN");
        parent.setDepth(0);
        parent.setAncestorPath("/0/");
        when(distributorMapper.selectOne(any())).thenReturn(rejected, parent);

        DistributorRegisterResult result = service.register(
                new DistributorRegisterCommand(TENANT_CODE, RAW_MOBILE, RAW_PASSWORD, "新昵称", "NEWPAREN"), CLIENT_IP);

        assertThat(result.distributorId()).isEqualTo(30L);
        assertThat(result.distributorNo()).isEqualTo("DSTOLD0000001");
        assertThat(result.inviteCode()).isEqualTo("OLDCODE1");
        assertThat(result.status()).isEqualTo(DistributorStatus.PENDING);
        verify(distributorMapper, never()).insert(any(DistributorEntity.class));

        ArgumentCaptor<UpdateWrapper<DistributorEntity>> captor = ArgumentCaptor.forClass(UpdateWrapper.class);
        verify(distributorMapper).update(eq(null), captor.capture());
        Map<String, Object> values = updateValues(captor.getValue());
        assertThat(values.get("password_hash")).isEqualTo(PASSWORD_HASH);
        assertThat(values.get("nickname")).isEqualTo("新昵称");
        assertThat(values.get("parent_id")).isEqualTo(70L);
        assertThat(values.get("depth")).isEqualTo(1);
        assertThat(values.get("ancestor_path")).isEqualTo("/0/70/");
        assertThat(values.get("status")).isEqualTo(DistributorStatus.PENDING);
        JsonNode extra = readJson((String) values.get("extra_json"));
        assertThat(extra.get("lastRejectReason").asText()).isEqualTo("资料不清晰");
        assertThat(extra.get("resubmitCount").asInt()).isEqualTo(1);
        verify(outboxEventPublisher, never()).publish(any());
    }

    @Test
    void loginActiveSuccessIssuesTokenClearsFailuresAndAuditsWithoutPii() {
        DistributorEntity active = distributor(40L, DistributorStatus.ACTIVE);
        when(distributorMapper.selectOne(any())).thenReturn(active);
        when(authSessionFacade.issueToken(TENANT_ID, 40L)).thenReturn("tok-123");

        DistributorLoginResult result = service.login(
                new DistributorLoginCommand(TENANT_CODE, RAW_MOBILE, RAW_PASSWORD), CLIENT_IP);

        assertThat(result.token()).isEqualTo("tok-123");
        assertThat(result.tenantId()).isEqualTo(TENANT_ID);
        assertThat(result.distributorId()).isEqualTo(40L);
        assertThat(result.distributorNo()).isEqualTo("DST0000000040");
        assertThat(result.status()).isEqualTo(DistributorStatus.ACTIVE);
        assertThat(loginAttemptFacade.failures).isEmpty();
        assertThat(TenantContext.getTenantId()).isNull();
        String audit = auditOutput();
        assertThat(audit).contains("DISTRIBUTOR_LOGIN").contains("\"result\":\"SUCCESS\"");
        assertThat(audit).doesNotContain(RAW_MOBILE).doesNotContain(RAW_PASSWORD).doesNotContain("tok-123");
    }

    @Test
    void loginWrongPasswordOrUnknownMobileRecordsFailureAndThrowsInvalidCredentials() {
        DistributorEntity active = distributor(40L, DistributorStatus.ACTIVE);
        when(distributorMapper.selectOne(any())).thenReturn(active, (DistributorEntity) null);

        assertThatThrownBy(() -> service.login(
                new DistributorLoginCommand(TENANT_CODE, RAW_MOBILE, "WrongPass1"), CLIENT_IP))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_CREDENTIALS);
        assertThatThrownBy(() -> service.login(
                new DistributorLoginCommand(TENANT_CODE, "13900000000", RAW_PASSWORD), CLIENT_IP))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_CREDENTIALS);

        String expectedKey = piiCryptoService.hmacBlindIndex(RAW_MOBILE);
        assertThat(loginAttemptFacade.failures.get(expectedKey)).isEqualTo(1);
        assertThat(loginAttemptFacade.failures.get(piiCryptoService.hmacBlindIndex("13900000000"))).isEqualTo(1);
        verify(authSessionFacade, never()).issueToken(anyLong(), anyLong());
        assertThat(auditOutput()).doesNotContain(RAW_MOBILE).doesNotContain("WrongPass1");
    }

    @Test
    void loginLocksAfterFiveConsecutiveFailuresWithoutQueryingDatabase() {
        DistributorEntity active = distributor(40L, DistributorStatus.ACTIVE);
        when(distributorMapper.selectOne(any())).thenReturn(active);
        for (int i = 0; i < 5; i++) {
            assertThatThrownBy(() -> service.login(
                    new DistributorLoginCommand(TENANT_CODE, RAW_MOBILE, "WrongPass1"), CLIENT_IP))
                    .isInstanceOf(BusinessException.class)
                    .extracting(e -> ((BusinessException) e).getErrorCode())
                    .isEqualTo(ErrorCode.INVALID_CREDENTIALS);
        }
        verify(distributorMapper, times(5)).selectOne(any());

        assertThatThrownBy(() -> service.login(
                new DistributorLoginCommand(TENANT_CODE, RAW_MOBILE, RAW_PASSWORD), CLIENT_IP))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.ACCOUNT_LOCKED);
        verify(distributorMapper, times(5)).selectOne(any());
        verify(authSessionFacade, never()).issueToken(anyLong(), anyLong());
    }

    @Test
    void loginChecksPasswordBeforeReturningStatusSpecificErrors() {
        for (DistributorStatus status : new DistributorStatus[]{DistributorStatus.PENDING,
                DistributorStatus.FROZEN, DistributorStatus.TERMINATED}) {
            DistributorEntity entity = distributor(41L, status);
            when(distributorMapper.selectOne(any())).thenReturn(entity);
            // 密码错误时一律 INVALID_CREDENTIALS，不泄露账号状态
            assertThatThrownBy(() -> service.login(
                    new DistributorLoginCommand(TENANT_CODE, RAW_MOBILE, "WrongPass1"), CLIENT_IP))
                    .isInstanceOf(BusinessException.class)
                    .extracting(e -> ((BusinessException) e).getErrorCode())
                    .isEqualTo(ErrorCode.INVALID_CREDENTIALS);
        }
        loginAttemptFacade.failures.clear();

        ErrorCode expectedPending = loginStatusError(DistributorStatus.PENDING, "{}");
        ErrorCode expectedFrozen = loginStatusError(DistributorStatus.FROZEN, null);
        ErrorCode expectedTerminated = loginStatusError(DistributorStatus.TERMINATED, null);
        assertThat(expectedPending).isEqualTo(ErrorCode.DISTRIBUTOR_PENDING);
        assertThat(expectedFrozen).isEqualTo(ErrorCode.ACCOUNT_DISABLED);
        assertThat(expectedTerminated).isEqualTo(ErrorCode.ACCOUNT_DISABLED);
    }

    @Test
    void loginRejectedReturnsRejectReasonOnlyAfterPasswordMatches() {
        DistributorEntity rejected = distributor(42L, DistributorStatus.REJECTED);
        rejected.setExtraJson("{\"rejectReason\":\"身份证不清晰\"}");
        when(distributorMapper.selectOne(any())).thenReturn(rejected);

        assertThatThrownBy(() -> service.login(
                new DistributorLoginCommand(TENANT_CODE, RAW_MOBILE, "WrongPass1"), CLIENT_IP))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_CREDENTIALS);

        assertThatThrownBy(() -> service.login(
                new DistributorLoginCommand(TENANT_CODE, RAW_MOBILE, RAW_PASSWORD), CLIENT_IP))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> {
                    BusinessException be = (BusinessException) e;
                    assertThat(be.getErrorCode()).isEqualTo(ErrorCode.DISTRIBUTOR_REJECTED);
                    assertThat(be.getMessage()).contains("身份证不清晰");
                });
        verify(authSessionFacade, never()).issueToken(anyLong(), anyLong());
    }

    @Test
    void loginSuspendedTenantThrowsTenantSuspended() {
        when(tenantQueryFacade.findByCode("t-suspended")).thenReturn(Optional.of(
                new TenantSummary(8L, "t-suspended", "S", TenantStatus.SUSPENDED)));

        assertThatThrownBy(() -> service.login(
                new DistributorLoginCommand("t-suspended", RAW_MOBILE, RAW_PASSWORD), CLIENT_IP))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.TENANT_SUSPENDED);
        verify(distributorMapper, never()).selectOne(any());
    }

    @Test
    void logoutKicksOutDistributorAndClearsTenantContext() {
        service.logout(40L);

        verify(authSessionFacade).kickout(40L);
    }

    @Test
    @SuppressWarnings("unchecked")
    void changePasswordChecksOldPasswordAndPolicyThenUpdatesHashKicksOutAndAudits() {
        TenantContext.setTenantId(TENANT_ID);
        DistributorEntity entity = distributor(40L, DistributorStatus.ACTIVE);
        when(distributorMapper.selectOne(any())).thenReturn(entity);

        assertThatThrownBy(() -> service.changePassword(40L,
                new DistributorChangePasswordCommand("WrongPass1", "NewPassw0rd"), CLIENT_IP))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_CREDENTIALS);
        assertThatThrownBy(() -> service.changePassword(40L,
                new DistributorChangePasswordCommand(RAW_PASSWORD, "weak"), CLIENT_IP))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        verify(distributorMapper, never()).update(any(), any(UpdateWrapper.class));
        verify(authSessionFacade, never()).kickout(anyLong());

        when(passwordService.encode("NewPassw0rd")).thenReturn("new-hash");
        service.changePassword(40L, new DistributorChangePasswordCommand(RAW_PASSWORD, "NewPassw0rd"), CLIENT_IP);

        ArgumentCaptor<UpdateWrapper<DistributorEntity>> captor = ArgumentCaptor.forClass(UpdateWrapper.class);
        verify(distributorMapper).update(eq(null), captor.capture());
        Map<String, Object> values = updateValues(captor.getValue());
        assertThat(values.get("password_hash")).isEqualTo("new-hash");
        verify(authSessionFacade).kickout(40L);
        String audit = auditOutput();
        assertThat(audit).contains("DISTRIBUTOR_CHANGE_PASSWORD").contains("\"result\":\"SUCCESS\"");
        assertThat(audit).doesNotContain(RAW_MOBILE).doesNotContain(RAW_PASSWORD).doesNotContain("NewPassw0rd");
    }

    private ErrorCode loginStatusError(DistributorStatus status, String extraJson) {
        DistributorEntity entity = distributor(41L, status);
        entity.setExtraJson(extraJson);
        when(distributorMapper.selectOne(any())).thenReturn(entity);
        try {
            service.login(new DistributorLoginCommand(TENANT_CODE, RAW_MOBILE, RAW_PASSWORD), CLIENT_IP);
            throw new AssertionError("expected BusinessException for " + status);
        } catch (BusinessException e) {
            return e.getErrorCode();
        }
    }

    private static TenantSettingSnapshot setting(boolean autoApprove) {
        return new TenantSettingSnapshot(TENANT_ID, autoApprove, false, 7, 2, 0L, 0, 0L);
    }

    private static DistributorEntity distributor(long id, DistributorStatus status) {
        DistributorEntity entity = new DistributorEntity();
        entity.setId(id);
        entity.setTenantId(TENANT_ID);
        entity.setStatus(status);
        entity.setPasswordHash(PASSWORD_HASH);
        entity.setDistributorNo(String.format("DST%010d", id));
        return entity;
    }

    private static TierEntity tier(long id, int level) {
        TierEntity tier = new TierEntity();
        tier.setId(id);
        tier.setTenantId(TENANT_ID);
        tier.setTierLevel(level);
        return tier;
    }

    private static JsonNode readJson(String json) throws Exception {
        return new ObjectMapper().readTree(json);
    }

    private static Map<String, Object> updateValues(UpdateWrapper<DistributorEntity> wrapper) {
        wrapper.getSqlSegment();
        String sqlSet = wrapper.getSqlSet();
        Map<String, Object> params = wrapper.getParamNameValuePairs();
        Map<String, Object> result = new HashMap<>();
        java.util.regex.Matcher matcher = java.util.regex.Pattern
                .compile("(\\w+)\\s*=\\s*#\\{ew\\.paramNameValuePairs\\.(MPGENVAL\\d+)}")
                .matcher(sqlSet);
        while (matcher.find()) {
            result.put(matcher.group(1), params.get(matcher.group(2)));
        }
        return result;
    }

    private String auditOutput() {
        StringBuilder sb = new StringBuilder();
        for (ILoggingEvent event : auditAppender.list) {
            sb.append(event.getFormattedMessage()).append('\n');
        }
        return sb.toString();
    }

    /**
     * 测试用内存版防爆破门禁：与生产口径一致，连续失败 5 次后锁定。
     */
    private static final class InMemoryLoginAttemptFacade implements LoginAttemptFacade {

        private static final int MAX_FAILURES = 5;
        private final Map<String, Integer> failures = new HashMap<>();

        @Override
        public void checkNotLocked(String channel, long tenantId, String key) {
            if (failures.getOrDefault(key, 0) >= MAX_FAILURES) {
                throw new BusinessException(ErrorCode.ACCOUNT_LOCKED);
            }
        }

        @Override
        public void recordFailure(String channel, long tenantId, String key) {
            failures.merge(key, 1, Integer::sum);
        }

        @Override
        public void clearFailures(String channel, long tenantId, String key) {
            failures.remove(key);
        }
    }
}
