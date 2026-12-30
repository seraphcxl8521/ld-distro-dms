package com.ld.dms.assistant.spi;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class DmsIdGeneratorTest {

    @Test
    void generatesPositiveUniqueSnowflakeIds() {
        DmsIdGenerator generator = new DmsIdGenerator();
        Set<Long> ids = new HashSet<>();
        for (int i = 0; i < 100; i += 1) {
            long id = generator.nextId();
            assertThat(id).isPositive();
            ids.add(id);
        }
        assertThat(ids).hasSize(100);
    }
}
