package com.ld.dms.distributor.domain;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class DistributorCodeGeneratorTest {

    private static final String INVITE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    @Test
    void distributorNoHasPrefixAndTwelveUppercaseAlphanumerics() {
        for (int i = 0; i < 50; i++) {
            String no = DistributorCodeGenerator.generateDistributorNo();
            assertThat(no).matches("^DST[0-9A-Z]{12}$");
        }
    }

    @Test
    void inviteCodeIsEightUnambiguousCharsAndVaries() {
        Set<String> codes = new HashSet<>();
        for (int i = 0; i < 200; i++) {
            String code = DistributorCodeGenerator.generateInviteCode();
            assertThat(code).hasSize(8).matches("^[" + INVITE_ALPHABET + "]{8}$");
            assertThat(code).doesNotContain("0", "O", "1", "I");
            codes.add(code);
        }
        assertThat(codes.size()).isGreaterThan(150);
    }
}
