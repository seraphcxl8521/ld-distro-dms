package com.ld.dms.distributor.application.tier;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.AbstractWrapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.distributor.domain.DistributorEntity;
import com.ld.dms.distributor.domain.TierEntity;
import com.ld.dms.distributor.domain.UpgradeRule;
import com.ld.dms.distributor.infrastructure.mapper.DistributorMapper;
import com.ld.dms.distributor.infrastructure.mapper.TierMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TenantTierServiceTest {

    private static final long TENANT_ID = 31L;

    private TierMapper tierMapper;
    private DistributorMapper distributorMapper;
    private TenantTierService service;

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, TierEntity.class);
        TableInfoHelper.initTableInfo(assistant, DistributorEntity.class);
    }

    @BeforeEach
    void setUp() {
        TenantContext.setTenantId(TENANT_ID);
        tierMapper = mock(TierMapper.class);
        distributorMapper = mock(DistributorMapper.class);
        service = new TenantTierService(tierMapper, distributorMapper);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void listTiersReturnsOnlyActiveTiersOrderedByLevel() {
        when(tierMapper.selectList(any())).thenReturn(List.of(tier(1L, "GOLD", "金牌", 3), tier(2L, "SILVER", "银牌", 2)));

        List<TierView> tiers = service.listTiers();

        assertThat(tiers).extracting(TierView::tierCode).containsExactly("GOLD", "SILVER");
        assertThat(tiers.get(0).upgradeRule().matchMode()).isEqualTo(UpgradeRule.MatchMode.ALL);
        ArgumentCaptor<LambdaQueryWrapper<TierEntity>> captor = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(tierMapper).selectList(captor.capture());
        String sql = captor.getValue().getSqlSegment();
        assertThat(sql).contains("tenant_id").contains("deleted_at IS NULL").contains("ORDER BY tier_level ASC");
        assertThat(captor.getValue().getParamNameValuePairs()).containsValues(TENANT_ID);
    }

    @Test
    void getTierThrowsNotFoundWhenMissing() {
        when(tierMapper.selectOne(any())).thenReturn(null);

        assertBusinessError(() -> service.getTier(404L), ErrorCode.NOT_FOUND);
    }

    @Test
    void createTierNormalizesCodeSerializesRuleAndInserts() {
        when(tierMapper.selectCount(any())).thenReturn(0L);
        doAnswer(invocation -> {
            invocation.<TierEntity>getArgument(0).setId(50L);
            return 1;
        }).when(tierMapper).insert(any(TierEntity.class));

        TierView view = service.createTier(new CreateTierCommand(
                " gold ", " 金牌 ", 3,
                "{\"matchMode\":\"ANY\",\"minSettledSalesAmount\":100000,\"minSettledOrderCount\":5}"));

        ArgumentCaptor<TierEntity> captor = ArgumentCaptor.forClass(TierEntity.class);
        verify(tierMapper).insert(captor.capture());
        TierEntity inserted = captor.getValue();
        assertThat(inserted.getTenantId()).isEqualTo(TENANT_ID);
        assertThat(inserted.getTierCode()).isEqualTo("GOLD");
        assertThat(inserted.getTierName()).isEqualTo("金牌");
        assertThat(inserted.getTierLevel()).isEqualTo(3);
        assertThat(inserted.getDeletedAt()).isNull();
        assertThat(inserted.getDeleteToken()).isZero();
        assertThat(inserted.getUpgradeRuleJson()).contains("\"matchMode\":\"ANY\"").contains("\"minSettledOrderCount\":5");
        assertThat(view.id()).isEqualTo(50L);
        assertThat(view.tierCode()).isEqualTo("GOLD");
        assertThat(view.upgradeRule()).isEqualTo(new UpgradeRule(UpgradeRule.MatchMode.ANY, 100000L, 5, null));
    }

    @Test
    void createTierRejectsDuplicateCodeOrLevel() {
        when(tierMapper.selectCount(any())).thenReturn(1L, 0L);

        assertBusinessError(() -> service.createTier(new CreateTierCommand("GOLD", "金牌", 3, null)), ErrorCode.CONFLICT);
        verify(tierMapper, never()).insert(any(TierEntity.class));

        when(tierMapper.selectCount(any())).thenReturn(0L, 1L);
        assertBusinessError(() -> service.createTier(new CreateTierCommand("PLATINUM", "铂金", 3, null)), ErrorCode.CONFLICT);
        verify(tierMapper, never()).insert(any(TierEntity.class));
    }

    @Test
    void createTierRejectsInvalidInputAndRuleJson() {
        assertBusinessError(() -> service.createTier(new CreateTierCommand(" ", "金牌", 1, null)), ErrorCode.BAD_REQUEST);
        assertBusinessError(() -> service.createTier(new CreateTierCommand("GOLD", null, 1, null)), ErrorCode.BAD_REQUEST);
        assertBusinessError(() -> service.createTier(new CreateTierCommand("GOLD", "金牌", 0, null)), ErrorCode.BAD_REQUEST);
        assertBusinessError(() -> service.createTier(new CreateTierCommand("GOLD", "金牌", 1, "{bad")), ErrorCode.BAD_REQUEST);
        assertBusinessError(() -> service.createTier(new CreateTierCommand(
                "GOLD", "金牌", 1, "{\"matchMode\":\"UNKNOWN\"}")), ErrorCode.BAD_REQUEST);
        verify(tierMapper, never()).insert(any(TierEntity.class));
    }

    @Test
    void updateTierSyncsDistributorTierLevelWhenLevelChanges() {
        TierEntity existing = tier(7L, "GOLD", "金牌", 3);
        when(tierMapper.selectOne(any())).thenReturn(existing);
        when(tierMapper.selectCount(any())).thenReturn(0L);

        TierView view = service.updateTier(7L, new UpdateTierCommand("gold", "金牌Plus", 5, null));

        assertThat(view.tierLevel()).isEqualTo(5);
        assertThat(view.tierName()).isEqualTo("金牌Plus");
        verify(tierMapper).update(any(TierEntity.class), any());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<AbstractWrapper<DistributorEntity, ?, ?>> captor = ArgumentCaptor.forClass(AbstractWrapper.class);
        verify(distributorMapper).update(isNull(), captor.capture());
        LambdaUpdateWrapper<DistributorEntity> wrapper = (LambdaUpdateWrapper<DistributorEntity>) (Object) captor.getValue();
        String sqlSet = wrapper.getSqlSet();
        assertThat(sqlSet).contains("tier_level=");
        assertThat(wrapper.getSqlSegment()).contains("tenant_id").contains("tier_id").contains("deleted_at IS NULL");
        Map<String, Object> params = wrapper.getParamNameValuePairs();
        assertThat(params).containsValues(TENANT_ID, 7L, 5);
    }

    @Test
    void updateTierKeepsDistributorsUntouchedWhenLevelUnchanged() {
        when(tierMapper.selectOne(any())).thenReturn(tier(7L, "GOLD", "金牌", 3));
        when(tierMapper.selectCount(any())).thenReturn(0L);

        service.updateTier(7L, new UpdateTierCommand("GOLD", "金牌新名", 3,
                "{\"minDirectActiveCount\":2}"));

        verify(tierMapper).update(any(TierEntity.class), any());
        verify(distributorMapper, never()).update(any(), any());
    }

    @Test
    void updateTierRejectsMissingDuplicateAndInvalidRule() {
        when(tierMapper.selectOne(any())).thenReturn(null);
        assertBusinessError(() -> service.updateTier(404L, new UpdateTierCommand("GOLD", "金牌", 3, null)),
                ErrorCode.NOT_FOUND);

        when(tierMapper.selectOne(any())).thenReturn(tier(7L, "GOLD", "金牌", 3));
        when(tierMapper.selectCount(any())).thenReturn(1L, 0L);
        assertBusinessError(() -> service.updateTier(7L, new UpdateTierCommand("SILVER", "金牌", 3, null)),
                ErrorCode.CONFLICT);
        when(tierMapper.selectCount(any())).thenReturn(0L, 1L);
        assertBusinessError(() -> service.updateTier(7L, new UpdateTierCommand("GOLD", "金牌", 9, null)),
                ErrorCode.CONFLICT);
        assertBusinessError(() -> service.updateTier(7L, new UpdateTierCommand("GOLD", "金牌", 3, "not-json")),
                ErrorCode.BAD_REQUEST);
        verify(tierMapper, never()).update(any(), any());
        verify(distributorMapper, never()).update(any(), any());
    }

    @Test
    void deleteTierRejectedWhenActiveDistributorsReferenceIt() {
        when(tierMapper.selectOne(any())).thenReturn(tier(7L, "GOLD", "金牌", 3));
        when(distributorMapper.selectCount(any())).thenReturn(2L);

        assertThatThrownBy(() -> service.deleteTier(7L))
                .isInstanceOf(BusinessException.class)
                .hasMessage("该等级下仍存在分销商，禁止删除")
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.CONFLICT);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<AbstractWrapper<DistributorEntity, ?, ?>> captor = ArgumentCaptor.forClass(AbstractWrapper.class);
        verify(distributorMapper).selectCount(captor.capture());
        assertThat(captor.getValue().getSqlSegment()).contains("tier_id").contains("deleted_at IS NULL");
        assertThat(captor.getValue().getParamNameValuePairs()).containsValues(TENANT_ID, 7L);
        verify(tierMapper, never()).update(any(), any());
    }

    @Test
    void deleteTierSoftDeletesWhenNoDistributorsBound() {
        when(tierMapper.selectOne(any())).thenReturn(tier(7L, "GOLD", "金牌", 3));
        when(distributorMapper.selectCount(any())).thenReturn(0L);

        service.deleteTier(7L);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<AbstractWrapper<TierEntity, ?, ?>> captor = ArgumentCaptor.forClass(AbstractWrapper.class);
        verify(tierMapper).update(isNull(), captor.capture());
        LambdaUpdateWrapper<TierEntity> wrapper = (LambdaUpdateWrapper<TierEntity>) (Object) captor.getValue();
        assertThat(wrapper.getSqlSet()).contains("deleted_at=").contains("delete_token=");
        assertThat(wrapper.getSqlSegment()).contains("tenant_id").contains("id").contains("deleted_at IS NULL");
        assertThat(wrapper.getParamNameValuePairs().values())
                .anyMatch(v -> v instanceof LocalDateTime)
                .contains(7L);
    }

    @Test
    void deleteTierThrowsNotFoundWhenMissing() {
        when(tierMapper.selectOne(any())).thenReturn(null);

        assertBusinessError(() -> service.deleteTier(404L), ErrorCode.NOT_FOUND);
        verify(distributorMapper, never()).selectCount(any());
        verify(tierMapper, never()).update(any(), any());
    }

    private static TierEntity tier(long id, String code, String name, int level) {
        TierEntity tier = new TierEntity();
        tier.setId(id);
        tier.setTenantId(TENANT_ID);
        tier.setTierCode(code);
        tier.setTierName(name);
        tier.setTierLevel(level);
        return tier;
    }

    private static void assertBusinessError(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, ErrorCode expected) {
        assertThatThrownBy(call)
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(expected);
    }
}
