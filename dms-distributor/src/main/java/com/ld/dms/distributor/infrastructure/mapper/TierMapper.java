package com.ld.dms.distributor.infrastructure.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ld.dms.distributor.domain.TierEntity;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface TierMapper extends BaseMapper<TierEntity> {
}
