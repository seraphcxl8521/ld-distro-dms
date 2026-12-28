package com.ld.dms.settlement.application.facade;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.ld.dms.common.money.Money;
import com.ld.dms.distributor.api.DistributorStatusFacade;
import com.ld.dms.settlement.api.SettlementAccountSnapshot;
import com.ld.dms.settlement.application.account.SettlementAccountLockHelper;
import com.ld.dms.settlement.application.account.SettlementAccountService;
import com.ld.dms.settlement.domain.SettlementAccountEntity;
import com.ld.dms.settlement.domain.SettlementAccountStatus;
import com.ld.dms.settlement.infrastructure.mapper.SettlementAccountMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SettlementAccountFacadeImplTest {

    private static final long TENANT_ID = 42L;
    private static final long DISTRIBUTOR_ID = 7L;

    private SettlementAccountMapper accountMapper;
    private SettlementAccountFacadeImpl facade;

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, SettlementAccountEntity.class);
    }

    @BeforeEach
    void setUp() {
        accountMapper = mock(SettlementAccountMapper.class);
        RedissonClient redissonClient = mock(RedissonClient.class);
        when(redissonClient.getLock(anyString())).thenReturn(mock(RLock.class));
        SettlementAccountLockHelper lockHelper = new SettlementAccountLockHelper(redissonClient, 2000L, 15000L);
        DistributorStatusFacade distributorStatusFacade = mock(DistributorStatusFacade.class);
        SettlementAccountService service = new SettlementAccountService(
                accountMapper, lockHelper, distributorStatusFacade);
        facade = new SettlementAccountFacadeImpl(service);
    }

    @Test
    void snapshotDefaultsToZeroBucketsWithoutWritesWhenAccountMissing() {
        when(accountMapper.selectOne(any())).thenReturn(null);

        SettlementAccountSnapshot snapshot = facade.getAccountSnapshot(TENANT_ID, DISTRIBUTOR_ID);

        assertThat(snapshot).isEqualTo(new SettlementAccountSnapshot(
                TENANT_ID, DISTRIBUTOR_ID, 0L, 0L, 0L, 0L, "NORMAL"));
        assertThat(snapshot.hasAnyUnsettledBalance()).isFalse();
        assertThat(snapshot.hasPendingWithdraw()).isFalse();
        assertThat(facade.withdrawableAmount(TENANT_ID, DISTRIBUTOR_ID)).isEqualTo(Money.ZERO);
        assertThat(facade.hasArrears(TENANT_ID, DISTRIBUTOR_ID)).isFalse();
        verify(accountMapper, never()).insert(any(SettlementAccountEntity.class));
        verify(accountMapper, never()).updateById(any(SettlementAccountEntity.class));
    }

    @Test
    void withdrawableAmountReturnsAccountBucketAsMoney() {
        when(accountMapper.selectOne(any())).thenReturn(account(100L, 250L, 50L, 30L));

        assertThat(facade.withdrawableAmount(TENANT_ID, DISTRIBUTOR_ID)).isEqualTo(Money.ofCents(250L));
    }

    @Test
    void hasArrearsReflectsArrearsBucket() {
        when(accountMapper.selectOne(any())).thenReturn(account(0L, 0L, 0L, 1L));
        assertThat(facade.hasArrears(TENANT_ID, DISTRIBUTOR_ID)).isTrue();

        when(accountMapper.selectOne(any())).thenReturn(account(0L, 0L, 0L, 0L));
        assertThat(facade.hasArrears(TENANT_ID, DISTRIBUTOR_ID)).isFalse();
    }

    @Test
    void snapshotExposesUnsettledAndPendingWithdrawFlags() {
        when(accountMapper.selectOne(any())).thenReturn(account(0L, 0L, 0L, 0L));
        assertThat(facade.getAccountSnapshot(TENANT_ID, DISTRIBUTOR_ID).hasAnyUnsettledBalance()).isFalse();
        assertThat(facade.getAccountSnapshot(TENANT_ID, DISTRIBUTOR_ID).hasPendingWithdraw()).isFalse();

        when(accountMapper.selectOne(any())).thenReturn(account(0L, 0L, 50L, 0L));
        SettlementAccountSnapshot pendingOnly = facade.getAccountSnapshot(TENANT_ID, DISTRIBUTOR_ID);
        assertThat(pendingOnly.hasPendingWithdraw()).isTrue();
        assertThat(pendingOnly.hasAnyUnsettledBalance()).isFalse();

        when(accountMapper.selectOne(any())).thenReturn(account(10L, 0L, 0L, 0L));
        SettlementAccountSnapshot frozenOnly = facade.getAccountSnapshot(TENANT_ID, DISTRIBUTOR_ID);
        assertThat(frozenOnly.hasAnyUnsettledBalance()).isTrue();
        assertThat(frozenOnly.hasPendingWithdraw()).isFalse();

        when(accountMapper.selectOne(any())).thenReturn(account(0L, 5L, 0L, 0L));
        assertThat(facade.getAccountSnapshot(TENANT_ID, DISTRIBUTOR_ID).hasAnyUnsettledBalance()).isTrue();

        when(accountMapper.selectOne(any())).thenReturn(account(0L, 0L, 0L, 5L));
        assertThat(facade.getAccountSnapshot(TENANT_ID, DISTRIBUTOR_ID).hasAnyUnsettledBalance()).isTrue();
    }

    private static SettlementAccountEntity account(long frozen, long withdrawable, long pending, long arrears) {
        SettlementAccountEntity entity = new SettlementAccountEntity();
        entity.setId(1L);
        entity.setTenantId(TENANT_ID);
        entity.setDistributorId(DISTRIBUTOR_ID);
        entity.setFrozenAmount(frozen);
        entity.setWithdrawableAmount(withdrawable);
        entity.setPendingWithdrawAmount(pending);
        entity.setArrearsAmount(arrears);
        entity.setVersion(0);
        entity.setStatus(SettlementAccountStatus.NORMAL);
        return entity;
    }
}
