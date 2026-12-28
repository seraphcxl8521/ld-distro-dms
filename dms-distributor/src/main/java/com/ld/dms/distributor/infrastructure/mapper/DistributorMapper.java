package com.ld.dms.distributor.infrastructure.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ld.dms.distributor.domain.DistributorEntity;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface DistributorMapper extends BaseMapper<DistributorEntity> {
}
