package com.ld.dms.app.infrastructure.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ld.dms.app.infrastructure.outbox.OutboxEventEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

/**
 * {@code cmn_outbox_event} 不属于平台白名单表，跨租户轮询与状态更新必须显式忽略租户拦截器，
 * 否则在无 TenantContext 的调度线程中 Fail-Closed 抛异常或仅更新单租户。
 */
@Mapper
public interface OutboxEventMapper extends BaseMapper<OutboxEventEntity> {

    @InterceptorIgnore(tenantLine = "true")
    @Select("SELECT * FROM cmn_outbox_event "
            + "WHERE status = 'NEW' AND (next_retry_at IS NULL OR next_retry_at <= #{now}) "
            + "ORDER BY id ASC LIMIT #{limit}")
    List<OutboxEventEntity> selectDueNew(@Param("now") LocalDateTime now, @Param("limit") int limit);

    @InterceptorIgnore(tenantLine = "true")
    @Update("UPDATE cmn_outbox_event SET status = #{status}, retry_count = #{retryCount}, "
            + "next_retry_at = #{nextRetryAt}, updated_at = #{now} "
            + "WHERE id = #{id} AND status = 'NEW'")
    int updateDeliveryState(@Param("id") long id,
                            @Param("status") String status,
                            @Param("retryCount") int retryCount,
                            @Param("nextRetryAt") LocalDateTime nextRetryAt,
                            @Param("now") LocalDateTime now);
}
