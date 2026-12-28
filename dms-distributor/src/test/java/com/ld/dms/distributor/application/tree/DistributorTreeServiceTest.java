package com.ld.dms.distributor.application.tree;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.ld.dms.common.audit.SecurityAuditLogger;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.distributor.api.DistributorTerminationGuard;
import com.ld.dms.distributor.domain.DistributorEntity;
import com.ld.dms.distributor.domain.DistributorStatus;
import com.ld.dms.distributor.domain.DistributorTreeConstants;
import com.ld.dms.distributor.domain.ReparentLogEntity;
import com.ld.dms.distributor.infrastructure.mapper.DistributorMapper;
import com.ld.dms.distributor.infrastructure.mapper.ReparentLogMapper;
import com.ld.dms.tenant.api.DistributorAuthSessionFacade;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DistributorTreeServiceTest {

    private static final long TENANT_ID = 7L;
    private static final long OPERATOR_ID = 9001L;
    private static final String CLIENT_IP = "10.0.0.8";

    private DistributorMapper distributorMapper;
    private ReparentLogMapper reparentLogMapper;
    private DistributorAuthSessionFacade authSessionFacade;
    private DistributorTerminationGuard terminationGuard;
    private TreeLockExecutor treeLockExecutor;
    private DistributorTreeService service;
    private TestTransactionManager transactionManager;
    private final List<SqlUpdate> updates = new ArrayList<>();
    private final List<ReparentLogEntity> insertedLogs = new ArrayList<>();
    private ListAppender<ILoggingEvent> auditAppender;

    @BeforeEach
    void setUp() {
        TenantContext.setTenantId(TENANT_ID);
        distributorMapper = mock(DistributorMapper.class);
        reparentLogMapper = mock(ReparentLogMapper.class);
        authSessionFacade = mock(DistributorAuthSessionFacade.class);
        terminationGuard = mock(DistributorTerminationGuard.class);
        transactionManager = new TestTransactionManager();
        RedissonClient redissonClient = mock(RedissonClient.class);
        RLock lock = mock(RLock.class);
        when(redissonClient.getLock(anyString())).thenReturn(lock);
        when(lock.isHeldByCurrentThread()).thenReturn(true);
        treeLockExecutor = new TreeLockExecutor(providerOf(redissonClient), transactionManager);
        service = new DistributorTreeService(distributorMapper, reparentLogMapper, treeLockExecutor,
                authSessionFacade, providerOf(terminationGuard));
        when(reparentLogMapper.insert(any(ReparentLogEntity.class))).thenAnswer(invocation -> {
            insertedLogs.add(invocation.getArgument(0));
            return 1;
        });
        when(distributorMapper.update(isNull(), any(UpdateWrapper.class))).thenAnswer(invocation -> {
            updates.add(SqlUpdate.from(invocation.getArgument(1)));
            return 1;
        });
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
    void reparentMovesWholeSubtreeAndMaintainsCounts() {
        DistributorEntity newParent = node(20L, 0L, "/0/", 0, DistributorStatus.ACTIVE, 0);
        DistributorEntity moving = node(30L, 10L, "/0/10/", 1, DistributorStatus.ACTIVE, 1);
        DistributorEntity child = node(40L, 30L, "/0/10/30/", 2, DistributorStatus.ACTIVE, 1);
        DistributorEntity grandChild = node(50L, 40L, "/0/10/30/40/", 3, DistributorStatus.FROZEN, 0);
        when(distributorMapper.selectOne(any(QueryWrapper.class))).thenReturn(moving, newParent);
        when(distributorMapper.selectList(any(QueryWrapper.class))).thenReturn(List.of(child, grandChild));

        ReparentResultView result = service.reparent(30L, new ReparentCommand(20L, "组织调整"), OPERATOR_ID, CLIENT_IP);

        assertThat(result.distributorId()).isEqualTo(30L);
        assertThat(result.oldParentId()).isEqualTo(10L);
        assertThat(result.newParentId()).isEqualTo(20L);
        assertThat(result.oldAncestorPath()).isEqualTo("/0/10/");
        assertThat(result.newAncestorPath()).isEqualTo("/0/20/");
        assertThat(result.affectedSubtreeCount()).isEqualTo(3);

        assertThat(updates).hasSize(5);
        assertLocationUpdate(updates.get(0), 30L, 20L, "/0/20/", 1);
        assertLocationUpdate(updates.get(1), 40L, 30L, "/0/20/30/", 2);
        assertLocationUpdate(updates.get(2), 50L, 40L, "/0/20/30/40/", 3);
        assertCountDelta(10L, -1);
        assertCountDelta(20L, 1);

        assertThat(insertedLogs).hasSize(1);
        ReparentLogEntity log = insertedLogs.get(0);
        assertThat(log.getTenantId()).isEqualTo(TENANT_ID);
        assertThat(log.getDistributorId()).isEqualTo(30L);
        assertThat(log.getOldParentId()).isEqualTo(10L);
        assertThat(log.getNewParentId()).isEqualTo(20L);
        assertThat(log.getOldAncestorPath()).isEqualTo("/0/10/");
        assertThat(log.getNewAncestorPath()).isEqualTo("/0/20/");
        assertThat(log.getAffectedSubtreeCount()).isEqualTo(3);
        assertThat(log.getReason()).isEqualTo("组织调整");
        assertThat(log.getOperatorId()).isEqualTo(OPERATOR_ID);

        assertThat(auditAppender.list).hasSize(1);
        assertThat(auditAppender.list.get(0).getFormattedMessage())
                .contains("\"action\":\"DISTRIBUTOR_REPARENT\"").contains("\"targetId\":\"30\"");
        assertThat(transactionManager.commitCount).isEqualTo(1);
    }

    @Test
    void reparentToRootPromotesNodeAndDoesNotTouchCountForFrozenNode() {
        DistributorEntity moving = node(30L, 10L, "/0/10/", 1, DistributorStatus.FROZEN, 0);
        when(distributorMapper.selectOne(any(QueryWrapper.class))).thenReturn(moving);
        when(distributorMapper.selectList(any(QueryWrapper.class))).thenReturn(List.of());

        ReparentResultView result = service.reparent(30L, new ReparentCommand(0L, "冻结节点挂根"), OPERATOR_ID, CLIENT_IP);

        assertThat(result.newParentId()).isZero();
        assertThat(result.newAncestorPath()).isEqualTo("/0/");
        assertThat(result.affectedSubtreeCount()).isEqualTo(1);
        assertThat(updates).hasSize(1);
        assertLocationUpdate(updates.get(0), 30L, 0L, "/0/", 0);
        assertThat(insertedLogs).hasSize(1);
    }

    @Test
    void reparentRejectsSelfAndDescendantCycle() {
        DistributorEntity moving = node(30L, 10L, "/0/10/", 1, DistributorStatus.ACTIVE, 0);
        DistributorEntity descendant = node(50L, 40L, "/0/10/30/40/", 3, DistributorStatus.ACTIVE, 0);
        when(distributorMapper.selectOne(any(QueryWrapper.class))).thenReturn(moving, descendant);

        assertBusinessError(() -> service.reparent(30L, new ReparentCommand(30L, "self"), OPERATOR_ID, CLIENT_IP),
                ErrorCode.DISTRIBUTOR_TREE_CYCLE);
        assertBusinessError(() -> service.reparent(30L, new ReparentCommand(50L, "cycle"), OPERATOR_ID, CLIENT_IP),
                ErrorCode.DISTRIBUTOR_TREE_CYCLE);

        verify(distributorMapper, never()).update(any(), any());
        verify(reparentLogMapper, never()).insert(any(ReparentLogEntity.class));
    }

    @Test
    void reparentRejectsDepthBeyondMaxTreeDepth() {
        DistributorEntity newParent = node(20L, 0L, "/0/", 0, DistributorStatus.ACTIVE, 1);
        newParent.setDepth(DistributorTreeConstants.MAX_TREE_DEPTH);
        DistributorEntity moving = node(30L, 10L, "/0/10/", 1, DistributorStatus.ACTIVE, 0);
        when(distributorMapper.selectOne(any(QueryWrapper.class))).thenReturn(moving, newParent);
        when(distributorMapper.selectList(any(QueryWrapper.class))).thenReturn(List.of());

        assertBusinessError(() -> service.reparent(30L, new ReparentCommand(20L, "too deep"), OPERATOR_ID, CLIENT_IP),
                ErrorCode.DISTRIBUTOR_TREE_DEPTH_EXCEEDED);
        verify(distributorMapper, never()).update(any(), any());
        verify(reparentLogMapper, never()).insert(any(ReparentLogEntity.class));
    }

    @Test
    void reparentRejectsSubtreeThatWouldExceedMaxTreeDepth() {
        DistributorEntity newParent = node(20L, 0L, "/0/", 0, DistributorStatus.ACTIVE, 1);
        newParent.setDepth(DistributorTreeConstants.MAX_TREE_DEPTH - 1);
        DistributorEntity moving = node(30L, 10L, "/0/10/", 20, DistributorStatus.ACTIVE, 0);
        DistributorEntity deepChild = node(40L, 30L, "/0/10/30/", 21, DistributorStatus.ACTIVE, 0);
        when(distributorMapper.selectOne(any(QueryWrapper.class))).thenReturn(moving, newParent);
        when(distributorMapper.selectList(any(QueryWrapper.class))).thenReturn(List.of(deepChild));

        assertBusinessError(() -> service.reparent(30L, new ReparentCommand(20L, "subtree deep"), OPERATOR_ID, CLIENT_IP),
                ErrorCode.DISTRIBUTOR_TREE_DEPTH_EXCEEDED);
        verify(distributorMapper, never()).update(any(), any());
        verify(reparentLogMapper, never()).insert(any(ReparentLogEntity.class));
    }

    @Test
    void reparentRejectsNonMovableNodeSameParentAndMissingNode() {
        DistributorEntity pending = node(30L, 10L, "/0/10/", 1, DistributorStatus.PENDING, 0);
        when(distributorMapper.selectOne(any(QueryWrapper.class))).thenReturn(pending);
        assertBusinessError(() -> service.reparent(30L, new ReparentCommand(20L, "pending"), OPERATOR_ID, CLIENT_IP),
                ErrorCode.CONFLICT);

        DistributorEntity rejected = node(30L, 10L, "/0/10/", 1, DistributorStatus.REJECTED, 0);
        when(distributorMapper.selectOne(any(QueryWrapper.class))).thenReturn(rejected);
        assertBusinessError(() -> service.reparent(30L, new ReparentCommand(20L, "rejected"), OPERATOR_ID, CLIENT_IP),
                ErrorCode.CONFLICT);

        DistributorEntity active = node(30L, 10L, "/0/10/", 1, DistributorStatus.ACTIVE, 0);
        when(distributorMapper.selectOne(any(QueryWrapper.class))).thenReturn(active);
        assertBusinessError(() -> service.reparent(30L, new ReparentCommand(10L, "same"), OPERATOR_ID, CLIENT_IP),
                ErrorCode.BAD_REQUEST);

        when(distributorMapper.selectOne(any(QueryWrapper.class))).thenReturn(null);
        assertBusinessError(() -> service.reparent(30L, new ReparentCommand(20L, "missing"), OPERATOR_ID, CLIENT_IP),
                ErrorCode.NOT_FOUND);
        verify(distributorMapper, never()).update(any(), any());
    }

    @Test
    void reparentRejectsInactiveNewParent() {
        DistributorEntity moving = node(30L, 10L, "/0/10/", 1, DistributorStatus.ACTIVE, 0);
        DistributorEntity frozenNewParent = node(20L, 0L, "/0/", 0, DistributorStatus.TERMINATED, 0);
        when(distributorMapper.selectOne(any(QueryWrapper.class))).thenReturn(moving, frozenNewParent);

        assertBusinessError(() -> service.reparent(30L, new ReparentCommand(20L, "bad target"), OPERATOR_ID, CLIENT_IP),
                ErrorCode.CONFLICT);
        verify(distributorMapper, never()).update(any(), any());
    }

    @Test
    void terminateBlockedWhenGuardRejects() {
        doThrow(new BusinessException(ErrorCode.UNPROCESSABLE_ENTITY, "未结清"))
                .when(terminationGuard).checkCanTerminate(TENANT_ID, 30L, false);

        assertBusinessError(() -> service.terminate(30L, new TerminateDistributorCommand("违规", false),
                OPERATOR_ID, CLIENT_IP), ErrorCode.UNPROCESSABLE_ENTITY);

        verify(distributorMapper, never()).selectOne(any());
        assertThat(transactionManager.commitCount).isZero();
        verify(authSessionFacade, never()).kickout(any(Long.class));
    }

    @Test
    void terminateWithoutGuardBeanFailsClosedUnlessForceConfirmed() {
        DistributorTreeService serviceWithoutGuard = new DistributorTreeService(distributorMapper, reparentLogMapper,
                treeLockExecutor, authSessionFacade, providerOf(null));

        assertBusinessError(() -> serviceWithoutGuard.terminate(30L,
                new TerminateDistributorCommand("违规", false), OPERATOR_ID, CLIENT_IP),
                ErrorCode.UNPROCESSABLE_ENTITY);
        verify(distributorMapper, never()).update(any(), any());

        DistributorEntity node = node(30L, 0L, "/0/", 0, DistributorStatus.ACTIVE, 0);
        when(distributorMapper.selectOne(any(QueryWrapper.class))).thenReturn(node);
        when(distributorMapper.selectList(any(QueryWrapper.class))).thenReturn(List.of());
        TerminateResultView result = serviceWithoutGuard.terminate(30L,
                new TerminateDistributorCommand("人工核销", true), OPERATOR_ID, CLIENT_IP);
        assertThat(result.promotedToParentId()).isZero();
        assertThat(result.promotedChildCount()).isZero();
        verify(authSessionFacade).kickout(30L);
    }

    @Test
    void terminatePromotesChildrenToOriginalParentAndConservesDirectActiveCount() {
        DistributorEntity parent = node(10L, 0L, "/0/", 0, DistributorStatus.ACTIVE, 1);
        DistributorEntity node = node(30L, 10L, "/0/10/", 1, DistributorStatus.ACTIVE, 2);
        DistributorEntity activeChild = node(40L, 30L, "/0/10/30/", 2, DistributorStatus.ACTIVE, 1);
        DistributorEntity frozenChild = node(50L, 30L, "/0/10/30/", 2, DistributorStatus.FROZEN, 0);
        DistributorEntity pendingChild = node(60L, 30L, "/0/10/30/", 2, DistributorStatus.PENDING, 0);
        DistributorEntity grandChild = node(70L, 40L, "/0/10/30/40/", 3, DistributorStatus.ACTIVE, 0);
        when(distributorMapper.selectOne(any(QueryWrapper.class))).thenReturn(node, parent);
        when(distributorMapper.selectList(any(QueryWrapper.class)))
                .thenReturn(List.of(activeChild, frozenChild, pendingChild))
                .thenReturn(List.of(grandChild))
                .thenReturn(List.of())
                .thenReturn(List.of());

        TerminateResultView result = service.terminate(30L,
                new TerminateDistributorCommand("严重违规", true), OPERATOR_ID, CLIENT_IP);

        assertThat(result.distributorId()).isEqualTo(30L);
        assertThat(result.promotedChildCount()).isEqualTo(3);
        assertThat(result.promotedToParentId()).isEqualTo(10L);

        Map<Long, List<SqlUpdate>> byNode = updatesById();
        assertLocationUpdate(byNode.get(40L).get(0), 40L, 10L, "/0/10/", 1);
        assertLocationUpdate(byNode.get(50L).get(0), 50L, 10L, "/0/10/", 1);
        assertLocationUpdate(byNode.get(60L).get(0), 60L, 10L, "/0/10/", 1);
        assertLocationUpdate(byNode.get(70L).get(0), 70L, 40L, "/0/10/40/", 2);
        // 原上级 10：扣除 ACTIVE 的 30 (-1) 并加上上移的 ACTIVE 直属下级 40 (+1) -> net 0，不产生更新
        assertThat(countUpdatesFor(10L)).isEmpty();
        // 节点 30 仅置 TERMINATED 且 direct_active_count=0，保留原 parentId/ancestorPath
        assertThat(byNode.get(30L)).hasSize(1);
        SqlUpdate terminated = byNode.get(30L).get(0);
        assertThat(terminated.column("status")).isEqualTo(DistributorStatus.TERMINATED.name());
        assertThat(terminated.column("direct_active_count")).isEqualTo(0);

        assertThat(insertedLogs).hasSize(3);
        assertThat(insertedLogs).extracting(ReparentLogEntity::getDistributorId).containsExactly(40L, 50L, 60L);
        assertThat(insertedLogs).allSatisfy(log -> {
            assertThat(log.getOldParentId()).isEqualTo(30L);
            assertThat(log.getNewParentId()).isEqualTo(10L);
            assertThat(log.getReason()).startsWith("上级分销商清退自动上移: ");
            assertThat(log.getOldAncestorPath()).isEqualTo("/0/10/30/");
            assertThat(log.getNewAncestorPath()).isEqualTo("/0/10/");
        });
        assertThat(insertedLogs.get(0).getAffectedSubtreeCount()).isEqualTo(2);
        assertThat(insertedLogs.get(1).getAffectedSubtreeCount()).isEqualTo(1);

        InOrder order = inOrder(terminationGuard, authSessionFacade);
        order.verify(terminationGuard).checkCanTerminate(TENANT_ID, 30L, true);
        order.verify(authSessionFacade).kickout(30L);
        assertThat(transactionManager.commitCount).isEqualTo(1);
        assertThat(auditAppender.list).hasSize(1);
        assertThat(auditAppender.list.get(0).getFormattedMessage())
                .contains("\"action\":\"DISTRIBUTOR_TERMINATE\"").contains("\"targetId\":\"30\"");
    }

    @Test
    void terminateAdjustsOriginalParentCountWhenNoPromotedActiveChild() {
        DistributorEntity parent = node(10L, 0L, "/0/", 0, DistributorStatus.ACTIVE, 2);
        DistributorEntity node = node(30L, 10L, "/0/10/", 1, DistributorStatus.ACTIVE, 1);
        DistributorEntity frozenChild = node(50L, 30L, "/0/10/30/", 2, DistributorStatus.FROZEN, 0);
        when(distributorMapper.selectOne(any(QueryWrapper.class))).thenReturn(node, parent);
        when(distributorMapper.selectList(any(QueryWrapper.class)))
                .thenReturn(List.of(frozenChild))
                .thenReturn(List.of());

        TerminateResultView result = service.terminate(30L,
                new TerminateDistributorCommand("违规", true), OPERATOR_ID, CLIENT_IP);

        assertThat(result.promotedToParentId()).isEqualTo(10L);
        assertCountDelta(10L, -1);
        verify(authSessionFacade).kickout(30L);
    }

    @Test
    void terminateRootPromotesChildrenToTenantRoot() {
        DistributorEntity rootNode = node(30L, 0L, "/0/", 0, DistributorStatus.ACTIVE, 1);
        DistributorEntity activeChild = node(40L, 30L, "/0/30/", 1, DistributorStatus.ACTIVE, 0);
        DistributorEntity grandChild = node(70L, 40L, "/0/30/40/", 2, DistributorStatus.ACTIVE, 0);
        when(distributorMapper.selectOne(any(QueryWrapper.class))).thenReturn(rootNode);
        when(distributorMapper.selectList(any(QueryWrapper.class)))
                .thenReturn(List.of(activeChild))
                .thenReturn(List.of(grandChild));

        TerminateResultView result = service.terminate(30L,
                new TerminateDistributorCommand("根节点清退", true), OPERATOR_ID, CLIENT_IP);

        assertThat(result.promotedToParentId()).isZero();
        assertThat(result.promotedChildCount()).isEqualTo(1);
        Map<Long, List<SqlUpdate>> byNode = updatesById();
        assertLocationUpdate(byNode.get(40L).get(0), 40L, 0L, "/0/", 0);
        assertLocationUpdate(byNode.get(70L).get(0), 70L, 40L, "/0/40/", 1);
        assertThat(byNode.get(30L).get(0).column("status")).isEqualTo(DistributorStatus.TERMINATED.name());
        assertThat(insertedLogs).hasSize(1);
        assertThat(insertedLogs.get(0).getNewParentId()).isZero();
        assertThat(insertedLogs.get(0).getNewAncestorPath()).isEqualTo("/0/");
        verify(authSessionFacade).kickout(30L);
    }

    @Test
    void terminateWithInactiveOriginalParentPromotesChildrenToTenantRoot() {
        DistributorEntity inactiveParent = node(10L, 0L, "/0/", 0, DistributorStatus.TERMINATED, 1);
        DistributorEntity node = node(30L, 10L, "/0/10/", 1, DistributorStatus.FROZEN, 1);
        DistributorEntity activeChild = node(40L, 30L, "/0/10/30/", 2, DistributorStatus.ACTIVE, 0);
        when(distributorMapper.selectOne(any(QueryWrapper.class))).thenReturn(node, inactiveParent);
        when(distributorMapper.selectList(any(QueryWrapper.class)))
                .thenReturn(List.of(activeChild))
                .thenReturn(List.of());

        TerminateResultView result = service.terminate(30L,
                new TerminateDistributorCommand("上级失效", true), OPERATOR_ID, CLIENT_IP);

        assertThat(result.promotedToParentId()).isZero();
        Map<Long, List<SqlUpdate>> byNode = updatesById();
        assertLocationUpdate(byNode.get(40L).get(0), 40L, 0L, "/0/", 0);
        assertThat(countUpdatesFor(10L)).isEmpty();
        verify(authSessionFacade).kickout(30L);
    }

    @Test
    void terminateRejectsTerminatedRejectedAndMissingNode() {
        when(distributorMapper.selectOne(any(QueryWrapper.class)))
                .thenReturn(node(30L, 10L, "/0/10/", 1, DistributorStatus.TERMINATED, 0));
        assertBusinessError(() -> service.terminate(30L, new TerminateDistributorCommand("x", true), OPERATOR_ID, CLIENT_IP),
                ErrorCode.CONFLICT);

        when(distributorMapper.selectOne(any(QueryWrapper.class)))
                .thenReturn(node(30L, 10L, "/0/10/", 1, DistributorStatus.REJECTED, 0));
        assertBusinessError(() -> service.terminate(30L, new TerminateDistributorCommand("x", true), OPERATOR_ID, CLIENT_IP),
                ErrorCode.CONFLICT);

        when(distributorMapper.selectOne(any(QueryWrapper.class))).thenReturn(null);
        assertBusinessError(() -> service.terminate(30L, new TerminateDistributorCommand("x", true), OPERATOR_ID, CLIENT_IP),
                ErrorCode.NOT_FOUND);

        verify(distributorMapper, never()).update(any(), any());
        verify(authSessionFacade, never()).kickout(any(Long.class));
    }

    @Test
    void listSubtreeReturnsLiveDescendantsAndFiltersRelativeDepth() {
        DistributorEntity root = node(10L, 0L, "/0/", 0, DistributorStatus.ACTIVE, 1);
        DistributorEntity child = node(20L, 10L, "/0/10/", 1, DistributorStatus.ACTIVE, 2);
        child.setDistributorNo("DST0020");
        child.setNickname("child");
        child.setMobileMasked("138****0020");
        child.setTierId(3001L);
        child.setTierLevel(1);
        DistributorEntity grandChild = node(30L, 20L, "/0/10/20/", 2, DistributorStatus.FROZEN, 0);
        when(distributorMapper.selectOne(any(QueryWrapper.class))).thenReturn(root);
        when(distributorMapper.selectList(any(QueryWrapper.class))).thenReturn(List.of(child, grandChild));

        List<SubtreeNodeView> all = service.listSubtree(10L, null);
        assertThat(all).hasSize(2);
        SubtreeNodeView first = all.get(0);
        assertThat(first.id()).isEqualTo(20L);
        assertThat(first.distributorNo()).isEqualTo("DST0020");
        assertThat(first.nickname()).isEqualTo("child");
        assertThat(first.mobileMasked()).isEqualTo("138****0020");
        assertThat(first.parentId()).isEqualTo(10L);
        assertThat(first.depth()).isEqualTo(1);
        assertThat(first.tierId()).isEqualTo(3001L);
        assertThat(first.tierLevel()).isEqualTo(1);
        assertThat(first.status()).isEqualTo(DistributorStatus.ACTIVE);
        assertThat(first.directActiveCount()).isEqualTo(2);
        assertThat(all.get(1).id()).isEqualTo(30L);

        List<SubtreeNodeView> shallow = service.listSubtree(10L, 1);
        assertThat(shallow).extracting(SubtreeNodeView::id).containsExactly(20L);

        assertBusinessError(() -> service.listSubtree(10L, -1), ErrorCode.BAD_REQUEST);
    }

    private <T> ObjectProvider<T> providerOf(T bean) {
        return new ObjectProvider<>() {
            @Override
            public T getObject(Object... args) {
                return bean;
            }

            @Override
            public T getIfAvailable() {
                return bean;
            }

            @Override
            public T getIfUnique() {
                return bean;
            }

            @Override
            public T getObject() {
                return bean;
            }
        };
    }

    private Map<Long, List<SqlUpdate>> updatesById() {
        return updates.stream().collect(Collectors.groupingBy(SqlUpdate::id));
    }

    private List<SqlUpdate> countUpdatesFor(long parentId) {
        return updates.stream()
                .filter(update -> update.id() == parentId && update.sqlSet().contains("direct_active_count"))
                .toList();
    }

    private void assertLocationUpdate(SqlUpdate update, long nodeId, long parentId, String path, int depth) {
        assertThat(update.id()).isEqualTo(nodeId);
        assertThat(update.column("parent_id")).isEqualTo(parentId);
        assertThat(update.column("ancestor_path")).isEqualTo(path);
        assertThat(update.column("depth")).isEqualTo(depth);
    }

    private void assertCountDelta(long parentId, int expectedDelta) {
        List<SqlUpdate> matches = countUpdatesFor(parentId);
        assertThat(matches).hasSize(1);
        assertThat(matches.get(0).countDelta()).isEqualTo(expectedDelta);
        assertThat(matches.get(0).sqlSet()).contains("GREATEST").doesNotContain("${");
    }

    private void assertBusinessError(ThrowingRunnable action, ErrorCode expected) {
        assertThatThrownBy(action::run)
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(expected);
    }

    @FunctionalInterface
    interface ThrowingRunnable {
        void run();
    }

    private static DistributorEntity node(long id, long parentId, String ancestorPath, int depth,
                                           DistributorStatus status, int directActiveCount) {
        DistributorEntity node = new DistributorEntity();
        node.setId(id);
        node.setTenantId(TENANT_ID);
        node.setParentId(parentId);
        node.setAncestorPath(ancestorPath);
        node.setDepth(depth);
        node.setStatus(status);
        node.setDirectActiveCount(directActiveCount);
        node.setTierLevel(0);
        node.setDeletedAt(null);
        return node;
    }

    private record SqlUpdate(long id, String sqlSet, Map<String, Object> params) {
        private static final Pattern ID_PARAM = Pattern.compile(
                "(?:^|AND )id = #\\{ew\\.paramNameValuePairs\\.(MPGENVAL\\d+)\\}");
        private static final Pattern PARAM_REF = Pattern.compile("#\\{ew\\.paramNameValuePairs\\.(MPGENVAL\\d+)\\}");

        static SqlUpdate from(UpdateWrapper<DistributorEntity> wrapper) {
            String sqlSet = wrapper.getSqlSet();
            String sqlSegment = wrapper.getSqlSegment();
            Map<String, Object> params = new HashMap<>(wrapper.getParamNameValuePairs());
            Matcher matcher = ID_PARAM.matcher(sqlSegment);
            if (!matcher.find()) {
                throw new IllegalStateException("未找到节点 ID 条件: " + sqlSegment);
            }
            long id = ((Number) params.get(matcher.group(1))).longValue();
            return new SqlUpdate(id, sqlSet, params);
        }

        Object column(String name) {
            for (String part : sqlSet.split(",")) {
                int eq = part.indexOf('=');
                if (eq > 0 && part.substring(0, eq).trim().equals(name)) {
                    String right = part.substring(eq + 1).trim();
                    Matcher matcher = PARAM_REF.matcher(right);
                    if (matcher.matches()) {
                        return params.get(matcher.group(1));
                    }
                    return parseLiteral(right);
                }
            }
            return null;
        }

        int countDelta() {
            Matcher matcher = PARAM_REF.matcher(sqlSet);
            if (!matcher.find()) {
                throw new IllegalStateException("未找到计数增量参数: " + sqlSet);
            }
            return ((Number) params.get(matcher.group(1))).intValue();
        }

        private static Object parseLiteral(String raw) {
            if (raw.startsWith("'") && raw.endsWith("'")) {
                return raw.substring(1, raw.length() - 1);
            }
            try {
                return Long.parseLong(raw);
            } catch (NumberFormatException ex) {
                return raw;
            }
        }
    }

    private static final class TestTransactionManager implements PlatformTransactionManager {
        int commitCount;

        @Override
        public TransactionStatus getTransaction(TransactionDefinition definition) {
            TransactionStatus status = mock(TransactionStatus.class);
            when(status.isNewTransaction()).thenReturn(true);
            return status;
        }

        @Override
        public void commit(TransactionStatus status) {
            commitCount++;
        }

        @Override
        public void rollback(TransactionStatus status) {
        }
    }
}
