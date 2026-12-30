package com.ld.dms.distributor.application.tenant;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.common.audit.SecurityAuditLogger;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.outbox.OutboxEvent;
import com.ld.dms.common.outbox.OutboxEventPublisher;
import com.ld.dms.common.page.PageQuery;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.security.PasswordService;
import com.ld.dms.common.security.PiiCryptoService;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.distributor.domain.DistributorEntity;
import com.ld.dms.distributor.domain.DistributorStatus;
import com.ld.dms.distributor.domain.ReparentLogEntity;
import com.ld.dms.distributor.domain.TierChangeLogEntity;
import com.ld.dms.distributor.domain.TierChangeType;
import com.ld.dms.distributor.domain.TierEntity;
import com.ld.dms.distributor.infrastructure.mapper.DistributorMapper;
import com.ld.dms.distributor.infrastructure.mapper.ReparentLogMapper;
import com.ld.dms.distributor.infrastructure.mapper.TierChangeLogMapper;
import com.ld.dms.distributor.infrastructure.mapper.TierMapper;
import com.ld.dms.tenant.api.DistributorAuthSessionFacade;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import org.slf4j.LoggerFactory;

import java.util.List;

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

class TenantDistributorServiceTest {

    private static final long TENANT_ID = 7L;
    private static final long OPERATOR_ID = 1L;
    private static final String CLIENT_IP = "10.0.0.1";
    private static final String RAW_MOBILE = "13812341234";
    private static final String RAW_PASSWORD = "Passw0rd1";

    private DistributorMapper distributorMapper;
    private TierMapper tierMapper;
    private TierChangeLogMapper tierChangeLogMapper;
    private ReparentLogMapper reparentLogMapper;
    private PasswordService passwordService;
    private PiiCryptoService piiCryptoService;
    private DistributorAuthSessionFacade authSessionFacade;
    private OutboxEventPublisher outboxEventPublisher;
    private TenantDistributorService service;
    private ListAppender<ILoggingEvent> auditAppender;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        distributorMapper = mock(DistributorMapper.class);
        tierMapper = mock(TierMapper.class);
        tierChangeLogMapper = mock(TierChangeLogMapper.class);
        reparentLogMapper = mock(ReparentLogMapper.class);
        passwordService = mock(PasswordService.class);
        piiCryptoService = new PiiCryptoService("test-master-key", "test-hmac-salt");
        authSessionFacade = mock(DistributorAuthSessionFacade.class);
        outboxEventPublisher = mock(OutboxEventPublisher.class);
        ObjectProvider<OutboxEventPublisher> publisherProvider = mock(ObjectProvider.class);
        when(publisherProvider.getIfAvailable()).thenReturn(outboxEventPublisher);
        when(passwordService.encode(any())).thenReturn("bcrypt-hash");
        service = new TenantDistributorService(distributorMapper, tierMapper, tierChangeLogMapper,
                reparentLogMapper, passwordService, piiCryptoService, authSessionFacade,
                new ObjectMapper(), publisherProvider);
        TenantContext.setTenantId(TENANT_ID);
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
    @SuppressWarnings("unchecked")
    void listDistributorsQueriesByBlindIndexAndReturnsMaskedMobileOnly() {
        DistributorEntity entity = distributor(101L, DistributorStatus.ACTIVE);
        when(distributorMapper.selectCount(any(Wrapper.class))).thenReturn(1L);
        when(distributorMapper.selectList(any(Wrapper.class))).thenReturn(List.of(entity));

        DistributorPageQuery query = new DistributorPageQuery(PageQuery.of(1, 20), DistributorStatus.ACTIVE,
                5L, "DST001", "INVITE01", RAW_MOBILE, "nick");
        PageResult<DistributorSummaryView> page = service.listDistributors(query);

        assertThat(page.total()).isEqualTo(1L);
        assertThat(page.items()).hasSize(1);
        DistributorSummaryView view = page.items().get(0);
        assertThat(view.mobileMasked()).isEqualTo("138****1234");
        assertThat(view.toString()).doesNotContain(RAW_MOBILE);

        ArgumentCaptor<Wrapper<DistributorEntity>> countCaptor = ArgumentCaptor.forClass(Wrapper.class);
        verify(distributorMapper).selectCount(countCaptor.capture());
        assertThat(countCaptor.getValue().getSqlSegment())
                .contains("tenant_id").contains("deleted_at IS NULL")
                .contains("status").contains("tier_id").contains("distributor_no")
                .contains("invite_code").contains("mobile_hash").contains("nickname LIKE");
        assertThat(((QueryWrapper<DistributorEntity>) countCaptor.getValue()).getParamNameValuePairs().values())
                .contains(TENANT_ID, DistributorStatus.ACTIVE, 5L, "DST001", "INVITE01",
                        piiCryptoService.hmacBlindIndex(RAW_MOBILE), "%nick%")
                .doesNotContain(RAW_MOBILE);
        ArgumentCaptor<Wrapper<DistributorEntity>> pageCaptor = ArgumentCaptor.forClass(Wrapper.class);
        verify(distributorMapper).selectList(pageCaptor.capture());
        assertThat(pageCaptor.getValue().getSqlSegment()).contains("LIMIT 0, 20");
    }

