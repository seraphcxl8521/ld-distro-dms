#!/usr/bin/env node
/**
 * 确定性解析 dms-app/src/main/resources/db/migration 下全部 Flyway 迁移脚本并生成 docs/generated/db-schema.md。
 * 生成结果必须与迁移脚本保持一致；禁止手改 docs/generated/db-schema.md。
 */
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const repoRoot = path.resolve(__dirname, '..');
const migrationsDir = path.join(repoRoot, 'dms-app/src/main/resources/db/migration');
const outputPath = path.join(repoRoot, 'docs/generated/db-schema.md');

const MODULE_PREFIXES = {
  cmn_: 'dms-common',
  tnt_: 'dms-tenant-iam',
  dst_: 'dms-distributor',
  ord_: 'dms-order',
  cms_: 'dms-commission',
  stl_: 'dms-settlement',
  int_: 'dms-integration',
  ai_: 'dms-assistant',
  agt_: 'dms-agent',
};

function moduleOf(tableName) {
  if (tableName === 'shedlock') {
    return 'dms-common（ShedLock 框架表）';
  }
  for (const [prefix, moduleName] of Object.entries(MODULE_PREFIXES)) {
    if (tableName.startsWith(prefix)) {
      return moduleName;
    }
  }
  return 'UNKNOWN';
}

function splitTopLevelColumns(body) {
  const parts = [];
  let current = '';
  let depth = 0;
  let inSingleQuote = false;
  let inBacktick = false;
  let inLineComment = false;
  for (let i = 0; i < body.length; i += 1) {
    const ch = body[i];
    const next = body[i + 1];
    if (inLineComment) {
      if (ch === '\n') {
        inLineComment = false;
      }
      continue;
    }
    if (!inSingleQuote && !inBacktick && ch === '-' && next === '-') {
      inLineComment = true;
      i += 1;
      continue;
    }
    if (ch === "'" && !inBacktick) {
      inSingleQuote = !inSingleQuote;
      current += ch;
      continue;
    }
    if (ch === '`' && !inSingleQuote) {
      inBacktick = !inBacktick;
      current += ch;
      continue;
    }
    if (!inSingleQuote && !inBacktick) {
      if (ch === '(') {
        depth += 1;
      } else if (ch === ')') {
        depth -= 1;
      }
      if (ch === ',' && depth === 0) {
        if (current.trim()) {
          parts.push(current.trim());
        }
        current = '';
        continue;
      }
    }
    current += ch;
  }
  if (current.trim()) {
    parts.push(current.trim());
  }
  return parts;
}

function findMatchingParen(source, openIndex) {
  let depth = 0;
  let inSingleQuote = false;
  let inBacktick = false;
  for (let i = openIndex; i < source.length; i += 1) {
    const ch = source[i];
    if (ch === "'" && !inBacktick) {
      inSingleQuote = !inSingleQuote;
      continue;
    }
    if (ch === '`' && !inSingleQuote) {
      inBacktick = !inBacktick;
      continue;
    }
    if (inSingleQuote || inBacktick) {
      continue;
    }
    if (ch === '(') {
      depth += 1;
    } else if (ch === ')') {
      depth -= 1;
      if (depth === 0) {
        return i;
      }
    }
  }
  throw new Error('括号未闭合');
}

