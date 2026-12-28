package com.ld.dms.order.infrastructure.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ld.dms.order.domain.ReverseOrderEntity;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface ReverseOrderMapper extends BaseMapper<ReverseOrderEntity> {
}
