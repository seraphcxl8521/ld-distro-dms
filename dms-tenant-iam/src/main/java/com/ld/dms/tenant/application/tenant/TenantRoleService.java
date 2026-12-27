package com.ld.dms.tenant.application.tenant;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.page.PageQuery;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.tenant.api.TenantPermission;
import com.ld.dms.tenant.domain.BuiltInRoleCode;
import com.ld.dms.tenant.domain.RoleEntity;
import com.ld.dms.tenant.domain.UserRoleEntity;
import com.ld.dms.tenant.infrastructure.mapper.RoleMapper;
import com.ld.dms.tenant.infrastructure.mapper.UserRoleMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 租户端角色与权限目录管理：TENANT_ADMIN 不可创建、改名、降权或删除；
 * 角色权限变更后由 StpInterfaceImpl 动态读取，即时生效。
 */
@Service
public class TenantRoleService {

    private static final String TARGET_ROLE = "ROLE";
    private static final String ACTION_CREATE = "TENANT_ROLE_CREATE";
    private static final String ACTION_UPDATE = "TENANT_ROLE_UPDATE";
    private static final String ACTION_DELETE = "TENANT_ROLE_DELETE";
    private static final TypeReference<List<String>> STRING_LIST_TYPE = new TypeReference<>() { };

    private final RoleMapper roleMapper;
    private final UserRoleMapper userRoleMapper;
    private final ObjectMapper objectMapper;

    public TenantRoleService(RoleMapper roleMapper, UserRoleMapper userRoleMapper, ObjectMapper objectMapper) {
        this.roleMapper = roleMapper;
        this.userRoleMapper = userRoleMapper;
        this.objectMapper = objectMapper;
    }

    public List<PermissionItemView> listPermissionCatalog() {
        return Arrays.stream(TenantPermission.values())
                .map(p -> new PermissionItemView(p.code(), p.displayName(), p.group()))
                .toList();
    }

    public PageResult<TenantRoleView> listRoles(PageQuery query, String keyword) {
        PageQuery page = query.validate();
        long tenantId = TenantContext.requireTenantId();
        QueryWrapper<RoleEntity> wrapper = new QueryWrapper<RoleEntity>()
                .eq("tenant_id", tenantId)
                .isNull("deleted_at");
        if (keyword != null && !keyword.isBlank()) {
            String trimmed = keyword.trim();
            wrapper.and(w -> w.like("role_code", trimmed).or().like("role_name", trimmed));
        }
        Long total = roleMapper.selectCount(wrapper);
        long totalCount = total == null ? 0L : total;
        if (totalCount == 0) {
            return new PageResult<>(List.of(), 0L, page.pageNo(), page.pageSize());
        }
        QueryWrapper<RoleEntity> pageWrapper = wrapper.clone();
        pageWrapper.orderByDesc("created_at").orderByDesc("id");
        pageWrapper.last("LIMIT " + page.offset() + ", " + page.pageSize());
        List<RoleEntity> roles = roleMapper.selectList(pageWrapper);
        List<TenantRoleView> items = roles == null ? List.of() : roles.stream().map(this::toView).toList();
        return new PageResult<>(items, totalCount, page.pageNo(), page.pageSize());
    }

    @Transactional
    public long createRole(CreateRoleCommand cmd, long operatorId, String clientIp) {
        if (cmd == null || cmd.roleCode() == null || cmd.roleCode().isBlank()
                || cmd.roleName() == null || cmd.roleName().isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "角色编码与名称不能为空");
        }
        String roleCode = cmd.roleCode().trim();
        if (BuiltInRoleCode.TENANT_ADMIN.name().equals(roleCode)) {
            throw new BusinessException(ErrorCode.ROLE_IMMUTABLE);
        }
        long tenantId = TenantContext.requireTenantId();
        Long exists = roleMapper.selectCount(new QueryWrapper<RoleEntity>()
                .eq("tenant_id", tenantId)
                .eq("role_code", roleCode)
                .isNull("deleted_at"));
        if (exists != null && exists > 0) {
            throw new BusinessException(ErrorCode.ROLE_CODE_EXISTS);
        }
        List<String> permissionCodes = normalizePermissions(cmd.permissionCodes());

