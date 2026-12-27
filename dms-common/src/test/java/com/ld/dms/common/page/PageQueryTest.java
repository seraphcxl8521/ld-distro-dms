package com.ld.dms.common.page;

import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PageQueryTest {

    @Test
    void defaultsWhenParametersAreMissing() {
        PageQuery query = PageQuery.of(null, null);
        assertThat(query.pageNo()).isEqualTo(1);
        assertThat(query.pageSize()).isEqualTo(20);
        assertThat(query.validate()).isSameAs(query);
        assertThat(query.offset()).isZero();
    }

    @Test
    void computesZeroBasedOffset() {
        assertThat(new PageQuery(1, 20).validate().offset()).isZero();
        assertThat(new PageQuery(3, 20).validate().offset()).isEqualTo(40L);
        assertThat(new PageQuery(100, 100).validate().offset()).isEqualTo(9_900L);
    }

    @Test
    void rejectsInvalidPageNoAndPageSize() {
        for (PageQuery invalid : List.of(
                new PageQuery(0, 20),
                new PageQuery(-1, 20),
                new PageQuery(1, 0),
                new PageQuery(1, 101))) {
            assertThatThrownBy(invalid::validate)
                    .isInstanceOf(BusinessException.class)
                    .extracting(e -> ((BusinessException) e).getErrorCode())
                    .isEqualTo(ErrorCode.BAD_REQUEST);
        }
    }

    @Test
    void pageResultExposesStandardFieldsAndDefensiveCopy() {
        List<String> source = new java.util.ArrayList<>(List.of("a", "b"));
        PageResult<String> result = new PageResult<>(source, 2L, 1, 20);
        source.add("c");

        assertThat(result.items()).containsExactly("a", "b");
        assertThat(result.total()).isEqualTo(2L);
        assertThat(result.pageNo()).isEqualTo(1);
        assertThat(result.pageSize()).isEqualTo(20);
        assertThat(new PageResult<String>(null, 0L, 1, 20).items()).isEmpty();
    }
}
