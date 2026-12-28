package com.ld.dms.common.error;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class ErrorCodeTest {

    @Test
    void mapsEveryCodeToItsSemanticHttpStatusBand() {
        for (ErrorCode errorCode : ErrorCode.values()) {
            int code = errorCode.code();
            int expectedStatus = code == 0 ? 200 : code / 100;
            assertThat(errorCode.httpStatus()).as(errorCode.name()).isEqualTo(expectedStatus);
        }
    }

    @Test
    void keepsExistingCodesAndAddsContractCodes() {
        Map<ErrorCode, Integer> expected = Map.ofEntries(
                Map.entry(ErrorCode.SUCCESS, 0),
                Map.entry(ErrorCode.BAD_REQUEST, 40000),
                Map.entry(ErrorCode.UNAUTHORIZED, 40100),
                Map.entry(ErrorCode.INVALID_CREDENTIALS, 40101),
                Map.entry(ErrorCode.ACCOUNT_LOCKED, 40102),
                Map.entry(ErrorCode.FORBIDDEN, 40300),
                Map.entry(ErrorCode.ACCOUNT_DISABLED, 40301),
                Map.entry(ErrorCode.TENANT_SUSPENDED, 40302),
                Map.entry(ErrorCode.DISTRIBUTOR_PENDING, 40303),
                Map.entry(ErrorCode.DISTRIBUTOR_REJECTED, 40304),
                Map.entry(ErrorCode.DISTRIBUTOR_NOT_ACTIVE, 40305),
                Map.entry(ErrorCode.NOT_FOUND, 40400),
                Map.entry(ErrorCode.CONFLICT, 40900),
                Map.entry(ErrorCode.TENANT_CODE_EXISTS, 40901),
                Map.entry(ErrorCode.USERNAME_EXISTS, 40902),
                Map.entry(ErrorCode.ROLE_CODE_EXISTS, 40903),
                Map.entry(ErrorCode.ORDER_IDEMPOTENCY_CONFLICT, 40904),
                Map.entry(ErrorCode.COMMISSION_OVERRIDE_EXISTS, 40905),
                Map.entry(ErrorCode.UNPROCESSABLE_ENTITY, 42200),
                Map.entry(ErrorCode.ROLE_IMMUTABLE, 42201),
                Map.entry(ErrorCode.LAST_ADMIN_PROTECTED, 42202),
                Map.entry(ErrorCode.SELF_OPERATION_FORBIDDEN, 42203),
                Map.entry(ErrorCode.DISTRIBUTOR_TREE_CYCLE, 42204),
                Map.entry(ErrorCode.DISTRIBUTOR_TREE_DEPTH_EXCEEDED, 42205),
                Map.entry(ErrorCode.ORDER_AMOUNT_INVALID, 42206),
                Map.entry(ErrorCode.ORDER_STATE_INVALID, 42207),
                Map.entry(ErrorCode.REVERSE_AMOUNT_EXCEEDED, 42208),
                Map.entry(ErrorCode.REVERSE_QUANTITY_EXCEEDED, 42209),
                Map.entry(ErrorCode.SETTLEMENT_ACCOUNT_FROZEN, 42210),
                Map.entry(ErrorCode.SETTLEMENT_HAS_ARREARS, 42211),
                Map.entry(ErrorCode.SETTLEMENT_INSUFFICIENT_BALANCE, 42212),
                Map.entry(ErrorCode.WITHDRAWAL_IN_PROGRESS_EXISTS, 42213),
                Map.entry(ErrorCode.WITHDRAWAL_AMOUNT_INVALID, 42214),
                Map.entry(ErrorCode.WITHDRAWAL_STATE_INVALID, 42215),
                Map.entry(ErrorCode.SETTLEMENT_PENDING_WITHDRAW_BLOCKED, 42216),
                Map.entry(ErrorCode.COMMISSION_RULE_INVALID, 42217),
                Map.entry(ErrorCode.COMMISSION_RULE_ACTIVE_DELETE_FORBIDDEN, 42218),
                Map.entry(ErrorCode.EXPORT_ROW_LIMIT_EXCEEDED, 42219),
                Map.entry(ErrorCode.TOO_MANY_REQUESTS, 42900),
                Map.entry(ErrorCode.INTERNAL_ERROR, 50000));
        assertThat(Arrays.stream(ErrorCode.values())
                .collect(Collectors.toMap(e -> e, ErrorCode::code)))
                .isEqualTo(expected);
    }

    @Test
    void codesAndMessagesAreUnique() {
        Set<Integer> codes = Arrays.stream(ErrorCode.values()).map(ErrorCode::code).collect(Collectors.toSet());
        Set<String> messages = Arrays.stream(ErrorCode.values()).map(ErrorCode::message).collect(Collectors.toSet());
        assertThat(codes).hasSize(ErrorCode.values().length);
        assertThat(messages).hasSize(ErrorCode.values().length);
    }
}
