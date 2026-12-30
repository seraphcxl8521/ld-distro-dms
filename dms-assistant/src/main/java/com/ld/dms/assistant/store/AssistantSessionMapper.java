package com.ld.dms.assistant.store;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Arg;
import org.apache.ibatis.annotations.ConstructorArgs;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface AssistantSessionMapper extends BaseMapper<AssistantSessionEntity> {

    @InterceptorIgnore(tenantLine = "true")
    @Select("SELECT id, tenant_id FROM ai_assistant_session "
            + "WHERE COALESCE(updated_at, created_at) < #{before} "
            + "ORDER BY id ASC")
    @ConstructorArgs({
            @Arg(column = "id", javaType = Long.class),
            @Arg(column = "tenant_id", javaType = Long.class)
    })
    List<ExpiredSession> selectExpired(@Param("before") LocalDateTime before);

    record ExpiredSession(Long id, Long tenantId) {
    }
}
