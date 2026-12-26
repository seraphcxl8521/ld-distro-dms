package com.ld.dms.app.arch;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 测试用确定性 DDL 解析器：解析 V1__init_schema.sql 的建表语句、列、索引与约束。
 * 与 scripts/generate-db-schema.mjs 保持同一解析语义。
 */
final class SqlSchemaParser {

    private static final Pattern CREATE_TABLE = Pattern.compile(
            "CREATE\\s+TABLE\\s+`?([a-zA-Z0-9_]+)`?\\s*\\(", Pattern.CASE_INSENSITIVE);

    private SqlSchemaParser() {
    }

    static List<TableDef> parse(String sql) {
        String clean = stripLineComments(sql);
        List<TableDef> tables = new ArrayList<>();
        Matcher matcher = CREATE_TABLE.matcher(clean);
        while (matcher.find()) {
            String tableName = matcher.group(1);
            int openIndex = matcher.end() - 1;
            int closeIndex = findMatchingParen(clean, openIndex);
            String body = clean.substring(openIndex + 1, closeIndex);
            String tail = clean.substring(closeIndex + 1);
            int tailEnd = tail.indexOf(';');
            String options = (tailEnd >= 0 ? tail.substring(0, tailEnd) : tail).trim();
            String tableComment = firstGroup(options, "COMMENT\\s*=\\s*'((?:[^']|'')*)'");
            String engine = firstGroup(options, "ENGINE\\s*=\\s*([a-zA-Z0-9_]+)");
            String charset = firstGroup(options, "DEFAULT\\s+CHARSET\\s*=\\s*([a-zA-Z0-9_]+)");
            String collation = firstGroup(options, "COLLATE\\s*=\\s*([a-zA-Z0-9_]+)");
            List<ColumnDef> columns = new ArrayList<>();
            List<IndexDef> indexes = new ArrayList<>();
            for (String part : splitTopLevel(body)) {
                if (part.toUpperCase().startsWith("PRIMARY KEY")) {
                    continue;
                }
                if (part.toUpperCase().startsWith("UNIQUE")
                        || part.toUpperCase().startsWith("KEY ")
                        || part.toUpperCase().startsWith("KEY`")
                        || part.toUpperCase().startsWith("INDEX")
                        || part.toUpperCase().startsWith("CONSTRAINT")) {
                    String name = firstGroup(part,
                            "(?:CONSTRAINT\\s+`?([a-zA-Z0-9_]+)`?|(?:UNIQUE\\s+)?(?:KEY|INDEX)\\s+`?([a-zA-Z0-9_]+)`?)");
                    indexes.add(new IndexDef(name, part.replaceAll("\\s+", " ")));
                    continue;
                }
                Matcher colMatcher = Pattern.compile(
                        "^`?([a-zA-Z0-9_]+)`?\\s+([a-zA-Z0-9]+)(?:\\(([^)]*)\\))?", Pattern.CASE_INSENSITIVE)
                        .matcher(part);
                if (!colMatcher.find()) {
                    continue;
                }
                String comment = firstGroup(part, "COMMENT\\s+'((?:[^']|'')*)'");
                boolean notNull = Pattern.compile("\\bNOT\\s+NULL\\b", Pattern.CASE_INSENSITIVE).matcher(part).find();
                boolean autoIncrement = Pattern.compile("\\bAUTO_INCREMENT\\b", Pattern.CASE_INSENSITIVE).matcher(part).find();
                columns.add(new ColumnDef(
                        colMatcher.group(1),
                        colMatcher.group(2).toUpperCase(),
                        colMatcher.group(3) == null ? "" : colMatcher.group(3).replaceAll("\\s+", " "),
                        notNull,
                        autoIncrement,
                        comment == null ? "" : comment.replace("''", "'")));
            }
            tables.add(new TableDef(tableName, engine, charset, collation,
                    tableComment == null ? "" : tableComment.replace("''", "'"), columns, indexes));
        }
        return tables;
    }

    private static String stripLineComments(String sql) {
        StringBuilder sb = new StringBuilder();
        for (String line : sql.split("\n", -1)) {
            String trimmed = line.trim();
            if (trimmed.startsWith("--")) {
                sb.append('\n');
            } else {
                sb.append(line).append('\n');
            }
        }
        return sb.toString();
    }

    private static int findMatchingParen(String source, int openIndex) {
        int depth = 0;
        boolean inSingleQuote = false;
        boolean inBacktick = false;
        for (int i = openIndex; i < source.length(); i++) {
            char ch = source.charAt(i);
            if (ch == '\'' && !inBacktick) {
                inSingleQuote = !inSingleQuote;
                continue;
            }
            if (ch == '`' && !inSingleQuote) {
                inBacktick = !inBacktick;
                continue;
            }
            if (inSingleQuote || inBacktick) {
                continue;
            }
            if (ch == '(') {
                depth++;
            } else if (ch == ')') {
                depth--;
                if (depth == 0) {
                    return i;
                }
            }
        }
        throw new IllegalStateException("SQL 建表括号未闭合");
    }

    private static List<String> splitTopLevel(String body) {
        List<String> parts = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        int depth = 0;
        boolean inSingleQuote = false;
        boolean inBacktick = false;
        for (int i = 0; i < body.length(); i++) {
            char ch = body.charAt(i);
            if (ch == '\'' && !inBacktick) {
                inSingleQuote = !inSingleQuote;
                current.append(ch);
                continue;
            }
            if (ch == '`' && !inSingleQuote) {
                inBacktick = !inBacktick;
                current.append(ch);
                continue;
            }
            if (!inSingleQuote && !inBacktick) {
                if (ch == '(') {
                    depth++;
                } else if (ch == ')') {
                    depth--;
                }
                if (ch == ',' && depth == 0) {
                    if (!current.toString().trim().isEmpty()) {
                        parts.add(current.toString().trim());
                    }
                    current.setLength(0);
                    continue;
                }
            }
            current.append(ch);
        }
        if (!current.toString().trim().isEmpty()) {
            parts.add(current.toString().trim());
        }
        return parts;
    }

    private static String firstGroup(String source, String regex) {
        Matcher matcher = Pattern.compile(regex, Pattern.CASE_INSENSITIVE).matcher(source);
        if (!matcher.find()) {
            return null;
        }
        if (matcher.groupCount() >= 2 && matcher.group(1) == null && matcher.group(2) != null) {
            return matcher.group(2);
        }
        return matcher.group(1);
    }

    record TableDef(String name, String engine, String charset, String collation,
                    String comment, List<ColumnDef> columns, List<IndexDef> indexes) {
    }

    record ColumnDef(String name, String type, String args, boolean notNull,
                     boolean autoIncrement, String comment) {
    }

    record IndexDef(String name, String definition) {
    }
}