    @Test
    @SuppressWarnings("unchecked")
    void listDistributorTreeIncludesAncestorsWhenFiltered() {
        DistributorEntity root = distributor(100L, DistributorStatus.ACTIVE);
        root.setNickname("根节点");
        DistributorEntity child = distributor(101L, DistributorStatus.ACTIVE);
        child.setParentId(100L);
        child.setAncestorPath("/0/100/");
        child.setDepth(1);
        child.setNickname("子节点");
        when(distributorMapper.selectList(any(Wrapper.class)))
                .thenReturn(List.of(child))
                .thenReturn(List.of(root));

        List<DistributorSummaryView> tree = service.listDistributorTree(new DistributorPageQuery(
                null, DistributorStatus.ACTIVE, null, null, null, null, null));

        assertThat(tree).extracting(DistributorSummaryView::id).containsExactly(100L, 101L);
        assertThat(tree).extracting(DistributorSummaryView::parentId).containsExactly(0L, 100L);
        assertThat(tree.toString()).doesNotContain(RAW_MOBILE);

        ArgumentCaptor<Wrapper<DistributorEntity>> captor = ArgumentCaptor.forClass(Wrapper.class);
        verify(distributorMapper, times(2)).selectList(captor.capture());
        assertThat(captor.getAllValues().get(0).getSqlSegment()).contains("status");
        assertThat(captor.getAllValues().get(1).getSqlSegment()).contains("id IN");
        assertThat(((QueryWrapper<DistributorEntity>) captor.getAllValues().get(1))
                .getParamNameValuePairs().values().toString()).contains(String.valueOf(TENANT_ID))
                .contains("100");
    }

    @Test
    void getDistributorReturnsMaskedMobileOnly() {
        DistributorEntity entity = distributor(101L, DistributorStatus.ACTIVE);
        when(distributorMapper.selectOne(any())).thenReturn(entity);

        DistributorDetailView view = service.getDistributor(101L);

        assertThat(view.id()).isEqualTo(101L);
        assertThat(view.mobileMasked()).isEqualTo("138****1234");
        assertThat(view.toString()).doesNotContain(RAW_MOBILE);
    }

    @Test
    void revealPlainMobileDecryptsAndAuditsWithoutPlaintext() {
        DistributorEntity entity = distributor(101L, DistributorStatus.ACTIVE);
        entity.setMobileEncrypted(piiCryptoService.encrypt(RAW_MOBILE));
        when(distributorMapper.selectOne(any())).thenReturn(entity);

        PlainMobileView view = service.revealPlainMobile(101L, OPERATOR_ID, CLIENT_IP);

        assertThat(view.mobile()).isEqualTo(RAW_MOBILE);
        assertThat(auditAppender.list).hasSize(1);
        String message = auditAppender.list.get(0).getFormattedMessage();
        assertThat(message)
                .contains("\"channel\":\"tenant\"")
                .contains("\"tenantId\":7")
                .contains("\"operatorId\":1")
                .contains("\"action\":\"DISTRIBUTOR_PII_DECRYPT\"")
                .contains("\"targetType\":\"DISTRIBUTOR\"")
                .contains("\"targetId\":\"101\"")
                .contains("\"result\":\"SUCCESS\"")
                .contains("\"clientIp\":\"10.0.0.1\"")
                .doesNotContain(RAW_MOBILE);
    }

    @Test
    void revealPlainMobileAuditsFailureAndDoesNotLeakPlaintext() {
        when(distributorMapper.selectOne(any())).thenReturn(null);

        assertBusinessError(() -> service.revealPlainMobile(404L, OPERATOR_ID, CLIENT_IP), ErrorCode.NOT_FOUND);

        assertThat(auditAppender.list).hasSize(1);
        assertThat(auditAppender.list.get(0).getFormattedMessage())
                .contains("\"action\":\"DISTRIBUTOR_PII_DECRYPT\"")
                .contains("\"result\":\"FAIL\"")
                .doesNotContain(RAW_MOBILE);
    }

