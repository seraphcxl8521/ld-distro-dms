package com.ld.dms.common.query;

import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SortDirTest {

    @Test
    void defaultsToDescWhenMissingOrBlank() {
        assertThat(SortDir.parse(null)).isEqualTo(SortDir.DESC);
        assertThat(SortDir.parse("")).isEqualTo(SortDir.DESC);
        assertThat(SortDir.parse("   ")).isEqualTo(SortDir.DESC);
    }

    @Test
    void parsesCaseInsensitively() {
        assertThat(SortDir.parse("asc")).isEqualTo(SortDir.ASC);
        assertThat(SortDir.parse("ASC")).isEqualTo(SortDir.ASC);
        assertThat(SortDir.parse(" AsC ")).isEqualTo(SortDir.ASC);
        assertThat(SortDir.parse("desc")).isEqualTo(SortDir.DESC);
    }

    @Test
    void rejectsIllegalValueWithBadRequest() {
        for (String illegal : new String[]{"up", "down", "asc,id", "1"}) {
            assertThatThrownBy(() -> SortDir.parse(illegal))
                    .isInstanceOf(BusinessException.class)
                    .extracting(e -> ((BusinessException) e).getErrorCode())
                    .isEqualTo(ErrorCode.BAD_REQUEST);
        }
    }
}
