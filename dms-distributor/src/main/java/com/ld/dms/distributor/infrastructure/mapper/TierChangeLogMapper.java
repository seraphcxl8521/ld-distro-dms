package com.ld.dms.distributor.infrastructure.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ld.dms.distributor.domain.TierChangeLogEntity;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface TierChangeLogMapper extends BaseMapper<TierChangeLogEntity> {
}
