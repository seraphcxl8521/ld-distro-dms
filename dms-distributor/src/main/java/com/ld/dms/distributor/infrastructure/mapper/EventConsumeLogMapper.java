package com.ld.dms.distributor.infrastructure.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ld.dms.common.outbox.EventConsumeLogEntity;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface EventConsumeLogMapper extends BaseMapper<EventConsumeLogEntity> {
}
