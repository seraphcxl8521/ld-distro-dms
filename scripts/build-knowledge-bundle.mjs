#!/usr/bin/env node
/**
 * DMS KnowledgeBundle build entry.
 *
 * Corpus, route whitelist and gates live here; deterministic packaging and
 * zh-CN language checks come from @cxl-ai/knowledge-bundle-cli.
 */
import { existsSync } from 'node:fs'
import { mkdtemp, readFile, readdir, rm, writeFile, mkdir } from 'node:fs/promises'
import { createRequire } from 'node:module'
import { tmpdir } from 'node:os'
import path from 'node:path'
import { fileURLToPath, pathToFileURL } from 'node:url'

const __dirname = path.dirname(fileURLToPath(import.meta.url))
const ROOT = path.resolve(__dirname, '..')
const OUT_DIR = 'dms-app/src/main/resources/knowledge-bundle'
const CHECK_MODE = process.argv.includes('--check')

const ALLOWED_LATIN = [
  'AI', 'API', 'APP', 'B2B2C', 'CSV', 'DMS', 'H5', 'HTTP', 'HTTPS', 'ID', 'JSON',
  'JWT', 'MCP', 'N', 'OAUTH', 'PC', 'PDF', 'PII', 'SKU', 'SPU', 'T', 'TOKEN', 'URL',
  'Vue', 'Java', 'Maven', 'Flyway', 'MySQL', 'Redis', 'SaaS', 'Element', 'Playwright',
  'Mock', 'Agent',
]

const DMS_ENGLISH_REPLACEMENTS = [
  [/\bTenant\b/gi, '租户'],
  [/\bDistributor\b/gi, '分销商'],
  [/\bPlatform Admin\b/gi, '平台超级管理员'],
  [/\bPhase\s*1\b/gi, '一期'],
]

const HELP_MODULE_PREFIXES = [
  ['01-distributor', 'distributor'],
  ['02-orders', 'order'],
  ['03-commission', 'commission'],
  ['04-settlement', 'settlement'],
  ['05-system', 'system'],
  ['01-tenant-governance', 'platform'],
  ['02-platform-admins', 'platform'],
]

const ROUTE_MODULE_PREFIXES = [
  ['/tenant/workbench', 'workbench'],
  ['/tenant/distributors', 'distributor'],
  ['/tenant/distributor-tiers', 'distributor'],
  ['/tenant/orders', 'order'],
  ['/tenant/order-items', 'order'],
  ['/tenant/reverse-orders', 'order'],
  ['/tenant/commission', 'commission'],
  ['/tenant/settlement', 'settlement'],
  ['/tenant/system', 'system'],
  ['/platform/', 'platform'],
]

function kitPackageEntryCandidates(kitDir) {
  return [
    path.join(kitDir, 'packages/knowledge-bundle-cli/src/index.mjs'),
    path.join(kitDir, 'src/index.mjs'),
    path.join(kitDir, 'node_modules/@cxl-ai/knowledge-bundle-cli/src/index.mjs'),
  ]
}

function findEntryInDir(kitDir) {
  return kitPackageEntryCandidates(kitDir).find((candidate) => existsSync(candidate)) ?? null
}

function resolveCliEntry() {
  const configured = process.env.CXL_AI_COPILOT_KIT_DIR?.trim()
  if (configured) {
    const kitDir = path.isAbsolute(configured) ? configured : path.resolve(ROOT, configured)
    const entry = findEntryInDir(kitDir)
    if (!entry) {
      throw new Error(
        `CXL_AI_COPILOT_KIT_DIR=${kitDir} does not contain @cxl-ai/knowledge-bundle-cli`,
      )
    }
    return { entry, source: 'CXL_AI_COPILOT_KIT_DIR' }
  }
  try {
    const resolved = createRequire(import.meta.url).resolve('@cxl-ai/knowledge-bundle-cli')
    return { entry: resolved, source: 'node_modules' }
  } catch {
    // Fall through to the sibling kit checkout default.
  }
  const kitDir = [path.resolve(ROOT, '..', 'cxl-ai-copilot-kit'), path.resolve(ROOT, '..', '..', 'cxl-ai-copilot-kit')]
    .find((candidate) => existsSync(candidate)) ?? path.resolve(ROOT, '..', 'cxl-ai-copilot-kit')
  const entry = findEntryInDir(kitDir)
  if (entry) return { entry, source: kitDir }
  throw new Error(
    'Cannot resolve @cxl-ai/knowledge-bundle-cli. Set CXL_AI_COPILOT_KIT_DIR or check out ../cxl-ai-copilot-kit.',
  )
}

