package com.ld.dms.settlement.infrastructure.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ld.dms.settlement.domain.WithdrawalRequestEntity;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface WithdrawalRequestMapper extends BaseMapper<WithdrawalRequestEntity> {
}
