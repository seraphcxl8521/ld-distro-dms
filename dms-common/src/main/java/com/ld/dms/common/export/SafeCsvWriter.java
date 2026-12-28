package com.ld.dms.common.export;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;

/**
 * 流式安全 CSV 写入器：UTF-8 BOM、RFC-4180 转义、防 Excel 公式注入、CRLF 行尾。
 */
public final class SafeCsvWriter implements AutoCloseable {

    private static final byte[] UTF8_BOM = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
    private static final String FORMULA_PREFIXES = "=+-@\t\r";

    private final Writer writer;

    public SafeCsvWriter(OutputStream out) throws IOException {
        Objects.requireNonNull(out, "out");
        out.write(UTF8_BOM);
        this.writer = new BufferedWriter(new OutputStreamWriter(out, StandardCharsets.UTF_8));
    }

    public void writeHeader(List<String> headers) throws IOException {
        Objects.requireNonNull(headers, "headers");
        writeLine(headers.stream().map(header -> formatCell(header, true)).toList());
    }

    public void writeRow(List<CsvCell> cells) throws IOException {
        Objects.requireNonNull(cells, "cells");
        writeLine(cells.stream()
                .map(cell -> formatCell(cell.value(), cell.kind() == CsvCell.Kind.TEXT))
                .toList());
    }

    public void flush() throws IOException {
        writer.flush();
    }

    @Override
    public void close() throws IOException {
        writer.close();
    }

    private void writeLine(List<String> formattedCells) throws IOException {
        String line = String.join(",", formattedCells) + "\r\n";
        writer.write(line);
    }

    private static String formatCell(String raw, boolean protectFormula) {
        String value = raw == null ? "" : raw;
        if (protectFormula && !value.isEmpty() && FORMULA_PREFIXES.indexOf(value.charAt(0)) >= 0) {
            value = "'" + value;
        }
        if (needsQuote(value)) {
            return '"' + value.replace("\"", "\"\"") + '"';
        }
        return value;
    }

    private static boolean needsQuote(String value) {
        return value.indexOf(',') >= 0
                || value.indexOf('"') >= 0
                || value.indexOf('\r') >= 0
                || value.indexOf('\n') >= 0;
    }
}
