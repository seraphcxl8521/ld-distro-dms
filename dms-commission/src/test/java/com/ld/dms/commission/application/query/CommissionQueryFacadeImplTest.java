package com.ld.dms.commission.application.query;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.ld.dms.commission.domain.CommissionStatus;
import com.ld.dms.commission.infrastructure.entity.CommissionRecordEntity;
import com.ld.dms.commission.infrastructure.mapper.CommissionRecordMapper;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class CommissionQueryFacadeImplTest {

    private static final long TENANT_ID = 7L;
    private static final long OTHER_TENANT_ID = 9L;
    private static final long ORDER_ITEM_ID = 2001L;
    private static final long DISTRIBUTOR_ID = 55L;

    private CommissionRecordMapper commissionRecordMapper;
    private CommissionQueryFacadeImpl facade;

    @BeforeEach
    void setUp() {
        commissionRecordMapper = mock(CommissionRecordMapper.class);
        facade = new CommissionQueryFacadeImpl(commissionRecordMapper);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    @SuppressWarnings("unchecked")
    void statusOfQueriesUniqueKeyInTenantScopeAndRestoresContext() {
        CommissionRecordEntity entity = record(CommissionStatus.PENDING);
        when(commissionRecordMapper.selectOne(any(Wrapper.class))).thenReturn(entity);
        TenantContext.setTenantId(OTHER_TENANT_ID);

        CommissionStatus status = facade.statusOf(TENANT_ID, ORDER_ITEM_ID, DISTRIBUTOR_ID, "DIRECT");

        assertThat(status).isEqualTo(CommissionStatus.PENDING);
        assertThat(TenantContext.getTenantId()).isEqualTo(OTHER_TENANT_ID);

        ArgumentCaptor<Wrapper<CommissionRecordEntity>> wrapperCaptor = ArgumentCaptor.forClass(Wrapper.class);
        verify(commissionRecordMapper).selectOne(wrapperCaptor.capture());
        QueryWrapper<CommissionRecordEntity> wrapper =
                (QueryWrapper<CommissionRecordEntity>) wrapperCaptor.getValue();
        assertThat(wrapper.getSqlSegment())
                .contains("tenant_id").contains("order_item_id")
                .contains("beneficiary_distributor_id").contains("commission_type");
        assertThat(wrapper.getParamNameValuePairs().values())
                .contains(TENANT_ID, ORDER_ITEM_ID, DISTRIBUTOR_ID, "DIRECT")
                .doesNotContain(OTHER_TENANT_ID);
    }

    @Test
    void statusOfReturnsNullWhenMissingOrTypeBlank() {
        when(commissionRecordMapper.selectOne(any(Wrapper.class))).thenReturn(null);

        assertThat(facade.statusOf(TENANT_ID, ORDER_ITEM_ID, DISTRIBUTOR_ID, "INDIRECT")).isNull();
        assertThat(facade.statusOf(TENANT_ID, ORDER_ITEM_ID, DISTRIBUTOR_ID, null)).isNull();
        assertThat(facade.statusOf(TENANT_ID, ORDER_ITEM_ID, DISTRIBUTOR_ID, "  ")).isNull();
    }

    @Test
    void statusOfRejectsNonPositiveTenantId() {
        assertThatThrownBy(() -> facade.statusOf(0L, ORDER_ITEM_ID, DISTRIBUTOR_ID, "DIRECT"))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        verifyNoInteractions(commissionRecordMapper);
    }

    private static CommissionRecordEntity record(CommissionStatus status) {
        CommissionRecordEntity entity = new CommissionRecordEntity();
        entity.setId(501L);
        entity.setTenantId(TENANT_ID);
        entity.setOrderItemId(ORDER_ITEM_ID);
        entity.setBeneficiaryDistributorId(DISTRIBUTOR_ID);
        entity.setStatus(status);
        return entity;
    }
}
