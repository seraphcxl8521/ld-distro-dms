package com.ld.dms.settlement.infrastructure.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ld.dms.settlement.domain.PayoutOrderEntity;
import org.apache.ibatis.annotations.Arg;
import org.apache.ibatis.annotations.ConstructorArgs;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface PayoutOrderMapper extends BaseMapper<PayoutOrderEntity> {

    @InterceptorIgnore(tenantLine = "true")
    @Select("SELECT id, tenant_id FROM stl_payout_order "
            + "WHERE (status = 'PAYING' AND next_query_at <= #{now}) "
            + "OR (status = 'INIT' AND created_at <= #{staleBefore}) "
            + "ORDER BY next_query_at ASC, id ASC LIMIT #{limit}")
    @ConstructorArgs({
            @Arg(column = "id", javaType = Long.class),
            @Arg(column = "tenant_id", javaType = Long.class)
    })
    List<PayoutQueryCandidate> selectDueForQuery(@Param("now") LocalDateTime now,
                                                 @Param("staleBefore") LocalDateTime staleBefore,
                                                 @Param("limit") int limit);

    record PayoutQueryCandidate(Long id, Long tenantId) {
    }
}