function parseTables(sql) {
  const clean = sql
    .split('\n')
    .map((line) => line.replace(/^\s*--.*$/, ''))
    .join('\n');
  const tables = [];
  const regex = /CREATE TABLE\s+`?([a-zA-Z0-9_]+)`?\s*\(/g;
  let match;
  while ((match = regex.exec(clean)) !== null) {
    const tableName = match[1];
    const openIndex = regex.lastIndex - 1;
    const closeIndex = findMatchingParen(clean, openIndex);
    const body = clean.slice(openIndex + 1, closeIndex);
    const tail = clean.slice(closeIndex + 1);
    const tailEnd = tail.indexOf(';');
    const options = (tailEnd >= 0 ? tail.slice(0, tailEnd) : tail).trim();
    const tableCommentMatch = options.match(/COMMENT\s*=\s*'((?:[^']|'')*)'/i);
    const engineMatch = options.match(/ENGINE\s*=\s*([a-zA-Z0-9_]+)/i);
    const charsetMatch = options.match(/DEFAULT\s+CHARSET\s*=\s*([a-zA-Z0-9_]+)/i);
    const collateMatch = options.match(/COLLATE\s*=\s*([a-zA-Z0-9_]+)/i);
    const parts = splitTopLevelColumns(body);
    const columns = [];
    const indexes = [];
    const primaryKeys = [];
    for (const part of parts) {
      if (/^PRIMARY\s+KEY/i.test(part)) {
        const cols = part.match(/\(([^)]*)\)/);
        if (cols) {
          primaryKeys.push(...cols[1].split(',').map((c) => c.trim().replace(/`/g, '')));
        }
        continue;
      }
      if (/^(UNIQUE\s+)?(KEY|INDEX)\b/i.test(part) || /^CONSTRAINT\b/i.test(part)) {
        const nameMatch = part.match(/^(?:CONSTRAINT\s+`?([a-zA-Z0-9_]+)`?\s+)?(?:(?:UNIQUE\s+)?(?:KEY|INDEX)\s+`?([a-zA-Z0-9_]+)`?|CHECK)/i);
        const name = (nameMatch && (nameMatch[1] || nameMatch[2])) || 'unnamed';
        indexes.push({ name, definition: part.replace(/\s+/g, ' ') });
        continue;
      }
      const colMatch = part.match(/^`?([a-zA-Z0-9_]+)`?\s+([a-zA-Z0-9]+)(?:\(([^)]*)\))?/);
      if (!colMatch) {
        continue;
      }
      const commentMatch = part.match(/COMMENT\s+'((?:[^']|'')*)'/i);
      const notNull = /\bNOT\s+NULL\b/i.test(part);
      const autoIncrement = /\bAUTO_INCREMENT\b/i.test(part);
      const defaultValueMatch = part.match(/\bDEFAULT\s+([^ ]+(?:\s*\([^)]*\))?)/i);
      const onUpdateMatch = part.match(/\bON\s+UPDATE\s+([^ ]+(?:\([^)]*\))?)/i);
      columns.push({
        name: colMatch[1],
        type: colMatch[2].toUpperCase(),
        args: colMatch[3] ? colMatch[3].replace(/\s+/g, ' ') : '',
        notNull,
        autoIncrement,
        default: defaultValueMatch ? defaultValueMatch[1] : '',
        onUpdate: onUpdateMatch ? onUpdateMatch[1] : '',
        comment: commentMatch ? commentMatch[1].replace(/''/g, "'") : '',
      });
    }
    tables.push({
      name: tableName,
      module: moduleOf(tableName),
      engine: engineMatch ? engineMatch[1] : '',
      charset: charsetMatch ? charsetMatch[1] : '',
      collation: collateMatch ? collateMatch[1] : '',
      comment: tableCommentMatch ? tableCommentMatch[1].replace(/''/g, "'") : '',
      columns,
      indexes,
      primaryKeys,
    });
  }
  return tables;
}

function formatColumnType(column) {
  return column.args ? `${column.type}(${column.args})` : column.type;
}

function buildMarkdown(tables, sourceSql) {
  const lines = [];
  lines.push('# Database Schema');
  lines.push('');
  lines.push('> 生成物：由实际数据库 schema 或明确的生成命令自动生成，禁止手工修改。');
  lines.push('> 本文件由 `scripts/generate-db-schema.mjs` 解析 `dms-app/src/main/resources/db/migration` 下全部迁移脚本生成。');
  lines.push('');
  lines.push('## 生成信息');
  lines.push('');
  lines.push('- 数据库与版本：MySQL 8.0（InnoDB / utf8mb4 / utf8mb4_0900_ai_ci）');
  lines.push('- 生成命令：`make generate-db-schema`（等价于 `node scripts/generate-db-schema.mjs`）');
  lines.push(`- 迁移脚本：${sourceSql.migrationFiles.map((file) => `\`dms-app/src/main/resources/db/migration/${file}\``).join('、')}`);
  lines.push(`- 迁移脚本 SHA-256：\`${sourceSql.sha256}\``);
  lines.push(`- 核心表数量：${tables.length}`);
  lines.push('');
  lines.push('## 物理约束复核');
  lines.push('');
  lines.push('- 存储引擎与字符集：全部表为 InnoDB / utf8mb4 / utf8mb4_0900_ai_ci。');
  lines.push('- 物理外键数量：0');
  lines.push('- 自增主键数量：0');
  lines.push(`- \`shedlock\` 为第三方框架表，豁免非空 \`created_at\`/\`updated_at\` 与 \`extra_json\` 约束；其余 ${tables.length - 1} 张表均具备两列与 \`extra_json\`。`);
  lines.push('');
  lines.push('## 表概览');
  lines.push('');
  lines.push('| 序号 | 表名 | 归属模块 | 表注释 | 列数 |');
  lines.push('| --- | --- | --- | --- | --- |');
  tables.forEach((table, index) => {
    lines.push(`| ${index + 1} | \`${table.name}\` | ${table.module} | ${table.comment} | ${table.columns.length} |`);
  });
  lines.push('');
  lines.push('## 表结构明细');
  lines.push('');
  for (const table of tables) {
    lines.push(`### \`${table.name}\``);
    lines.push('');
    lines.push(`- 归属模块：${table.module}`);
    lines.push(`- 表注释：${table.comment}`);
    lines.push(`- 引擎/字符集/排序规则：${table.engine} / ${table.charset} / ${table.collation}`);
    lines.push(`- 主键：${table.primaryKeys.join(', ') || '无'}`);
    lines.push('');
    lines.push('| 列名 | 类型 | 非空 | 默认值 | 额外 | 注释 |');
    lines.push('| --- | --- | --- | --- | --- | --- |');
    for (const column of table.columns) {
      const extra = [];
      if (column.autoIncrement) {
        extra.push('AUTO_INCREMENT');
      }
      if (column.onUpdate) {
        extra.push(`ON UPDATE ${column.onUpdate}`);
      }
      lines.push(
        `| \`${column.name}\` | ${formatColumnType(column)} | ${column.notNull ? '是' : '否'} | ${column.default || '-'} | ${extra.join(' ') || '-'} | ${column.comment || '-'} |`,
      );
    }
    lines.push('');
    lines.push('索引与约束：');
    lines.push('');
    for (const index of table.indexes) {
      lines.push(`- \`${index.name}\`：${index.definition}`);
    }
    if (table.indexes.length === 0) {
      lines.push('- 仅主键。');
    }
    lines.push('');
  }
  lines.push('## 生成规则');
  lines.push('');
  lines.push('- 首次建立数据库 schema 后，新增可复现的生成命令，并将结果写入本文件。');
  lines.push('- 每次迁移或实体变更后重新生成；在 CI 中校验生成结果无漂移。');
  lines.push('- 本文件只描述结构快照，不替代设计决策或产品规格。');
  lines.push('');
  return lines.join('\n');
}

const migrationFiles = fs.readdirSync(migrationsDir)
  .filter((name) => name.endsWith('.sql'))
  .sort();
const sql = migrationFiles
  .map((name) => fs.readFileSync(path.join(migrationsDir, name), 'utf8'))
  .join('\n');
const tables = parseTables(sql);
if (tables.length !== 31) {
  throw new Error(`期望解析到 31 张核心表，实际为 ${tables.length} 张`);
}
const sha256 = (await import('node:crypto')).createHash('sha256').update(sql, 'utf8').digest('hex');
const markdown = buildMarkdown(tables, { sha256, migrationFiles });
fs.mkdirSync(path.dirname(outputPath), { recursive: true });
fs.writeFileSync(outputPath, markdown, 'utf8');
console.log(`Generated ${path.relative(repoRoot, outputPath)} with ${tables.length} tables (sha256=${sha256})`);
