package com.ld.dms.order.infrastructure.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ld.dms.order.domain.DistributionOrderEntity;
import org.apache.ibatis.annotations.Arg;
import org.apache.ibatis.annotations.ConstructorArgs;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface DistributionOrderMapper extends BaseMapper<DistributionOrderEntity> {

    @Select("SELECT * FROM ord_distribution_order WHERE id = #{id} FOR UPDATE")
    DistributionOrderEntity selectByIdForUpdate(@Param("id") long id);

    @Select("SELECT * FROM ord_distribution_order WHERE channel_code = #{channelCode} "
            + "AND external_order_no = #{externalOrderNo} FOR UPDATE")
    DistributionOrderEntity selectByExternalOrderNoForUpdate(@Param("channelCode") String channelCode,
                                                             @Param("externalOrderNo") String externalOrderNo);

    @InterceptorIgnore(tenantLine = "true")
    @Select("SELECT id, tenant_id FROM ord_distribution_order "
            + "WHERE order_status = 'RECEIVED' AND settlement_hold = 0 AND expected_settle_at <= #{now} "
            + "ORDER BY expected_settle_at ASC, id ASC LIMIT #{limit}")
    @ConstructorArgs({
            @Arg(column = "id", javaType = Long.class),
            @Arg(column = "tenant_id", javaType = Long.class)
    })
    List<SettlementCandidate> selectDueForSettlement(@Param("now") LocalDateTime now, @Param("limit") int limit);

    record SettlementCandidate(Long id, Long tenantId) {
    }
}
