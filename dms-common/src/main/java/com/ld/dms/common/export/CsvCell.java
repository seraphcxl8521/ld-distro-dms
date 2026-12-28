package com.ld.dms.common.export;

import java.util.Objects;

/**
 * CSV 单元格：TEXT 启用公式注入防护，NUMBER 按原值输出（如负数金额 -5.00）。
 */
public record CsvCell(Kind kind, String value) {

    public enum Kind {
        TEXT,
        NUMBER
    }

    public CsvCell {
        Objects.requireNonNull(kind, "kind");
    }

    public static CsvCell text(String value) {
        return new CsvCell(Kind.TEXT, value);
    }

    public static CsvCell number(String value) {
        return new CsvCell(Kind.NUMBER, value);
    }
}
