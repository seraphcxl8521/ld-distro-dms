package com.ld.dms.agent.store;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface OAuthClientMapper extends BaseMapper<OAuthClientEntity> {

    /**
     * 显式按租户校验客户端归属：全局客户端（tenant_id IS NULL）或当前租户客户端；
     * tenantId 为 NULL 时仅匹配全局客户端（Fail-Closed）。
     */
    @Select("SELECT id, tenant_id, client_id, client_name, redirect_uris_json, allowed_scopes_json, "
            + "dcr_registered, status, created_at, updated_at, extra_json "
            + "FROM agt_oauth_client "
            + "WHERE client_id = #{clientId} AND (tenant_id IS NULL OR tenant_id = #{tenantId}) "
            + "LIMIT 1")
    OAuthClientEntity findByClientIdForTenant(@Param("clientId") String clientId,
                                              @Param("tenantId") Long tenantId);
}
