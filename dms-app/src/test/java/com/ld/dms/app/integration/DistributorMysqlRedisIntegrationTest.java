package com.ld.dms.app.integration;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.context.SaTokenContext;
import cn.dev33.satoken.context.SaTokenContextForThreadLocal;
import cn.dev33.satoken.context.SaTokenContextForThreadLocalStaff;
import cn.dev33.satoken.context.mock.SaRequestForMock;
import cn.dev33.satoken.context.mock.SaResponseForMock;
import cn.dev33.satoken.context.mock.SaStorageForMock;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.distributor.api.AttributionSnapshotFacade;
import com.ld.dms.distributor.api.AttributionSnapshotFacade.AttributionNode;
import com.ld.dms.distributor.api.DistributorUpgradeFacade;
import com.ld.dms.distributor.application.portal.DistributorAuthService;
import com.ld.dms.distributor.application.portal.DistributorChangePasswordCommand;
import com.ld.dms.distributor.application.portal.DistributorLoginCommand;
import com.ld.dms.distributor.application.portal.DistributorLoginResult;
import com.ld.dms.distributor.application.portal.DistributorRegisterCommand;
import com.ld.dms.distributor.application.portal.DistributorRegisterResult;
import com.ld.dms.distributor.application.tenant.CreateDistributorCommand;
import com.ld.dms.distributor.application.tenant.DistributorDetailView;
import com.ld.dms.distributor.application.tenant.RejectDistributorCommand;
import com.ld.dms.distributor.application.tenant.ResetDistributorPasswordCommand;
import com.ld.dms.distributor.application.tenant.TenantDistributorService;
import com.ld.dms.distributor.application.tier.CreateTierCommand;
import com.ld.dms.distributor.application.tier.TenantTierService;
import com.ld.dms.distributor.application.tier.TierView;
import com.ld.dms.distributor.application.tree.DistributorTreeService;
import com.ld.dms.distributor.application.tree.ReparentCommand;
import com.ld.dms.distributor.application.tree.ReparentResultView;
import com.ld.dms.distributor.application.tree.TerminateDistributorCommand;
import com.ld.dms.distributor.application.tree.TerminateResultView;
import com.ld.dms.distributor.domain.DistributorEntity;
import com.ld.dms.distributor.domain.DistributorStatus;
import com.ld.dms.distributor.domain.TierChangeLogEntity;
import com.ld.dms.distributor.domain.TierChangeType;
import com.ld.dms.distributor.infrastructure.mapper.DistributorMapper;
import com.ld.dms.distributor.infrastructure.mapper.TierChangeLogMapper;
import com.ld.dms.tenant.api.TenantSettingSnapshot;
import com.ld.dms.tenant.application.platform.CreateTenantCommand;
import com.ld.dms.tenant.application.platform.PlatformTenantService;
import com.ld.dms.tenant.application.platform.TenantProvisionResult;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 分销商模块真实 MySQL 8.0 + Redis 端到端集成测试。
 * 由 {@code make verify-integration} 触发（依赖 {@code make demo-up} 拉起的本地容器）。
 */