function stableCompare(a, b) {
  return a < b ? -1 : a > b ? 1 : 0
}

async function stageHelpDocs() {
  const sourceDirs = ['docs/help/tenant', 'docs/help/platform']
  const files = []
  for (const relativeDir of sourceDirs) {
    const dir = path.join(ROOT, relativeDir)
    const entries = await readdir(dir, { withFileTypes: true }).catch(() => [])
    for (const entry of entries) {
      if (!entry.isFile() || !entry.name.endsWith('.md')) continue
      files.push({ relativePath: `${relativeDir}/${entry.name}`, fullPath: path.join(dir, entry.name), name: entry.name })
    }
  }
  files.sort((a, b) => stableCompare(a.relativePath, b.relativePath))
  if (files.length === 0) {
    console.warn('docs/help/tenant 与 docs/help/platform 暂无 Markdown 文档，本次仅编译规格与术语语料')
    return null
  }
  const seen = new Map()
  const stagingDir = await mkdtemp(path.join(tmpdir(), 'dms-knowledge-help-'))
  for (const file of files) {
    if (seen.has(file.name)) {
      throw new Error(`Duplicate help doc file name: ${file.name} (${seen.get(file.name)} and ${file.relativePath})`)
    }
    seen.set(file.name, file.relativePath)
    await writeFile(path.join(stagingDir, file.name), await readFile(file.fullPath))
  }
  return { stagingDir, count: files.length }
}

function unquoteList(expression) {
  const values = []
  const regex = /['"]([^'"]+)['"]/g
  let match
  while ((match = regex.exec(expression)) !== null) values.push(match[1])
  return values
}

function routeModule(routePath) {
  const matched = ROUTE_MODULE_PREFIXES.find(([prefix]) => routePath.startsWith(prefix))
  if (matched) return matched[1]
  const first = routePath.split('/').filter(Boolean)[0] ?? 'general'
  return first
}

async function extractRoutes({ rootDir, readFile, readdir: readdirFromKit }) {
  const modulesDir = 'frontend-admin/src/router/modules'
  const entries = await readdirFromKit(modulesDir).catch(() => [])
  const files = entries
    .filter((name) => typeof name === 'string' && name.endsWith('.ts'))
    .sort(stableCompare)
  const routes = []
  for (const file of files) {
    const source = await readFile(`${modulesDir}/${file}`)
    const objectRegex = /\{\s*path:\s*['"]([^'"]+)['"][\s\S]*?meta:\s*\{([\s\S]*?)\}\s*,?\s*\}/g
    let match
    while ((match = objectRegex.exec(source)) !== null) {
      const routePath = match[1]
      const meta = match[2]
      if (!routePath.startsWith('/tenant/') && !routePath.startsWith('/platform/')) continue
      if (routePath.includes(':')) continue
      const channel = /channel:\s*['"]([^'"]+)['"]/.exec(meta)?.[1]
      const title = /title:\s*['"]([^'"]+)['"]/.exec(meta)?.[1]
      if (!channel || !title) continue
      const audience = channel === 'platform' ? ['PLATFORM'] : ['TENANT']
      const permissionMatch = /permission:\s*(\[[^\]]*\]|['"][^'"]+['"])/.exec(meta)
      let authorities = permissionMatch ? unquoteList(permissionMatch[1]) : []
      if (authorities.length === 0 && channel === 'platform') authorities = ['PLATFORM_ADMIN']
      routes.push({
        path: routePath,
        title,
        module: routeModule(routePath),
        authorities: [...new Set(authorities)].sort(stableCompare),
        audience,
      })
    }
  }
  if (routes.length === 0) {
    throw new Error(`No /tenant/* or /platform/* routes extracted from ${path.join(rootDir, modulesDir)}`)
  }
  return routes
}

function checkSchemaVersion(bundle) {
  if (bundle.schemaVersion !== 2) {
    throw new Error(`Unsupported KnowledgeBundle schemaVersion: ${bundle.schemaVersion}`)
  }
}

