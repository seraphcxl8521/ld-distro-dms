package com.ld.dms.settlement.application.account;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.distributor.api.DistributorStatusFacade;
import com.ld.dms.distributor.domain.DistributorStatus;
import com.ld.dms.settlement.api.SettlementAccountSnapshot;
import com.ld.dms.settlement.domain.SettlementAccountEntity;
import com.ld.dms.settlement.domain.SettlementAccountStatus;
import com.ld.dms.settlement.infrastructure.mapper.SettlementAccountMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.dao.DuplicateKeyException;

import java.util.Optional;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SettlementAccountServiceTest {

    private static final long TENANT_ID = 42L;
    private static final long DISTRIBUTOR_ID = 7L;

    private SettlementAccountMapper accountMapper;
    private RLock lock;
    private RedissonClient redissonClient;
    private SettlementAccountLockHelper lockHelper;
    private DistributorStatusFacade distributorStatusFacade;
    private SettlementAccountService service;

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, SettlementAccountEntity.class);
    }

    @BeforeEach
    void setUp() throws Exception {
        accountMapper = mock(SettlementAccountMapper.class);
        lock = mock(RLock.class);
        redissonClient = mock(RedissonClient.class);
        when(redissonClient.getLock(anyString())).thenReturn(lock);
        when(lock.tryLock(anyLong(), anyLong(), any(TimeUnit.class))).thenReturn(true);
        when(lock.isHeldByCurrentThread()).thenReturn(true);
        lockHelper = new SettlementAccountLockHelper(redissonClient, 2000L, 15000L);
        distributorStatusFacade = mock(DistributorStatusFacade.class);
        when(distributorStatusFacade.findStatus(TENANT_ID, DISTRIBUTOR_ID))
                .thenReturn(Optional.of(DistributorStatus.ACTIVE));
        service = new SettlementAccountService(accountMapper, lockHelper, distributorStatusFacade);
    }

    @Test
    void lockFailureReturnsConflict() throws Exception {
        when(lock.tryLock(anyLong(), anyLong(), any(TimeUnit.class))).thenReturn(false);

        assertThatThrownBy(() -> service.freezeAccount(TENANT_ID, DISTRIBUTOR_ID, 1L, "风控止付"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getErrorCode()).isEqualTo(ErrorCode.CONFLICT);
                    assertThat(be.getErrorCode().httpStatus()).isEqualTo(409);
                    assertThat(be.getMessage()).isEqualTo("结算账户正在处理中，请稍后重试");
                });

        verify(redissonClient).getLock("dms:settlement:acct-lock:42:7");
        verify(lock, never()).unlock();
        verify(accountMapper, never()).insert(any(SettlementAccountEntity.class));
    }

    @Test
    void optimisticLockZeroRowsUpdateReturnsConflict() {
        when(accountMapper.selectOne(any())).thenReturn(account(SettlementAccountStatus.NORMAL));
        when(accountMapper.updateById(any(SettlementAccountEntity.class))).thenReturn(0);

        assertThatThrownBy(() -> service.freezeAccount(TENANT_ID, DISTRIBUTOR_ID, 1L, "风控止付"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getErrorCode()).isEqualTo(ErrorCode.CONFLICT);
                    assertThat(be.getMessage()).isEqualTo("结算账户并发更新冲突，请重试");
                });

        verify(lock).unlock();
    }

    @Test
    void ensureAccountExistsIsIdempotentOnDuplicateKey() {
        SettlementAccountEntity concurrent = account(SettlementAccountStatus.NORMAL);
        concurrent.setId(99L);
        when(accountMapper.selectOne(any())).thenReturn(null, concurrent);
        when(accountMapper.insert(any(SettlementAccountEntity.class))).thenThrow(new DuplicateKeyException("dup"));

        SettlementAccountEntity result = service.ensureAccountExists(TENANT_ID, DISTRIBUTOR_ID);

        assertThat(result).isSameAs(concurrent);
        ArgumentCaptor<SettlementAccountEntity> captor = ArgumentCaptor.forClass(SettlementAccountEntity.class);
        verify(accountMapper).insert(captor.capture());
        SettlementAccountEntity inserted = captor.getValue();
        assertThat(inserted.getTenantId()).isEqualTo(TENANT_ID);
        assertThat(inserted.getDistributorId()).isEqualTo(DISTRIBUTOR_ID);
        assertThat(inserted.getFrozenAmount()).isZero();
        assertThat(inserted.getWithdrawableAmount()).isZero();
        assertThat(inserted.getPendingWithdrawAmount()).isZero();
        assertThat(inserted.getArrearsAmount()).isZero();
        assertThat(inserted.getVersion()).isZero();
        assertThat(inserted.getStatus()).isEqualTo(SettlementAccountStatus.NORMAL);
        verify(accountMapper, times(2)).selectOne(any());
    }

    @Test
    void ensureAccountExistsInsertsWhenMissing() {
        when(accountMapper.selectOne(any())).thenReturn(null);

        SettlementAccountEntity result = service.ensureAccountExists(TENANT_ID, DISTRIBUTOR_ID);

        assertThat(result.getStatus()).isEqualTo(SettlementAccountStatus.NORMAL);
        verify(accountMapper).insert(result);
    }

    @Test
    void readOnlySnapshotReturnsDefaultWithoutWriting() throws Exception {
        when(accountMapper.selectOne(any())).thenReturn(null);

        SettlementAccountSnapshot snapshot = service.getAccountSnapshotReadOnly(TENANT_ID, DISTRIBUTOR_ID);

        assertThat(snapshot).isEqualTo(new SettlementAccountSnapshot(
                TENANT_ID, DISTRIBUTOR_ID, 0L, 0L, 0L, 0L, "NORMAL"));
        verify(accountMapper, never()).insert(any(SettlementAccountEntity.class));
        verify(accountMapper, never()).updateById(any(SettlementAccountEntity.class));
        verify(lock, never()).tryLock(anyLong(), anyLong(), any(TimeUnit.class));
    }

    @Test
    void freezeIsIdempotentWhenAlreadyFrozen() {
        when(accountMapper.selectOne(any())).thenReturn(account(SettlementAccountStatus.FROZEN));

        SettlementAccountSnapshot snapshot = service.freezeAccount(TENANT_ID, DISTRIBUTOR_ID, 1L, "风控止付");

        assertThat(snapshot.status()).isEqualTo("FROZEN");
        verify(accountMapper, never()).insert(any(SettlementAccountEntity.class));
        verify(accountMapper, never()).updateById(any(SettlementAccountEntity.class));
    }

    @Test
    void freezeCreatesAccountAndSetsFrozenWithOptimisticLock() {
        when(accountMapper.selectOne(any())).thenReturn(null);
        when(accountMapper.updateById(any(SettlementAccountEntity.class))).thenReturn(1);

        SettlementAccountSnapshot snapshot = service.freezeAccount(TENANT_ID, DISTRIBUTOR_ID, 1L, "风控止付");

        assertThat(snapshot.status()).isEqualTo("FROZEN");
        verify(accountMapper).insert(any(SettlementAccountEntity.class));
        ArgumentCaptor<SettlementAccountEntity> captor = ArgumentCaptor.forClass(SettlementAccountEntity.class);
        verify(accountMapper).updateById(captor.capture());
        assertThat(captor.getValue().getStatus()).isEqualTo(SettlementAccountStatus.FROZEN);
        verify(lock).unlock();
    }

    @Test
    void unfreezeRestoresNormal() {
        when(accountMapper.selectOne(any())).thenReturn(account(SettlementAccountStatus.FROZEN));
        when(accountMapper.updateById(any(SettlementAccountEntity.class))).thenReturn(1);

        SettlementAccountSnapshot snapshot = service.unfreezeAccount(TENANT_ID, DISTRIBUTOR_ID, 1L, "解除止付");

        assertThat(snapshot.status()).isEqualTo("NORMAL");
        ArgumentCaptor<SettlementAccountEntity> captor = ArgumentCaptor.forClass(SettlementAccountEntity.class);
        verify(accountMapper).updateById(captor.capture());
        assertThat(captor.getValue().getStatus()).isEqualTo(SettlementAccountStatus.NORMAL);
    }

    @Test
    void unfreezeIsIdempotentWhenNormalOrMissing() {
        when(accountMapper.selectOne(any())).thenReturn(account(SettlementAccountStatus.NORMAL));

        SettlementAccountSnapshot normal = service.unfreezeAccount(TENANT_ID, DISTRIBUTOR_ID, 1L, "解除止付");
        assertThat(normal.status()).isEqualTo("NORMAL");
        verify(accountMapper, never()).updateById(any(SettlementAccountEntity.class));

        when(accountMapper.selectOne(any())).thenReturn(null);
        SettlementAccountSnapshot missing = service.unfreezeAccount(TENANT_ID, DISTRIBUTOR_ID, 1L, "解除止付");
        assertThat(missing).isEqualTo(new SettlementAccountSnapshot(
                TENANT_ID, DISTRIBUTOR_ID, 0L, 0L, 0L, 0L, "NORMAL"));
        verify(accountMapper, never()).insert(any(SettlementAccountEntity.class));
    }

    @Test
    void freezeAndUnfreezeRejectBlankReasonWithBadRequest() {
        assertThatThrownBy(() -> service.freezeAccount(TENANT_ID, DISTRIBUTOR_ID, 1L, "  "))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        assertThatThrownBy(() -> service.freezeAccount(TENANT_ID, DISTRIBUTOR_ID, 1L, null))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        assertThatThrownBy(() -> service.unfreezeAccount(TENANT_ID, DISTRIBUTOR_ID, 1L, ""))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        verify(accountMapper, never()).insert(any(SettlementAccountEntity.class));
    }

    @Test
    void freezeRejectsMissingDistributorWithNotFound() {
        when(distributorStatusFacade.findStatus(TENANT_ID, DISTRIBUTOR_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.freezeAccount(TENANT_ID, DISTRIBUTOR_ID, 1L, "风控止付"))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.NOT_FOUND);
        verify(accountMapper, never()).insert(any(SettlementAccountEntity.class));
    }

    private static SettlementAccountEntity account(SettlementAccountStatus status) {
        SettlementAccountEntity entity = new SettlementAccountEntity();
        entity.setId(1L);
        entity.setTenantId(TENANT_ID);
        entity.setDistributorId(DISTRIBUTOR_ID);
        entity.setFrozenAmount(0L);
        entity.setWithdrawableAmount(0L);
        entity.setPendingWithdrawAmount(0L);
        entity.setArrearsAmount(0L);
        entity.setVersion(0);
        entity.setStatus(status);
        return entity;
    }
}