    @Test
    void createDistributorRootWithAutoLowestTierAndPublishesActivatedEvent() {
        when(distributorMapper.selectCount(any(Wrapper.class))).thenReturn(0L);
        TierEntity lowestTier = tier(5L, 1);
        when(tierMapper.selectOne(any())).thenReturn(lowestTier);
        doAnswer(inv -> {
            ((DistributorEntity) inv.getArgument(0)).setId(201L);
            return 1;
        }).when(distributorMapper).insert(any(DistributorEntity.class));

        DistributorDetailView view = service.createDistributor(
                new CreateDistributorCommand(" " + RAW_MOBILE + " ", RAW_PASSWORD, "Alice", null, null),
                OPERATOR_ID, CLIENT_IP);

        assertThat(view.id()).isEqualTo(201L);
        assertThat(view.status()).isEqualTo(DistributorStatus.ACTIVE);
        assertThat(view.parentId()).isZero();
        assertThat(view.ancestorPath()).isEqualTo("/0/");
        assertThat(view.depth()).isZero();
        assertThat(view.tierId()).isEqualTo(5L);
        assertThat(view.tierLevel()).isEqualTo(1);
        assertThat(view.mobileMasked()).isEqualTo("138****1234");
        assertThat(view.toString()).doesNotContain(RAW_MOBILE);

        ArgumentCaptor<DistributorEntity> captor = ArgumentCaptor.forClass(DistributorEntity.class);
        verify(distributorMapper).insert(captor.capture());
        DistributorEntity saved = captor.getValue();
        assertThat(saved.getTenantId()).isEqualTo(TENANT_ID);
        assertThat(saved.getDistributorNo()).startsWith("DST");
        assertThat(saved.getInviteCode()).hasSize(8);
        assertThat(saved.getMobileEncrypted()).startsWith("v1:").doesNotContain(RAW_MOBILE);
        assertThat(saved.getMobileHash()).isEqualTo(piiCryptoService.hmacBlindIndex(RAW_MOBILE));
        assertThat(saved.getPasswordHash()).isEqualTo("bcrypt-hash");
        assertThat(saved.getNickname()).isEqualTo("Alice");
        assertThat(saved.getDirectActiveCount()).isZero();

        ArgumentCaptor<OutboxEvent> eventCaptor = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outboxEventPublisher).publish(eventCaptor.capture());
        OutboxEvent event = eventCaptor.getValue();
        assertThat(event.getTenantId()).isEqualTo(TENANT_ID);
        assertThat(event.getAggregateType()).isEqualTo("DISTRIBUTOR");
        assertThat(event.getAggregateId()).isEqualTo(201L);
        assertThat(event.getEventType()).isEqualTo("DistributorActivated");
        assertThat(event.getStatus()).isEqualTo(OutboxEvent.Status.NEW);
        assertThat(event.getPayloadJson()).contains("\"tenant_id\":7").contains("\"distributor_id\":201");
        verify(authSessionFacade, never()).kickout(anyLong());
        assertThat(lastAudit()).contains("\"action\":\"DISTRIBUTOR_CREATE\"").contains("\"result\":\"SUCCESS\"");
    }

    @Test
    void createDistributorUnderParentBuildsPathIncrementsParentAndValidatesTier() {
        when(distributorMapper.selectCount(any(Wrapper.class))).thenReturn(0L);
        DistributorEntity parent = distributor(300L, DistributorStatus.FROZEN);
        parent.setAncestorPath("/0/100/");
        parent.setDepth(1);
        when(distributorMapper.selectOne(any())).thenReturn(parent);
        TierEntity tier = tier(6L, 2);
        when(tierMapper.selectOne(any())).thenReturn(tier);
        doAnswer(inv -> {
            ((DistributorEntity) inv.getArgument(0)).setId(202L);
            return 1;
        }).when(distributorMapper).insert(any(DistributorEntity.class));

        DistributorDetailView view = service.createDistributor(
                new CreateDistributorCommand(RAW_MOBILE, RAW_PASSWORD, "Bob", 300L, 6L),
                OPERATOR_ID, CLIENT_IP);

        assertThat(view.parentId()).isEqualTo(300L);
        assertThat(view.ancestorPath()).isEqualTo("/0/100/300/");
        assertThat(view.depth()).isEqualTo(2);
        assertThat(view.tierId()).isEqualTo(6L);
        assertThat(view.tierLevel()).isEqualTo(2);

        ArgumentCaptor<Wrapper<DistributorEntity>> updateCaptor = ArgumentCaptor.forClass(Wrapper.class);
        verify(distributorMapper).update(eq(null), updateCaptor.capture());
        UpdateWrapper<DistributorEntity> wrapper = (UpdateWrapper<DistributorEntity>) updateCaptor.getValue();
        assertThat(wrapper.getSqlSegment()).contains("tenant_id").contains("deleted_at IS NULL");
        assertThat(wrapper.getSqlSet()).contains("direct_active_count = direct_active_count + 1");
        assertThat(wrapper.getParamNameValuePairs().values()).contains(TENANT_ID, 300L);
        verify(outboxEventPublisher).publish(any(OutboxEvent.class));
    }

    @Test
    void createDistributorRejectsDuplicateMobileInvalidPasswordAndUnavailableParent() {
        when(distributorMapper.selectCount(any(Wrapper.class))).thenReturn(1L);
        assertBusinessError(() -> service.createDistributor(
                new CreateDistributorCommand(RAW_MOBILE, RAW_PASSWORD, "Dup", null, null),
                OPERATOR_ID, CLIENT_IP), ErrorCode.CONFLICT);

        when(distributorMapper.selectCount(any(Wrapper.class))).thenReturn(0L);
        assertBusinessError(() -> service.createDistributor(
                new CreateDistributorCommand(RAW_MOBILE, "short", "Weak", null, null),
                OPERATOR_ID, CLIENT_IP), ErrorCode.BAD_REQUEST);

        DistributorEntity pendingParent = distributor(300L, DistributorStatus.PENDING);
        when(distributorMapper.selectOne(any())).thenReturn(pendingParent);
        assertBusinessError(() -> service.createDistributor(
                new CreateDistributorCommand(RAW_MOBILE, RAW_PASSWORD, "Child", 300L, null),
                OPERATOR_ID, CLIENT_IP), ErrorCode.CONFLICT);

        DistributorEntity deepParent = distributor(301L, DistributorStatus.ACTIVE);
        deepParent.setDepth(40);
        deepParent.setAncestorPath("/0/");
        when(distributorMapper.selectOne(any())).thenReturn(deepParent);
        assertBusinessError(() -> service.createDistributor(
                new CreateDistributorCommand(RAW_MOBILE, RAW_PASSWORD, "Deep", 301L, null),
                OPERATOR_ID, CLIENT_IP), ErrorCode.DISTRIBUTOR_TREE_DEPTH_EXCEEDED);

        verify(distributorMapper, never()).insert(any(DistributorEntity.class));
        verify(outboxEventPublisher, never()).publish(any(OutboxEvent.class));
    }

    @Test
    void approvePendingActivatesAssignsLowestTierIncrementsParentPublishesEventAndAudits() {
        DistributorEntity pending = distributor(401L, DistributorStatus.PENDING);
        pending.setParentId(300L);
        pending.setTierId(null);
        pending.setTierLevel(0);
        DistributorEntity parent = distributor(300L, DistributorStatus.ACTIVE);
        parent.setAncestorPath("/0/100/");
        parent.setDepth(1);
        when(distributorMapper.selectOne(any())).thenReturn(pending, parent);
        TierEntity lowestTier = tier(5L, 1);
        when(tierMapper.selectOne(any())).thenReturn(lowestTier);

        DistributorDetailView view = service.approve(401L, OPERATOR_ID, CLIENT_IP);

        assertThat(view.status()).isEqualTo(DistributorStatus.ACTIVE);
        assertThat(view.parentId()).isEqualTo(300L);
        assertThat(view.ancestorPath()).isEqualTo("/0/100/300/");
        assertThat(view.depth()).isEqualTo(2);
        assertThat(view.tierId()).isEqualTo(5L);
        assertThat(view.tierLevel()).isEqualTo(1);

        ArgumentCaptor<Wrapper<DistributorEntity>> updateCaptor = ArgumentCaptor.forClass(Wrapper.class);
        verify(distributorMapper, times(2)).update(eq(null), updateCaptor.capture());
        UpdateWrapper<DistributorEntity> statusUpdate = (UpdateWrapper<DistributorEntity>) updateCaptor.getAllValues().get(0);
        assertThat(statusUpdate.getSqlSegment()).contains("tenant_id").contains("deleted_at IS NULL");
        assertThat(statusUpdate.getSqlSet())
                .contains("status").contains("parent_id").contains("ancestor_path")
                .contains("depth").contains("tier_id").contains("tier_level");
        assertThat(statusUpdate.getParamNameValuePairs().values())
                .contains(DistributorStatus.ACTIVE, 300L, "/0/100/300/", 2, 5L, 1);
        UpdateWrapper<DistributorEntity> parentUpdate = (UpdateWrapper<DistributorEntity>) updateCaptor.getAllValues().get(1);
        assertThat(parentUpdate.getSqlSegment()).contains("tenant_id").contains("deleted_at IS NULL");
        assertThat(parentUpdate.getSqlSet()).contains("direct_active_count = direct_active_count + 1");
        assertThat(parentUpdate.getParamNameValuePairs().values()).contains(TENANT_ID, 300L);

        ArgumentCaptor<OutboxEvent> eventCaptor = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outboxEventPublisher).publish(eventCaptor.capture());
        assertThat(eventCaptor.getValue().getEventType()).isEqualTo("DistributorActivated");
        assertThat(eventCaptor.getValue().getAggregateId()).isEqualTo(401L);
        assertThat(lastAudit()).contains("\"action\":\"DISTRIBUTOR_APPROVE\"").contains("\"result\":\"SUCCESS\"");
    }

    @Test
    void approveRejectsNonPendingAndUnavailableParent() {
        when(distributorMapper.selectOne(any())).thenReturn(distributor(402L, DistributorStatus.ACTIVE));
        assertBusinessError(() -> service.approve(402L, OPERATOR_ID, CLIENT_IP), ErrorCode.CONFLICT);

        DistributorEntity pending = distributor(403L, DistributorStatus.PENDING);
        pending.setParentId(300L);
        DistributorEntity terminatedParent = distributor(300L, DistributorStatus.TERMINATED);
        when(distributorMapper.selectOne(any())).thenReturn(pending, terminatedParent);
        assertBusinessError(() -> service.approve(403L, OPERATOR_ID, CLIENT_IP), ErrorCode.CONFLICT);

        verify(distributorMapper, never()).update(eq(null), any());
        verify(outboxEventPublisher, never()).publish(any(OutboxEvent.class));
    }

    @Test
    void rejectPendingStoresReasonInExtraJsonAndAudits() throws Exception {
        DistributorEntity pending = distributor(501L, DistributorStatus.PENDING);
        when(distributorMapper.selectOne(any())).thenReturn(pending);

        DistributorDetailView view = service.reject(501L, new RejectDistributorCommand("资料不完整"),
                OPERATOR_ID, CLIENT_IP);

        assertThat(view.status()).isEqualTo(DistributorStatus.REJECTED);
        ArgumentCaptor<Wrapper<DistributorEntity>> captor = ArgumentCaptor.forClass(Wrapper.class);
        verify(distributorMapper).update(eq(null), captor.capture());
        UpdateWrapper<DistributorEntity> wrapper = (UpdateWrapper<DistributorEntity>) captor.getValue();
        assertThat(wrapper.getSqlSet()).contains("status").contains("extra_json");
        String extraJson = (String) wrapper.getParamNameValuePairs().values().stream()
                .filter(String.class::isInstance)
                .map(String.class::cast)
                .filter(s -> s.startsWith("{"))
                .findFirst().orElseThrow();
        JsonNode node = new ObjectMapper().readTree(extraJson);
        assertThat(node.get("rejectReason").asText()).isEqualTo("资料不完整");
        assertThat(lastAudit()).contains("\"action\":\"DISTRIBUTOR_REJECT\"").contains("\"result\":\"SUCCESS\"");
        verify(outboxEventPublisher, never()).publish(any(OutboxEvent.class));
    }

    @Test
    void rejectRejectsNonPendingAndBlankReason() {
        assertBusinessError(() -> service.reject(501L, new RejectDistributorCommand(" "),
                OPERATOR_ID, CLIENT_IP), ErrorCode.BAD_REQUEST);

        when(distributorMapper.selectOne(any())).thenReturn(distributor(502L, DistributorStatus.ACTIVE));
        assertBusinessError(() -> service.reject(502L, new RejectDistributorCommand("x"),
                OPERATOR_ID, CLIENT_IP), ErrorCode.CONFLICT);
        verify(distributorMapper, never()).update(eq(null), any());
    }

    @Test
    void freezeDecrementsParentCountWithFloorAndKicksOutSession() {
        DistributorEntity active = distributor(601L, DistributorStatus.ACTIVE);
        active.setParentId(300L);
        when(distributorMapper.selectOne(any())).thenReturn(active);

        DistributorDetailView view = service.freeze(601L, "违规操作", OPERATOR_ID, CLIENT_IP);

        assertThat(view.status()).isEqualTo(DistributorStatus.FROZEN);
        ArgumentCaptor<Wrapper<DistributorEntity>> captor = ArgumentCaptor.forClass(Wrapper.class);
        verify(distributorMapper, times(2)).update(eq(null), captor.capture());
        UpdateWrapper<DistributorEntity> statusUpdate = (UpdateWrapper<DistributorEntity>) captor.getAllValues().get(0);
        assertThat(statusUpdate.getSqlSet()).contains("status");
        assertThat(statusUpdate.getParamNameValuePairs().values()).contains(DistributorStatus.FROZEN);
        UpdateWrapper<DistributorEntity> parentUpdate = (UpdateWrapper<DistributorEntity>) captor.getAllValues().get(1);
        assertThat(parentUpdate.getSqlSegment()).contains("tenant_id").contains("deleted_at IS NULL");
        assertThat(parentUpdate.getSqlSet())
                .contains("CASE WHEN direct_active_count > 0 THEN direct_active_count - 1 ELSE 0 END");
        assertThat(parentUpdate.getParamNameValuePairs().values()).contains(TENANT_ID, 300L);
        verify(authSessionFacade).kickout(601L);
        assertThat(lastAudit())
                .contains("\"action\":\"DISTRIBUTOR_FREEZE\"")
                .contains("\"result\":\"SUCCESS\"")
                .contains("ACTIVE->FROZEN");
    }

    @Test
    void freezeRejectsNonActiveStatusAndRootSkipsParentUpdate() {
        when(distributorMapper.selectOne(any())).thenReturn(distributor(602L, DistributorStatus.FROZEN));
        assertBusinessError(() -> service.freeze(602L, "r", OPERATOR_ID, CLIENT_IP), ErrorCode.CONFLICT);
        verify(authSessionFacade, never()).kickout(anyLong());

        DistributorEntity rootActive = distributor(603L, DistributorStatus.ACTIVE);
        rootActive.setParentId(0L);
        when(distributorMapper.selectOne(any())).thenReturn(rootActive);
        service.freeze(603L, null, OPERATOR_ID, CLIENT_IP);
        ArgumentCaptor<Wrapper<DistributorEntity>> captor = ArgumentCaptor.forClass(Wrapper.class);
        verify(distributorMapper).update(eq(null), captor.capture());
        verify(authSessionFacade).kickout(603L);
    }

    @Test
    void unfreezeIncrementsParentCountAndAudits() {
        DistributorEntity frozen = distributor(701L, DistributorStatus.FROZEN);
        frozen.setParentId(300L);
        when(distributorMapper.selectOne(any())).thenReturn(frozen);

        DistributorDetailView view = service.unfreeze(701L, "申诉通过", OPERATOR_ID, CLIENT_IP);

        assertThat(view.status()).isEqualTo(DistributorStatus.ACTIVE);
        ArgumentCaptor<Wrapper<DistributorEntity>> captor = ArgumentCaptor.forClass(Wrapper.class);
        verify(distributorMapper, times(2)).update(eq(null), captor.capture());
        UpdateWrapper<DistributorEntity> parentUpdate = (UpdateWrapper<DistributorEntity>) captor.getAllValues().get(1);
        assertThat(parentUpdate.getSqlSegment()).contains("tenant_id").contains("deleted_at IS NULL");
        assertThat(parentUpdate.getSqlSet()).contains("direct_active_count = direct_active_count + 1");
        assertThat(parentUpdate.getParamNameValuePairs().values()).contains(TENANT_ID, 300L);
        assertThat(lastAudit())
                .contains("\"action\":\"DISTRIBUTOR_UNFREEZE\"")
                .contains("FROZEN->ACTIVE");
        verify(authSessionFacade, never()).kickout(anyLong());
    }

    @Test
    void unfreezeRejectsNonFrozen() {
        when(distributorMapper.selectOne(any())).thenReturn(distributor(702L, DistributorStatus.ACTIVE));
        assertBusinessError(() -> service.unfreeze(702L, "r", OPERATOR_ID, CLIENT_IP), ErrorCode.CONFLICT);
        verify(distributorMapper, never()).update(eq(null), any());
    }

    @Test
    void adjustTierUpdatesTierAndWritesManualAdjustLog() {
        DistributorEntity active = distributor(801L, DistributorStatus.ACTIVE);
        active.setTierId(5L);
        active.setTierLevel(1);
        when(distributorMapper.selectOne(any())).thenReturn(active);
        TierEntity target = tier(8L, 3);
        when(tierMapper.selectOne(any())).thenReturn(target);

        DistributorDetailView view = service.adjustTier(801L, new AdjustTierCommand(8L, "活动奖励"),
                OPERATOR_ID, CLIENT_IP);

        assertThat(view.tierId()).isEqualTo(8L);
        assertThat(view.tierLevel()).isEqualTo(3);
        ArgumentCaptor<Wrapper<DistributorEntity>> updateCaptor = ArgumentCaptor.forClass(Wrapper.class);
        verify(distributorMapper).update(eq(null), updateCaptor.capture());
        UpdateWrapper<DistributorEntity> wrapper = (UpdateWrapper<DistributorEntity>) updateCaptor.getValue();
        assertThat(wrapper.getSqlSet()).contains("tier_id").contains("tier_level");
        assertThat(wrapper.getParamNameValuePairs().values()).contains(8L, 3);

        ArgumentCaptor<TierChangeLogEntity> logCaptor = ArgumentCaptor.forClass(TierChangeLogEntity.class);
        verify(tierChangeLogMapper).insert(logCaptor.capture());
        TierChangeLogEntity log = logCaptor.getValue();
        assertThat(log.getTenantId()).isEqualTo(TENANT_ID);
        assertThat(log.getDistributorId()).isEqualTo(801L);
        assertThat(log.getOldTierId()).isEqualTo(5L);
        assertThat(log.getNewTierId()).isEqualTo(8L);
        assertThat(log.getChangeType()).isEqualTo(TierChangeType.MANUAL_ADJUST);
        assertThat(log.getReason()).isEqualTo("活动奖励");
        assertThat(log.getOperatorId()).isEqualTo(OPERATOR_ID);
        assertThat(lastAudit()).contains("\"action\":\"DISTRIBUTOR_TIER_ADJUST\"").contains("5->8");
    }

    @Test
    void adjustTierAllowsFrozenAndRejectsOtherStatusesOrMissingTier() {
        DistributorEntity frozen = distributor(802L, DistributorStatus.FROZEN);
        when(distributorMapper.selectOne(any())).thenReturn(frozen);
        when(tierMapper.selectOne(any())).thenReturn(tier(8L, 3));

        DistributorDetailView view = service.adjustTier(802L, new AdjustTierCommand(8L, null),
                OPERATOR_ID, CLIENT_IP);
        assertThat(view.tierId()).isEqualTo(8L);

        DistributorEntity pending = distributor(803L, DistributorStatus.PENDING);
        when(distributorMapper.selectOne(any())).thenReturn(pending);
        assertBusinessError(() -> service.adjustTier(803L, new AdjustTierCommand(8L, null),
                OPERATOR_ID, CLIENT_IP), ErrorCode.CONFLICT);

        when(distributorMapper.selectOne(any())).thenReturn(distributor(804L, DistributorStatus.ACTIVE));
        when(tierMapper.selectOne(any())).thenReturn(null);
        assertBusinessError(() -> service.adjustTier(804L, new AdjustTierCommand(99L, null),
                OPERATOR_ID, CLIENT_IP), ErrorCode.NOT_FOUND);
        assertBusinessError(() -> service.adjustTier(804L, new AdjustTierCommand(null, null),
                OPERATOR_ID, CLIENT_IP), ErrorCode.BAD_REQUEST);
    }

    @Test
    void resetPasswordEncodesUpdatesAndKicksOutSession() {
        DistributorEntity active = distributor(901L, DistributorStatus.ACTIVE);
        when(distributorMapper.selectOne(any())).thenReturn(active);

        service.resetPassword(901L, new ResetDistributorPasswordCommand("NewPassw0rd"), OPERATOR_ID, CLIENT_IP);

        verify(passwordService).encode("NewPassw0rd");
        ArgumentCaptor<Wrapper<DistributorEntity>> captor = ArgumentCaptor.forClass(Wrapper.class);
        verify(distributorMapper).update(eq(null), captor.capture());
        UpdateWrapper<DistributorEntity> wrapper = (UpdateWrapper<DistributorEntity>) captor.getValue();
        assertThat(wrapper.getSqlSet()).contains("password_hash");
        assertThat(wrapper.getParamNameValuePairs().values()).contains("bcrypt-hash").doesNotContain("NewPassw0rd");
        verify(authSessionFacade).kickout(901L);
        assertThat(lastAudit())
                .contains("\"action\":\"DISTRIBUTOR_PASSWORD_RESET\"")
                .doesNotContain("NewPassw0rd");
    }

    @Test
    void resetPasswordRejectsTerminatedAndWeakPassword() {
        DistributorEntity terminated = distributor(902L, DistributorStatus.TERMINATED);
        when(distributorMapper.selectOne(any())).thenReturn(terminated);
        assertBusinessError(() -> service.resetPassword(902L,
                new ResetDistributorPasswordCommand("NewPassw0rd"), OPERATOR_ID, CLIENT_IP), ErrorCode.CONFLICT);

        when(distributorMapper.selectOne(any())).thenReturn(distributor(903L, DistributorStatus.ACTIVE));
        assertBusinessError(() -> service.resetPassword(903L,
                new ResetDistributorPasswordCommand("onlyletters"), OPERATOR_ID, CLIENT_IP), ErrorCode.BAD_REQUEST);
        verify(distributorMapper, never()).update(eq(null), any());
        verify(authSessionFacade, never()).kickout(anyLong());
    }

    @Test
    @SuppressWarnings("unchecked")
    void listChangeLogsQueriesByTenantAndDistributorDescending() {
        TierChangeLogEntity tierLog = new TierChangeLogEntity();
        tierLog.setId(1L);
        tierLog.setDistributorId(801L);
        tierLog.setOldTierId(5L);
        tierLog.setNewTierId(8L);
        tierLog.setChangeType(TierChangeType.MANUAL_ADJUST);
        tierLog.setReason("r");
        tierLog.setOperatorId(OPERATOR_ID);
        when(tierChangeLogMapper.selectList(any(Wrapper.class))).thenReturn(List.of(tierLog));

        ReparentLogEntity reparentLog = new ReparentLogEntity();
        reparentLog.setId(2L);
        reparentLog.setDistributorId(801L);
        reparentLog.setOldParentId(300L);
        reparentLog.setNewParentId(400L);
        reparentLog.setOldAncestorPath("/0/300/");
        reparentLog.setNewAncestorPath("/0/400/");
        reparentLog.setAffectedSubtreeCount(1);
        reparentLog.setReason("reparent");
        reparentLog.setOperatorId(OPERATOR_ID);
        when(reparentLogMapper.selectList(any(Wrapper.class))).thenReturn(List.of(reparentLog));

        List<TierChangeLogView> tierLogs = service.listTierChangeLogs(801L);
        List<ReparentLogView> reparentLogs = service.listReparentLogs(801L);

        assertThat(tierLogs).hasSize(1);
        assertThat(tierLogs.get(0).newTierId()).isEqualTo(8L);
        assertThat(tierLogs.get(0).changeType()).isEqualTo(TierChangeType.MANUAL_ADJUST);
        assertThat(reparentLogs).hasSize(1);
        assertThat(reparentLogs.get(0).newParentId()).isEqualTo(400L);

        ArgumentCaptor<Wrapper<TierChangeLogEntity>> tierCaptor = ArgumentCaptor.forClass(Wrapper.class);
        verify(tierChangeLogMapper).selectList(tierCaptor.capture());
        assertThat(tierCaptor.getValue().getSqlSegment())
                .contains("tenant_id").contains("distributor_id")
                .contains("ORDER BY created_at DESC").contains("id DESC");
        ArgumentCaptor<Wrapper<ReparentLogEntity>> reparentCaptor = ArgumentCaptor.forClass(Wrapper.class);
        verify(reparentLogMapper).selectList(reparentCaptor.capture());
        assertThat(reparentCaptor.getValue().getSqlSegment())
                .contains("tenant_id").contains("distributor_id")
                .contains("ORDER BY created_at DESC");
    }

    private String lastAudit() {
        return auditAppender.list.get(auditAppender.list.size() - 1).getFormattedMessage();
    }

    private static DistributorEntity distributor(long id, DistributorStatus status) {
        DistributorEntity entity = new DistributorEntity();
        entity.setId(id);
        entity.setTenantId(TENANT_ID);
        entity.setDistributorNo("DST" + id);
        entity.setInviteCode("INV" + id);
        entity.setMobileMasked("138****1234");
        entity.setParentId(0L);
        entity.setAncestorPath("/0/");
        entity.setDepth(0);
        entity.setTierLevel(0);
        entity.setStatus(status);
        entity.setSettledSalesAmount(0L);
        entity.setSettledOrderCount(0);
        entity.setDirectActiveCount(0);
        entity.setDeleteToken(0L);
        return entity;
    }

    private static TierEntity tier(long id, int level) {
        TierEntity entity = new TierEntity();
        entity.setId(id);
        entity.setTenantId(TENANT_ID);
        entity.setTierCode("T" + level);
        entity.setTierName("Tier " + level);
        entity.setTierLevel(level);
        return entity;
    }

    private static void assertBusinessError(org.assertj.core.api.ThrowableAssert.ThrowingCallable call,
                                            ErrorCode expected) {
        assertThatThrownBy(call)
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(expected);
    }
}