@Tag("integration")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class DistributorMysqlRedisIntegrationTest {

    private static final long OPERATOR_ID = 1L;
    private static final String CLIENT_IP = "127.0.0.1";
    private static final String PASSWORD = "InitPass1";

    @Autowired
    private PlatformTenantService platformTenantService;

    @Autowired
    private DistributorAuthService distributorAuthService;

    @Autowired
    private TenantDistributorService tenantDistributorService;

    @Autowired
    private DistributorTreeService distributorTreeService;

    @Autowired
    private TenantTierService tenantTierService;

    @Autowired
    private DistributorUpgradeFacade distributorUpgradeFacade;

    @Autowired
    private AttributionSnapshotFacade attributionSnapshotFacade;

    @Autowired
    private DistributorMapper distributorMapper;

    @Autowired
    private TierChangeLogMapper tierChangeLogMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private StringRedisTemplate redisTemplate;

    private final List<Long> createdTenantIds = new ArrayList<>();
    private final Map<Long, String> tenantCodes = new HashMap<>();
    private SaTokenContext previousSaTokenContext;

    @BeforeEach
    void setUp() {
        previousSaTokenContext = SaManager.getSaTokenContext();
        SaManager.setSaTokenContext(new SaTokenContextForThreadLocal());
        SaTokenContextForThreadLocalStaff.setModelBox(
                new SaRequestForMock(), new SaResponseForMock(), new SaStorageForMock());
    }

    @AfterEach
    void cleanUp() {
        SaTokenContextForThreadLocalStaff.clearModelBox();
        SaManager.setSaTokenContext(previousSaTokenContext);
        TenantContext.clear();
        for (Long tenantId : createdTenantIds) {
            jdbcTemplate.update("DELETE FROM dst_tier_change_log WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM dst_reparent_log WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM dst_distributor WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM dst_tier WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM cmn_event_consume_log WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM cmn_outbox_event WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM tnt_user_role WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM tnt_user WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM tnt_role WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM tnt_tenant_setting WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM tnt_tenant WHERE id = ?", tenantId);
            redisTemplate.delete(List.of(
                    "dms:iam:tenant:id:" + tenantId,
                    "dms:iam:tenant:code:" + tenantCodes.getOrDefault(tenantId, ""),
                    "dms:iam:tenant:setting:" + tenantId));
        }
        createdTenantIds.clear();
        tenantCodes.clear();
    }

    @Test
    void registerManualApproveLoginAndPasswordLifecycle() {
        String suffix = uniqueSuffix();
        long tenantId = createTenant("A_" + suffix, false);
        String tenantCode = tenantCodes.get(tenantId);
        TenantContext.runInTenant(tenantId, () -> tenantTierService.createTier(
                new CreateTierCommand("T1", "一级", 1, null)));

        String mobile = "1380000" + uniqueDigits4();
        DistributorRegisterResult pending = distributorAuthService.register(
                new DistributorRegisterCommand(tenantCode, mobile, PASSWORD, "nick", null), CLIENT_IP);
        assertThat(pending.status()).isEqualTo(DistributorStatus.PENDING);

        assertBusinessError(() -> distributorAuthService.login(
                        new DistributorLoginCommand(tenantCode, mobile, PASSWORD), CLIENT_IP),
                ErrorCode.DISTRIBUTOR_PENDING);
        assertBusinessError(() -> distributorAuthService.login(
                        new DistributorLoginCommand(tenantCode, "13999999999", PASSWORD), CLIENT_IP),
                ErrorCode.INVALID_CREDENTIALS);
        assertBusinessError(() -> distributorAuthService.login(
                        new DistributorLoginCommand(tenantCode, mobile, "WrongPass1"), CLIENT_IP),
                ErrorCode.INVALID_CREDENTIALS);
        assertThat(IamStpKit.DISTRIBUTOR.isLogin(pending.distributorId())).isFalse();

        long distributorId = pending.distributorId();
        DistributorDetailView approved = inTenant(tenantId, () ->
                tenantDistributorService.approve(distributorId, OPERATOR_ID, CLIENT_IP));
        assertThat(approved.status()).isEqualTo(DistributorStatus.ACTIVE);
        assertThat(approved.tierLevel()).isEqualTo(1);

        DistributorLoginResult login = distributorAuthService.login(
                new DistributorLoginCommand(tenantCode, mobile, PASSWORD), CLIENT_IP);
        assertThat(login.token()).isNotBlank();
        assertThat(login.distributorId()).isEqualTo(distributorId);
        assertThat(IamStpKit.DISTRIBUTOR.isLogin(distributorId)).isTrue();
        assertThat(IamStpKit.DISTRIBUTOR.getTokenSessionByToken(login.token(), false)
                .get(IamStpKit.SESSION_TENANT_ID)).isEqualTo(tenantId);

        inTenant(tenantId, () -> {
            distributorAuthService.changePassword(distributorId,
                    new DistributorChangePasswordCommand(PASSWORD, "ChangedPass2"), CLIENT_IP);
            return null;
        });
        assertThat(IamStpKit.DISTRIBUTOR.getLoginIdByToken(login.token())).isNull();
        assertThat(IamStpKit.DISTRIBUTOR.isLogin(distributorId)).isFalse();
        assertBusinessError(() -> distributorAuthService.login(
                new DistributorLoginCommand(tenantCode, mobile, PASSWORD), CLIENT_IP), ErrorCode.INVALID_CREDENTIALS);

        DistributorLoginResult relogin = distributorAuthService.login(
                new DistributorLoginCommand(tenantCode, mobile, "ChangedPass2"), CLIENT_IP);
        assertThat(relogin.token()).isNotBlank();

        inTenant(tenantId, () -> {
            tenantDistributorService.resetPassword(distributorId,
                    new ResetDistributorPasswordCommand("ResetPass3"), OPERATOR_ID, CLIENT_IP);
            return null;
        });
        assertThat(IamStpKit.DISTRIBUTOR.getLoginIdByToken(relogin.token())).isNull();
        assertBusinessError(() -> distributorAuthService.login(
                new DistributorLoginCommand(tenantCode, mobile, "ChangedPass2"), CLIENT_IP), ErrorCode.INVALID_CREDENTIALS);
        assertThat(distributorAuthService.login(
                new DistributorLoginCommand(tenantCode, mobile, "ResetPass3"), CLIENT_IP).token()).isNotBlank();

        DistributorLoginResult logoutLogin = distributorAuthService.login(
                new DistributorLoginCommand(tenantCode, mobile, "ResetPass3"), CLIENT_IP);
        distributorAuthService.logout(distributorId);
        assertThat(IamStpKit.DISTRIBUTOR.getLoginIdByToken(logoutLogin.token())).isNull();
    }

    @Test
    void rejectedDistributorIsAntiEnumeratedAndCanResubmit() {
        String suffix = uniqueSuffix();
        long tenantId = createTenant("R_" + suffix, false);
        String tenantCode = tenantCodes.get(tenantId);
        String mobile = "1370000" + uniqueDigits4();

        DistributorRegisterResult first = distributorAuthService.register(
                new DistributorRegisterCommand(tenantCode, mobile, PASSWORD, "first", null), CLIENT_IP);
        inTenant(tenantId, () -> tenantDistributorService.reject(
                first.distributorId(), new RejectDistributorCommand("资料不完整"), OPERATOR_ID, CLIENT_IP));

        assertBusinessError(() -> distributorAuthService.login(
                new DistributorLoginCommand(tenantCode, mobile, "WrongPass1"), CLIENT_IP),
                ErrorCode.INVALID_CREDENTIALS);
        assertThatThrownBy(() -> distributorAuthService.login(
                new DistributorLoginCommand(tenantCode, mobile, PASSWORD), CLIENT_IP))
                .isInstanceOfSatisfying(BusinessException.class, ex -> {
                    assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.DISTRIBUTOR_REJECTED);
                    assertThat(ex.getMessage()).contains("资料不完整");
                });
        assertThat(IamStpKit.DISTRIBUTOR.isLogin(first.distributorId())).isFalse();

        DistributorRegisterResult resubmitted = distributorAuthService.register(
                new DistributorRegisterCommand(tenantCode, mobile, "NewPass1", "second", null), CLIENT_IP);
        assertThat(resubmitted.distributorId()).isEqualTo(first.distributorId());
        assertThat(resubmitted.distributorNo()).isEqualTo(first.distributorNo());
        assertThat(resubmitted.status()).isEqualTo(DistributorStatus.PENDING);

        inTenant(tenantId, () -> tenantDistributorService.approve(
                first.distributorId(), OPERATOR_ID, CLIENT_IP));
        assertThat(distributorAuthService.login(
                new DistributorLoginCommand(tenantCode, mobile, "NewPass1"), CLIENT_IP).token()).isNotBlank();
    }

    @Test
    void autoApproveRegisterActivatesImmediatelyWithLowestTier() {
        String suffix = uniqueSuffix();
        long tenantId = createTenant("AU_" + suffix, true);
        String tenantCode = tenantCodes.get(tenantId);
        inTenant(tenantId, () -> tenantTierService.createTier(new CreateTierCommand("T2", "二级", 2, null)));
        TierView lowest = inTenant(tenantId, () -> tenantTierService.createTier(
                new CreateTierCommand("T1", "一级", 1, null)));
        String mobile = "1360000" + uniqueDigits4();

        DistributorRegisterResult result = distributorAuthService.register(
                new DistributorRegisterCommand(tenantCode, mobile, PASSWORD, "auto", null), CLIENT_IP);

        assertThat(result.status()).isEqualTo(DistributorStatus.ACTIVE);
        DistributorEntity saved = inTenant(tenantId, () -> distributorMapper.selectById(result.distributorId()));
        assertThat(saved.getTierId()).isEqualTo(lowest.id());
        assertThat(saved.getTierLevel()).isEqualTo(1);
        assertThat(saved.getParentId()).isZero();
        assertThat(saved.getAncestorPath()).isEqualTo("/0/");
        assertThat(distributorAuthService.login(
                new DistributorLoginCommand(tenantCode, mobile, PASSWORD), CLIENT_IP).token()).isNotBlank();
    }

    @Test
    void crossTenantIsolationForTiersAndDistributors() {
        String suffix = uniqueSuffix();
        long tenantA = createTenant("ISA_" + suffix, false);
        long tenantB = createTenant("ISB_" + suffix, false);

        TierView tierA = inTenant(tenantA, () -> tenantTierService.createTier(new CreateTierCommand("T1", "A级", 1, null)));
        TierView tierB = inTenant(tenantB, () -> tenantTierService.createTier(new CreateTierCommand("T1", "B级", 1, null)));
        DistributorDetailView distA = inTenant(tenantA, () -> tenantDistributorService.createDistributor(
                new CreateDistributorCommand("13500000001", PASSWORD, "A", null, tierA.id()), OPERATOR_ID, CLIENT_IP));

        assertBusinessError(() -> inTenant(tenantB, () -> tenantTierService.getTier(tierA.id())), ErrorCode.NOT_FOUND);
        assertBusinessError(() -> inTenant(tenantB, () -> tenantDistributorService.getDistributor(distA.id())),
                ErrorCode.NOT_FOUND);
        assertBusinessError(() -> inTenant(tenantB, () -> tenantDistributorService.approve(distA.id(), OPERATOR_ID, CLIENT_IP)),
                ErrorCode.NOT_FOUND);

        List<TierView> tiersInB = inTenant(tenantB, () -> tenantTierService.listTiers());
        assertThat(tiersInB).extracting(TierView::id).containsExactly(tierB.id());
        assertThat(inTenant(tenantA, () -> tenantTierService.listTiers()))
                .extracting(TierView::id).containsExactly(tierA.id());
        assertThat(inTenant(tenantB, () -> tenantDistributorService.listDistributors(null)).total()).isZero();
        assertThat(inTenant(tenantA, () -> tenantDistributorService.listDistributors(null)).total()).isEqualTo(1);

        // 同一手机号在不同租户互不冲突
        DistributorDetailView distB = inTenant(tenantB, () -> tenantDistributorService.createDistributor(
                new CreateDistributorCommand("13500000001", PASSWORD, "B", null, tierB.id()), OPERATOR_ID, CLIENT_IP));
        assertThat(distB.id()).isNotEqualTo(distA.id());

        assertThatThrownBy(() -> tenantTierService.listTiers()).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void reparentAndTerminateMaintainTreePathsDepthAndDirectActiveCount() {
        String suffix = uniqueSuffix();
        long tenantId = createTenant("TR_" + suffix, false);
        TierView tier = inTenant(tenantId, () -> tenantTierService.createTier(new CreateTierCommand("T1", "一级", 1, null)));

        DistributorDetailView p = createDist(tenantId, "13400000001", null, tier.id());
        DistributorDetailView x = createDist(tenantId, "13400000002", p.id(), tier.id());
        DistributorDetailView y = createDist(tenantId, "13400000003", x.id(), tier.id());
        DistributorDetailView z = createDist(tenantId, "13400000004", x.id(), tier.id());
        DistributorDetailView w = createDist(tenantId, "13400000005", y.id(), tier.id());

        assertThat(count(tenantId, p.id())).isEqualTo(1);
        assertThat(count(tenantId, x.id())).isEqualTo(2);
        assertThat(count(tenantId, y.id())).isEqualTo(1);
        assertThat(node(tenantId, w.id()).getAncestorPath()).isEqualTo("/0/" + p.id() + "/" + x.id() + "/" + y.id() + "/");
        assertThat(node(tenantId, w.id()).getDepth()).isEqualTo(3);

        inTenant(tenantId, () -> tenantDistributorService.freeze(z.id(), "风控", OPERATOR_ID, CLIENT_IP));
        assertThat(count(tenantId, x.id())).isEqualTo(1);

        assertBusinessError(() -> inTenant(tenantId, () -> distributorTreeService.reparent(
                x.id(), new ReparentCommand(w.id(), "成环"), OPERATOR_ID, CLIENT_IP)), ErrorCode.DISTRIBUTOR_TREE_CYCLE);
        assertBusinessError(() -> inTenant(tenantId, () -> distributorTreeService.reparent(
                x.id(), new ReparentCommand(x.id(), "自挂"), OPERATOR_ID, CLIENT_IP)), ErrorCode.DISTRIBUTOR_TREE_CYCLE);

        ReparentResultView moved = inTenant(tenantId, () -> distributorTreeService.reparent(
                y.id(), new ReparentCommand(p.id(), "组织调整"), OPERATOR_ID, CLIENT_IP));
        assertThat(moved.oldParentId()).isEqualTo(x.id());
        assertThat(moved.newParentId()).isEqualTo(p.id());
        assertThat(moved.newAncestorPath()).isEqualTo("/0/" + p.id() + "/");
        assertThat(moved.affectedSubtreeCount()).isEqualTo(2);
        assertThat(node(tenantId, y.id()).getParentId()).isEqualTo(p.id());
        assertThat(node(tenantId, y.id()).getDepth()).isEqualTo(1);
        assertThat(node(tenantId, w.id()).getAncestorPath()).isEqualTo("/0/" + p.id() + "/" + y.id() + "/");
        assertThat(node(tenantId, w.id()).getDepth()).isEqualTo(2);
        assertThat(count(tenantId, x.id())).isZero();
        assertThat(count(tenantId, p.id())).isEqualTo(2);

        ReparentResultView back = inTenant(tenantId, () -> distributorTreeService.reparent(
                y.id(), new ReparentCommand(x.id(), "回退"), OPERATOR_ID, CLIENT_IP));
        assertThat(back.newAncestorPath()).isEqualTo("/0/" + p.id() + "/" + x.id() + "/");
        assertThat(node(tenantId, y.id()).getDepth()).isEqualTo(2);
        assertThat(node(tenantId, w.id()).getDepth()).isEqualTo(3);
        assertThat(count(tenantId, x.id())).isEqualTo(1);
        assertThat(count(tenantId, p.id())).isEqualTo(1);

        TerminateResultView terminated = inTenant(tenantId, () -> distributorTreeService.terminate(
                x.id(), new TerminateDistributorCommand("违规清退", true), OPERATOR_ID, CLIENT_IP));
        assertThat(terminated.promotedChildCount()).isEqualTo(2);
        assertThat(terminated.promotedToParentId()).isEqualTo(p.id());
        assertThat(node(tenantId, x.id()).getStatus()).isEqualTo(DistributorStatus.TERMINATED);
        assertThat(count(tenantId, x.id())).isZero();
        assertThat(node(tenantId, y.id()).getParentId()).isEqualTo(p.id());
        assertThat(node(tenantId, y.id()).getAncestorPath()).isEqualTo("/0/" + p.id() + "/");
        assertThat(node(tenantId, y.id()).getDepth()).isEqualTo(1);
        assertThat(node(tenantId, z.id()).getParentId()).isEqualTo(p.id());
        assertThat(node(tenantId, z.id()).getAncestorPath()).isEqualTo("/0/" + p.id() + "/");
        assertThat(node(tenantId, z.id()).getStatus()).isEqualTo(DistributorStatus.FROZEN);
        assertThat(node(tenantId, w.id()).getAncestorPath()).isEqualTo("/0/" + p.id() + "/" + y.id() + "/");
        assertThat(node(tenantId, w.id()).getDepth()).isEqualTo(2);
        // 清退 ACTIVE 的 X（-1）并上移 ACTIVE 的 Y（+1），P 的直推有效数守恒为 1（Y）
        assertThat(count(tenantId, p.id())).isEqualTo(1);

        Integer promotedLogs = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM dst_reparent_log WHERE tenant_id = ? AND old_parent_id = ? AND reason LIKE ?",
                Integer.class, tenantId, x.id(), "上级分销商清退自动上移%");
        assertThat(promotedLogs).isEqualTo(2);
    }

    @Test
    void attributionSnapshotReturnsFullChainAndPropagatesFrozenStatus() {
        String suffix = uniqueSuffix();
        long tenantId = createTenant("AT_" + suffix, false);
        long otherTenantId = createTenant("AT2_" + suffix, false);
        TierView t1 = inTenant(tenantId, () -> tenantTierService.createTier(new CreateTierCommand("T1", "一级", 1, null)));
        TierView t2 = inTenant(tenantId, () -> tenantTierService.createTier(new CreateTierCommand("T2", "二级", 2, null)));
        TierView t3 = inTenant(tenantId, () -> tenantTierService.createTier(new CreateTierCommand("T3", "三级", 3, null)));

        DistributorDetailView a = createDist(tenantId, "13300000001", null, t1.id());
        DistributorDetailView b = createDist(tenantId, "13300000002", a.id(), t2.id());
        DistributorDetailView c = createDist(tenantId, "13300000003", b.id(), t3.id());
        DistributorDetailView d = createDist(tenantId, "13300000004", c.id(), t1.id());
        inTenant(tenantId, () -> tenantDistributorService.freeze(b.id(), "风控", OPERATOR_ID, CLIENT_IP));

        List<AttributionNode> chain = attributionSnapshotFacade.snapshotChain(tenantId, d.id());

        assertThat(chain).hasSize(4);
        assertThat(chain.get(0)).isEqualTo(new AttributionNode(d.id(), 0, t1.id(), 1, DistributorStatus.ACTIVE));
        assertThat(chain.get(1)).isEqualTo(new AttributionNode(c.id(), 1, t3.id(), 3, DistributorStatus.ACTIVE));
        assertThat(chain.get(2)).isEqualTo(new AttributionNode(b.id(), 2, t2.id(), 2, DistributorStatus.FROZEN));
        assertThat(chain.get(3)).isEqualTo(new AttributionNode(a.id(), 3, t1.id(), 1, DistributorStatus.ACTIVE));

        assertBusinessError(() -> attributionSnapshotFacade.snapshotChain(tenantId, b.id()),
                ErrorCode.DISTRIBUTOR_NOT_ACTIVE);
        assertBusinessError(() -> attributionSnapshotFacade.snapshotChain(tenantId, 999999999L), ErrorCode.NOT_FOUND);
        assertBusinessError(() -> attributionSnapshotFacade.snapshotChain(otherTenantId, d.id()), ErrorCode.NOT_FOUND);
        assertThat(TenantContext.getTenantId()).isNull();
    }

    @Test
    void orderSettlementConsumeIsIdempotentAndAutoUpgradesToHighestMatchedTier() {
        String suffix = uniqueSuffix();
        long tenantId = createTenant("UP_" + suffix, false);
        TierView t1 = inTenant(tenantId, () -> tenantTierService.createTier(new CreateTierCommand("T1", "一级", 1, null)));
        inTenant(tenantId, () -> tenantTierService.createTier(
                new CreateTierCommand("T2", "二级", 2, "{\"matchMode\":\"ALL\",\"minSettledSalesAmount\":10000}")));
        TierView t3 = inTenant(tenantId, () -> tenantTierService.createTier(
                new CreateTierCommand("T3", "三级", 3, "{\"matchMode\":\"ALL\",\"minSettledSalesAmount\":50000}")));
        inTenant(tenantId, () -> tenantTierService.createTier(
                new CreateTierCommand("T4", "四级", 4, "{\"matchMode\":\"ALL\",\"minSettledSalesAmount\":100000}")));
        DistributorDetailView dist = createDist(tenantId, "13200000001", null, t1.id());
        long orderId = System.currentTimeMillis() * 1000 + 1;

        distributorUpgradeFacade.onOrderSettled(tenantId, orderId, dist.id(), 60000L);

        DistributorEntity afterFirst = node(tenantId, dist.id());
        assertThat(afterFirst.getSettledSalesAmount()).isEqualTo(60000L);
        assertThat(afterFirst.getSettledOrderCount()).isEqualTo(1);
        assertThat(afterFirst.getTierId()).isEqualTo(t3.id());
        assertThat(afterFirst.getTierLevel()).isEqualTo(3);
        List<TierChangeLogEntity> logs = tierLogs(tenantId, dist.id());
        assertThat(logs).hasSize(1);
        assertThat(logs.get(0).getChangeType()).isEqualTo(TierChangeType.AUTO_UPGRADE);
        assertThat(logs.get(0).getOldTierId()).isEqualTo(t1.id());
        assertThat(logs.get(0).getNewTierId()).isEqualTo(t3.id());
        assertThat(logs.get(0).getTriggerOrderId()).isEqualTo(orderId);
        assertThat(logs.get(0).getOperatorId()).isNull();

        // 重复投递同一 orderId 不重复累加、不重复写日志
        distributorUpgradeFacade.onOrderSettled(tenantId, orderId, dist.id(), 60000L);
        DistributorEntity afterDuplicate = node(tenantId, dist.id());
        assertThat(afterDuplicate.getSettledSalesAmount()).isEqualTo(60000L);
        assertThat(afterDuplicate.getSettledOrderCount()).isEqualTo(1);
        assertThat(afterDuplicate.getTierId()).isEqualTo(t3.id());
        assertThat(tierLogs(tenantId, dist.id())).hasSize(1);
        Integer consumeRows = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM cmn_event_consume_log WHERE tenant_id = ? AND consumer_group = ? AND event_key = ?",
                Integer.class, tenantId, "DST_UPGRADE", "ORDER_SETTLED:" + orderId);
        assertThat(consumeRows).isEqualTo(1);

        // 新订单累加但不满足更高等级门槛时不升级
        distributorUpgradeFacade.onOrderSettled(tenantId, orderId + 1, dist.id(), 10000L);
        DistributorEntity afterSecond = node(tenantId, dist.id());
        assertThat(afterSecond.getSettledSalesAmount()).isEqualTo(70000L);
        assertThat(afterSecond.getSettledOrderCount()).isEqualTo(2);
        assertThat(afterSecond.getTierId()).isEqualTo(t3.id());
        assertThat(tierLogs(tenantId, dist.id())).hasSize(1);
    }

    private long createTenant(String codePrefix, boolean autoApprove) {
        String tenantCode = codePrefix;
        String adminUsername = "admin_" + tenantCode.toLowerCase();
        TenantSettingSnapshot setting = new TenantSettingSnapshot(
                0L, autoApprove, false, 7, 2, 0L, 0, 0L);
        TenantProvisionResult result = platformTenantService.createTenant(new CreateTenantCommand(
                tenantCode, "集成测试-" + tenantCode, null, null, adminUsername, PASSWORD, null, setting),
                OPERATOR_ID, CLIENT_IP);
        createdTenantIds.add(result.tenantId());
        tenantCodes.put(result.tenantId(), result.tenantCode());
        return result.tenantId();
    }

    private DistributorDetailView createDist(long tenantId, String mobile, Long parentId, Long tierId) {
        return inTenant(tenantId, () -> tenantDistributorService.createDistributor(
                new CreateDistributorCommand(mobile, PASSWORD, "nick-" + mobile.substring(7), parentId, tierId),
                OPERATOR_ID, CLIENT_IP));
    }

    private DistributorEntity node(long tenantId, long distributorId) {
        return inTenant(tenantId, () -> distributorMapper.selectOne(new QueryWrapper<DistributorEntity>()
                .eq("tenant_id", tenantId)
                .eq("id", distributorId)
                .isNull("deleted_at")));
    }

    private int count(long tenantId, long distributorId) {
        Integer value = node(tenantId, distributorId).getDirectActiveCount();
        return value == null ? 0 : value;
    }

    private List<TierChangeLogEntity> tierLogs(long tenantId, long distributorId) {
        return inTenant(tenantId, () -> tierChangeLogMapper.selectList(new QueryWrapper<TierChangeLogEntity>()
                .eq("tenant_id", tenantId)
                .eq("distributor_id", distributorId)));
    }

    private static <T> T inTenant(long tenantId, Supplier<T> action) {
        return TenantContext.runInTenant(tenantId, action);
    }

    private static void assertBusinessError(org.assertj.core.api.ThrowableAssert.ThrowingCallable action,
                                            ErrorCode expected) {
        assertThatThrownBy(action)
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(expected));
    }

    private static String uniqueSuffix() {
        String raw = Long.toString(System.nanoTime(), 36).toUpperCase();
        return raw.length() > 12 ? raw.substring(raw.length() - 12) : raw;
    }

    private static String uniqueDigits4() {
        return String.format("%04d", Math.floorMod(System.nanoTime(), 10_000L));
    }
}
