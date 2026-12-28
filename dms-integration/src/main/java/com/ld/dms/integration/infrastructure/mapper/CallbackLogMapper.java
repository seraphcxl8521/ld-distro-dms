package com.ld.dms.integration.infrastructure.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ld.dms.integration.domain.CallbackLogEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 回调日志 Mapper。
 */
@Mapper
public interface CallbackLogMapper extends BaseMapper<CallbackLogEntity> {
}
