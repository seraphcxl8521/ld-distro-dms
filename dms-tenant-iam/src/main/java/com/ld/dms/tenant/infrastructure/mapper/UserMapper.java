package com.ld.dms.tenant.infrastructure.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ld.dms.tenant.domain.UserEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface UserMapper extends BaseMapper<UserEntity> {

    @Update("UPDATE tnt_user SET token_version = token_version + 1 "
            + "WHERE tenant_id = #{tenantId} AND id = #{id} AND deleted_at IS NULL")
    int incrementTokenVersion(@Param("tenantId") long tenantId, @Param("id") long id);

    @Update("UPDATE tnt_user SET token_version = token_version + 1 "
            + "WHERE tenant_id = #{tenantId} AND account_type = 'TENANT' AND deleted_at IS NULL")
    int incrementTenantTokenVersions(@Param("tenantId") long tenantId);
}
