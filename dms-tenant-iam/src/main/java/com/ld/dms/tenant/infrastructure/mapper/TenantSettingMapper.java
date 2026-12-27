package com.ld.dms.tenant.infrastructure.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ld.dms.tenant.domain.TenantSettingEntity;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface TenantSettingMapper extends BaseMapper<TenantSettingEntity> {
}
