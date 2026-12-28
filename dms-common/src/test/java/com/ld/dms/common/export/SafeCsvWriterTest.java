package com.ld.dms.common.export;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SafeCsvWriterTest {

    private static byte[] write(List<String> headers, List<List<CsvCell>> rows) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (SafeCsvWriter writer = new SafeCsvWriter(out)) {
            writer.writeHeader(headers);
            for (List<CsvCell> row : rows) {
                writer.writeRow(row);
                writer.flush();
            }
        }
        return out.toByteArray();
    }

    private static String writeText(List<String> headers, List<List<CsvCell>> rows) throws IOException {
        return new String(write(headers, rows), StandardCharsets.UTF_8);
    }

    @Test
    void writesUtf8BomAndCrlfLineEndings() throws IOException {
        byte[] bytes = write(List.of("订单号", "金额（元）"), List.of(List.of(
                CsvCell.text("SO202612280001"), CsvCell.number("123.45"))));

        assertThat(Arrays.copyOf(bytes, 3)).containsExactly(0xEF, 0xBB, 0xBF);
        String text = new String(bytes, 3, bytes.length - 3, StandardCharsets.UTF_8);
        assertThat(text).isEqualTo("订单号,金额（元）\r\nSO202612280001,123.45\r\n");
    }

    @Test
    void escapesCommaQuoteCrAndLfPerRfc4180() throws IOException {
        String text = writeText(List.of("a", "b", "c", "d"), List.of(List.of(
                CsvCell.text("x,y"),
                CsvCell.text("say \"hi\""),
                CsvCell.text("line1\nline2"),
                CsvCell.text("cr\rhere"))));

        String row = text.split("\r\n", -1)[1] + "\r\n";
        assertThat(row).isEqualTo("\"x,y\",\"say \"\"hi\"\"\",\"line1\nline2\",\"cr\rhere\"\r\n");
    }

    @Test
    void prefixesAllSixFormulaInjectionCharactersForTextCells() throws IOException {
        List<String> payloads = List.of("=1+1", "+cmd", "-2+3", "@SUM(A1)", "\t=1+1", "\r=1+1");
        String text = writeText(
                List.of("v"),
                payloads.stream().map(p -> List.of(CsvCell.text(p))).toList());

        String[] lines = text.substring(1).split("\r\n");
        assertThat(lines[1]).isEqualTo("'=1+1");
        assertThat(lines[2]).isEqualTo("'+cmd");
        assertThat(lines[3]).isEqualTo("'-2+3");
        assertThat(lines[4]).isEqualTo("'@SUM(A1)");
        assertThat(lines[5]).isEqualTo("'\t=1+1");
        assertThat(lines[6]).isEqualTo("\"'\r=1+1\"");
    }

    @Test
    void doesNotPrefixNumericCellsOrBreakNegativeAmounts() throws IOException {
        String text = writeText(
                List.of("金额（元）", "比例（%）"),
                List.of(
                        List.of(CsvCell.number("-5.00"), CsvCell.number("-1.00%")),
                        List.of(CsvCell.number("0.00"), CsvCell.number("12.50%"))));

        String[] lines = text.substring(1).split("\r\n");
        assertThat(lines[1]).isEqualTo("-5.00,-1.00%");
        assertThat(lines[2]).isEqualTo("0.00,12.50%");
    }

    @Test
    void keepsLongSnowflakeIdsAndLeadingZeroCodesIntact() throws IOException {
        String snowflake = "7319458273645189120";
        String orderNo = "001234567890123456";

        String text = writeText(
                List.of("id", "orderNo"),
                List.of(List.of(CsvCell.text(snowflake), CsvCell.text(orderNo))));

        assertThat(text.substring(1).split("\r\n")[1]).isEqualTo(snowflake + "," + orderNo);
    }

    @Test
    void writesEmptyAndNullCellsAsBlank() throws IOException {
        String text = writeText(
                List.of("a", "b", "c"),
                List.of(Arrays.asList(CsvCell.text(null), CsvCell.text(""), CsvCell.number(null))));

        assertThat(text.substring(1).split("\r\n")[1]).isEqualTo(",,");
    }

    @Test
    void flushMakesRowsVisibleBeforeClose() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        SafeCsvWriter writer = new SafeCsvWriter(out);
        writer.writeHeader(List.of("a"));
        writer.writeRow(List.of(CsvCell.text("1")));
        writer.flush();

        assertThat(out.toString(StandardCharsets.UTF_8)).isEqualTo("\uFEFFa\r\n1\r\n");
        writer.close();
    }
}
