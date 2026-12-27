package com.ld.dms.tenant.infrastructure.security;

import cn.dev33.satoken.stp.StpInterface;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.tenant.api.TenantPermission;
import com.ld.dms.tenant.domain.BuiltInRoleCode;
import com.ld.dms.tenant.domain.RoleEntity;
import com.ld.dms.tenant.domain.UserRoleEntity;
import com.ld.dms.tenant.infrastructure.mapper.RoleMapper;
import com.ld.dms.tenant.infrastructure.mapper.UserRoleMapper;
import org.springframework.stereotype.Component;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Sa-Token 角色与权限数据源：三通道按 loginType 隔离；租户通道按当前 TenantContext 所属租户加载未软删角色。
 */
@Component
public class StpInterfaceImpl implements StpInterface {

    private static final TypeReference<List<String>> STRING_LIST_TYPE = new TypeReference<>() { };

    private final RoleMapper roleMapper;
    private final UserRoleMapper userRoleMapper;
    private final ObjectMapper objectMapper;

    public StpInterfaceImpl(RoleMapper roleMapper, UserRoleMapper userRoleMapper, ObjectMapper objectMapper) {
        this.roleMapper = roleMapper;
        this.userRoleMapper = userRoleMapper;
        this.objectMapper = objectMapper;
    }

    @Override
    public List<String> getPermissionList(Object loginId, String loginType) {
        if (!IamStpKit.TYPE_TENANT.equals(loginType)) {
            return List.of();
        }
        List<RoleEntity> roles = loadTenantRoles(loginId);
        if (roles.isEmpty()) {
            return List.of();
        }
        boolean tenantAdmin = roles.stream()
                .map(RoleEntity::getRoleCode)
                .anyMatch(BuiltInRoleCode.TENANT_ADMIN.name()::equals);
        if (tenantAdmin) {
            return TenantPermission.allCodes();
        }
        Set<String> permissions = new LinkedHashSet<>();
        for (RoleEntity role : roles) {
            for (String code : parsePermissionCodes(role.getPermissionCodesJson())) {
                if (code != null && !code.isBlank()) {
                    permissions.add(code);
                }
            }
        }
        return List.copyOf(permissions);
    }

    @Override
    public List<String> getRoleList(Object loginId, String loginType) {
        if (IamStpKit.TYPE_PLATFORM.equals(loginType)) {
            return List.of("PLATFORM_ADMIN");
        }
        if (IamStpKit.TYPE_DISTRIBUTOR.equals(loginType)) {
            return List.of("DISTRIBUTOR");
        }
        if (!IamStpKit.TYPE_TENANT.equals(loginType)) {
            return List.of();
        }
        return loadTenantRoles(loginId).stream()
                .map(RoleEntity::getRoleCode)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
    }

    private List<RoleEntity> loadTenantRoles(Object loginId) {
        Long tenantId = TenantContext.getTenantId();
        if (tenantId == null || tenantId <= 0) {
            return List.of();
        }
        Long userId = parseUserId(loginId);
        if (userId == null) {
            return List.of();
        }
        List<UserRoleEntity> bindings = userRoleMapper.selectList(new QueryWrapper<UserRoleEntity>()
                .eq("tenant_id", tenantId)
                .eq("user_id", userId));
        if (bindings == null || bindings.isEmpty()) {
            return List.of();
        }
        Set<Long> roleIds = new LinkedHashSet<>();
        for (UserRoleEntity binding : bindings) {
            if (binding.getRoleId() != null) {
                roleIds.add(binding.getRoleId());
            }
        }
        if (roleIds.isEmpty()) {
            return List.of();
        }
        List<RoleEntity> roles = roleMapper.selectList(new QueryWrapper<RoleEntity>()
                .eq("tenant_id", tenantId)
                .in("id", roleIds)
                .isNull("deleted_at"));
        return roles == null ? List.of() : roles;
    }

    private static Long parseUserId(Object loginId) {
        if (loginId == null) {
            return null;
        }
        if (loginId instanceof Number number) {
            return number.longValue();
        }
        try {
            return Long.valueOf(loginId.toString());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private List<String> parsePermissionCodes(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            List<String> codes = objectMapper.readValue(json, STRING_LIST_TYPE);
            return codes == null ? List.of() : codes;
        } catch (JsonProcessingException e) {
            // 非法权限 JSON 按无权限处理，保持默认拒绝
            return List.of();
        }
    }
}
