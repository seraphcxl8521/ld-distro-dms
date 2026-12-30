package com.ld.dms.tenant.api;

import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TenantPermissionTest {

    private static final Set<String> EXPECTED_CODES = Set.of(
            "tenant:setting:read", "tenant:setting:write",
            "iam:user:read", "iam:user:write", "iam:role:read", "iam:role:write",
            "audit:read",
            "distributor:read", "distributor:audit", "distributor:reparent",
            "distributor:tier:write", "distributor:status:write",
            "commission:rule:read", "commission:rule:write", "commission:record:read",
            "order:read",
            "settlement:read", "withdrawal:approve", "payout:retry",
            "pii:decrypt", "export:execute");

    @Test
    void coversExactlyTheSpecifiedPermissionCodes() {
        assertThat(TenantPermission.allCodes())
                .containsExactlyInAnyOrderElementsOf(EXPECTED_CODES)
                .hasSize(21);
        assertThat(TenantPermission.allCodes()).doesNotHaveDuplicates();
    }

    @Test
    void everyPermissionHasCodeDisplayNameAndGroup() {
        for (TenantPermission permission : TenantPermission.values()) {
            assertThat(permission.code()).isNotBlank();
            assertThat(permission.displayName()).isNotBlank();
            assertThat(permission.group()).isNotBlank();
            assertThat(TenantPermission.isValidCode(permission.code())).isTrue();
            assertThat(TenantPermission.fromCode(permission.code())).isSameAs(permission);
        }
        Set<String> groups = Arrays.stream(TenantPermission.values())
                .map(TenantPermission::group)
                .collect(Collectors.toCollection(HashSet::new));
        assertThat(groups).containsExactlyInAnyOrder(
                "租户设置", "账号与角色", "系统与集成", "分销商管理", "分润规则", "订单与售后", "结算与提现", "敏感操作");
    }

    @Test
    void rejectsUnknownOrNullCode() {
        assertThat(TenantPermission.isValidCode(null)).isFalse();
        assertThat(TenantPermission.isValidCode("")).isFalse();
        assertThat(TenantPermission.isValidCode("tenant:setting:delete")).isFalse();
        assertThat(TenantPermission.isValidCode("TENANT:SETTING:READ")).isFalse();

        assertThatThrownBy(() -> TenantPermission.fromCode("unknown"))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        assertThatThrownBy(() -> TenantPermission.fromCode(null))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void allCodesIsImmutable() {
        List<String> codes = TenantPermission.allCodes();
        assertThatThrownBy(() -> codes.add("x:y:z")).isInstanceOf(UnsupportedOperationException.class);
    }
}