        RoleEntity role = new RoleEntity();
        role.setTenantId(tenantId);
        role.setRoleCode(roleCode);
        role.setRoleName(cmd.roleName().trim());
        role.setPermissionCodesJson(writePermissions(permissionCodes));
        role.setDeletedAt(null);
        role.setDeleteToken(0L);
        roleMapper.insert(role);

        TenantAudit.log(tenantId, operatorId, ACTION_CREATE, TARGET_ROLE, String.valueOf(role.getId()),
                TenantAudit.RESULT_SUCCESS, clientIp, "roleCode=" + roleCode);
        return role.getId();
    }

    @Transactional
    public void updateRole(long roleId, UpdateRoleCommand cmd, long operatorId, String clientIp) {
        if (cmd == null || cmd.roleName() == null || cmd.roleName().isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "角色名称不能为空");
        }
        long tenantId = TenantContext.requireTenantId();
        RoleEntity role = requireRole(tenantId, roleId);
        if (BuiltInRoleCode.TENANT_ADMIN.name().equals(role.getRoleCode())) {
            throw new BusinessException(ErrorCode.ROLE_IMMUTABLE);
        }
        List<String> permissionCodes = normalizePermissions(cmd.permissionCodes());

        RoleEntity update = new RoleEntity();
        update.setRoleName(cmd.roleName().trim());
        update.setPermissionCodesJson(writePermissions(permissionCodes));
        roleMapper.update(update, new UpdateWrapper<RoleEntity>()
                .eq("tenant_id", tenantId)
                .eq("id", roleId)
                .isNull("deleted_at"));
        TenantAudit.log(tenantId, operatorId, ACTION_UPDATE, TARGET_ROLE, String.valueOf(roleId),
                TenantAudit.RESULT_SUCCESS, clientIp, "roleCode=" + role.getRoleCode());
    }

    @Transactional
    public void softDeleteRole(long roleId, long operatorId, String clientIp) {
        long tenantId = TenantContext.requireTenantId();
        RoleEntity role = requireRole(tenantId, roleId);
        if (BuiltInRoleCode.TENANT_ADMIN.name().equals(role.getRoleCode())) {
            throw new BusinessException(ErrorCode.ROLE_IMMUTABLE);
        }
        LocalDateTime now = LocalDateTime.now();
        roleMapper.update(null, new UpdateWrapper<RoleEntity>()
                .eq("tenant_id", tenantId)
                .eq("id", roleId)
                .isNull("deleted_at")
                .set("deleted_at", now)
                .set("delete_token", roleId));
        userRoleMapper.delete(new QueryWrapper<UserRoleEntity>()
                .eq("tenant_id", tenantId)
                .eq("role_id", roleId));
        TenantAudit.log(tenantId, operatorId, ACTION_DELETE, TARGET_ROLE, String.valueOf(roleId),
                TenantAudit.RESULT_SUCCESS, clientIp, "roleCode=" + role.getRoleCode());
    }

    private RoleEntity requireRole(long tenantId, long roleId) {
        RoleEntity role = roleMapper.selectOne(new QueryWrapper<RoleEntity>()
                .eq("tenant_id", tenantId)
                .eq("id", roleId)
                .isNull("deleted_at"));
        if (role == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "角色不存在");
        }
        return role;
    }

    private static List<String> normalizePermissions(List<String> permissionCodes) {
        if (permissionCodes == null || permissionCodes.isEmpty()) {
            return List.of();
        }
        Set<String> distinct = new LinkedHashSet<>();
        for (String code : permissionCodes) {
            if (!TenantPermission.isValidCode(code)) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "非法权限码: " + code);
            }
            distinct.add(code);
        }
        return List.copyOf(distinct);
    }

    private String writePermissions(List<String> permissionCodes) {
        try {
            return objectMapper.writeValueAsString(permissionCodes);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("权限码序列化失败", e);
        }
    }

    private List<String> readPermissions(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            List<String> codes = objectMapper.readValue(json, STRING_LIST_TYPE);
            return codes == null ? List.of() : codes;
        } catch (JsonProcessingException e) {
            return List.of();
        }
    }

    private TenantRoleView toView(RoleEntity role) {
        return new TenantRoleView(role.getId(), role.getRoleCode(), role.getRoleName(),
                readPermissions(role.getPermissionCodesJson()), role.getCreatedAt(), role.getUpdatedAt());
    }
}
