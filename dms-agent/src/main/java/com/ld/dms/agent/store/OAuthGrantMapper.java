package com.ld.dms.agent.store;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface OAuthGrantMapper extends BaseMapper<OAuthGrantEntity> {

    String COLUMNS = "id, tenant_id, user_id, client_id, scopes_json, resource_scopes_json, "
            + "refresh_token_hash, status, expires_at, last_used_at, revoked_at, "
            + "created_at, updated_at, extra_json";

    @Select("SELECT " + COLUMNS + " FROM agt_oauth_grant "
            + "WHERE tenant_id = #{tenantId} AND id = #{id} LIMIT 1")
    OAuthGrantEntity findByIdForTenant(@Param("tenantId") long tenantId, @Param("id") long id);

    @Select("SELECT " + COLUMNS + " FROM agt_oauth_grant "
            + "WHERE refresh_token_hash = #{hash} LIMIT 1")
    OAuthGrantEntity findByRefreshTokenHash(@Param("hash") String hash);

    @Update("UPDATE agt_oauth_grant "
            + "SET refresh_token_hash = #{nextHash}, last_used_at = #{now}, expires_at = #{expiresAt}, "
            + "updated_at = #{now} "
            + "WHERE tenant_id = #{tenantId} AND id = #{grantId} "
            + "AND refresh_token_hash = #{expectedHash} AND status = 'ACTIVE'")
    int rotateRefreshToken(@Param("tenantId") long tenantId,
                           @Param("grantId") long grantId,
                           @Param("expectedHash") String expectedHash,
                           @Param("nextHash") String nextHash,
                           @Param("now") LocalDateTime now,
                           @Param("expiresAt") LocalDateTime expiresAt);

    @Update("UPDATE agt_oauth_grant SET status = 'REVOKED', revoked_at = #{revokedAt}, "
            + "updated_at = #{revokedAt} WHERE tenant_id = #{tenantId} AND id = #{grantId}")
    int markRevoked(@Param("tenantId") long tenantId,
                    @Param("grantId") long grantId,
                    @Param("revokedAt") LocalDateTime revokedAt);

    @Update("UPDATE agt_oauth_grant SET status = 'REVOKED', revoked_at = #{revokedAt}, "
            + "updated_at = #{revokedAt} "
            + "WHERE tenant_id = #{tenantId} AND id = #{grantId} AND user_id = #{userId}")
    int revokeByOwner(@Param("tenantId") long tenantId,
                      @Param("userId") long userId,
                      @Param("grantId") long grantId,
                      @Param("revokedAt") LocalDateTime revokedAt);

    @Update("UPDATE agt_oauth_grant SET last_used_at = #{usedAt}, updated_at = #{usedAt} "
            + "WHERE tenant_id = #{tenantId} AND id = #{grantId}")
    int touchLastUsed(@Param("tenantId") long tenantId,
                      @Param("grantId") long grantId,
                      @Param("usedAt") LocalDateTime usedAt);

    @Select("SELECT " + COLUMNS + " FROM agt_oauth_grant "
            + "WHERE tenant_id = #{tenantId} AND user_id = #{userId} "
            + "ORDER BY created_at DESC, id DESC")
    List<OAuthGrantEntity> listByOwner(@Param("tenantId") long tenantId, @Param("userId") long userId);

    @Select("SELECT " + COLUMNS + " FROM agt_oauth_grant "
            + "WHERE tenant_id = #{tenantId} ORDER BY created_at DESC, id DESC")
    List<OAuthGrantEntity> listByTenant(@Param("tenantId") long tenantId);
}
