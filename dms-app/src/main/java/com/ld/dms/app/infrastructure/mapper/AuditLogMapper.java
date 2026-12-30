package com.ld.dms.app.infrastructure.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ld.dms.app.infrastructure.audit.AuditLogEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * {@code cmn_audit_log} 同时承载平台级（tenant_id=0）、租户与分销商审计事件，
 * 统一显式忽略租户拦截器，由读写方自行限定 tenant_id，避免无 TenantContext 线程插入失败。
 */
@Mapper
@InterceptorIgnore(tenantLine = "true")
public interface AuditLogMapper extends BaseMapper<AuditLogEntity> {
}