async function readIfExists(filePath) {
  try {
    return await readFile(filePath)
  } catch (error) {
    if (error.code === 'ENOENT') return null
    throw error
  }
}

async function main() {
  const { entry, source } = resolveCliEntry()
  const cli = await import(pathToFileURL(entry).href)
  if (typeof cli.buildKnowledgeBundleArtifacts !== 'function') {
    throw new Error(`Invalid knowledge-bundle-cli module: ${entry}`)
  }
  const staged = await stageHelpDocs()
  try {
    const config = {
      version: '1.0.0',
      generator: 'scripts/build-knowledge-bundle.mjs',
      outDir: OUT_DIR,
      sanitize: {
        allowedLatin: ALLOWED_LATIN,
        replacements: DMS_ENGLISH_REPLACEMENTS,
      },
      languageGate: { mode: 'zh-CN-strict' },
      ...(staged
        ? {
            helpDocs: {
              dir: staged.stagingDir,
              modulePrefixes: HELP_MODULE_PREFIXES,
              maxChunkChars: 1400,
              priority: 3,
            },
          }
        : {}),
      specs: {
        dir: 'docs/product-specs',
        ignore: ['index.md', 'new-user-onboarding.md'],
        maxChunkChars: 900,
        priority: 2,
        // core-business-flows.md 使用 `- **状态**：Approved` 格式，语料目录只保留该篇已批准规格。
        statusFilter: null,
      },
      glossary: {
        path: 'GLOSSARY.md',
        pattern: /^\*\*(.+?)\s*[（(](.+?)[）)]\*\*[:：]\s*$/,
      },
      routes: { extractor: extractRoutes },
      coverage: {
        requireExplicitRouteAuthorities: true,
        publicRoutes: ['/tenant/workbench', '/tenant/profile/agent-grants'],
        requireGlossary: true,
      },
    }
    const artifacts = await cli.buildKnowledgeBundleArtifacts(config, ROOT)
    checkSchemaVersion(artifacts.bundle)

    const manifestText = JSON.stringify(artifacts.manifest, null, 2) + '\n'
    const outDir = artifacts.outDir
    const bundlePath = path.join(outDir, 'knowledge-bundle.json.gz')
    const manifestPath = path.join(outDir, 'manifest.json')

    if (CHECK_MODE) {
      const [existingBundle, existingManifest] = await Promise.all([
        readIfExists(bundlePath),
        readIfExists(manifestPath),
      ])
      if (!existingBundle || !existingManifest) {
        throw new Error(`缺少知识包生成物：${path.relative(ROOT, outDir)}（请先运行 make build-knowledge）`)
      }
      if (!existingBundle.equals(artifacts.compressed)) {
        throw new Error('知识包 knowledge-bundle.json.gz 与当前语料不一致，请运行 make build-knowledge 重新生成')
      }
      if (existingManifest.toString('utf8') !== manifestText) {
        throw new Error('知识包 manifest.json 与当前语料不一致，请运行 make build-knowledge 重新生成')
      }
      console.log(`KnowledgeBundle check passed: ${path.relative(ROOT, outDir)}`)
    } else {
      await rm(outDir, { recursive: true, force: true })
      await mkdir(outDir, { recursive: true })
      await writeFile(bundlePath, artifacts.compressed)
      await writeFile(manifestPath, manifestText, 'utf8')
      console.log(`KnowledgeBundle written to ${path.relative(ROOT, outDir)}`)
    }

    const { manifest } = artifacts
    console.log(`cli=${source} (${entry})`)
    console.log(
      `chunks=${manifest.chunkCount} helpDocs=${manifest.helpDocCount} specDocs=${manifest.specDocCount} routes=${manifest.routeCount} glossary=${manifest.glossaryCount} unsupported=${manifest.unsupportedCount} guards=${manifest.guardCount}`,
    )
    console.log(`bundleBytes=${manifest.bundleBytes} payloadBytes=${manifest.payloadBytes}`)
    console.log(`manifest.sha256=${manifest.sha256}`)
  } finally {
    if (staged) await rm(staged.stagingDir, { recursive: true, force: true })
  }
}

main().catch((error) => {
  console.error(error)
  process.exit(1)
})
