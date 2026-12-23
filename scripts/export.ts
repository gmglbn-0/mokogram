import { createHash } from 'node:crypto'
import fs from 'node:fs/promises'
import { join, relative } from 'node:path'
import process from 'node:process'
import { patchesDir, rootDir } from './config.js'
import {
  cd,
  ensureDir,
  extractWorktreeArg,
  generateStablePatchFromCommit,
  getAllPatchCommitIds,
  getAppliedPatchNames,
  parsePatchName,
  resolveFromRoot,
  step,
  success,
  warn,
  writeSeries,
} from './lib.js'

interface CacheEntry {
  commitId: string
  hash: string
}

async function listFilesRecursive(dir: string): Promise<string[]> {
  const entries = await fs.readdir(dir, { withFileTypes: true }).catch(() => [])
  const files: string[] = []

  for (const entry of entries) {
    const fullPath = join(dir, entry.name)
    if (entry.isDirectory()) {
      files.push(...await listFilesRecursive(fullPath))
      continue
    }
    files.push(fullPath)
  }

  return files
}

function hashPatch(patch: string) {
  return createHash('sha1').update(patch).digest('hex')
}

const { worktreeDir, rest } = extractWorktreeArg(process.argv.slice(2))
const repoDir = resolveFromRoot(rest[0], worktreeDir)

const dirty = (await cd(repoDir)`git status --porcelain`).stdout.trim()
if (dirty) {
  warn(`Worktree has uncommitted changes:\n${dirty}`)
}

const cacheFile = (await cd(repoDir)`git rev-parse --path-format=absolute --git-path moko-export-cache.json`).stdout.trim()
const cache: Record<string, CacheEntry> = JSON.parse(await fs.readFile(cacheFile, 'utf8').catch(() => '{}'))
const nextCache: Record<string, CacheEntry> = {}

const [patchNames, commitIds] = await Promise.all([
  getAppliedPatchNames(repoDir),
  getAllPatchCommitIds(repoDir),
])

let regenerated = 0
const exported: { seriesEntry: string, targetFile: string }[] = []

for (const patchName of patchNames) {
  const commitId = commitIds.get(patchName)
  if (!commitId) throw new Error(`No commit id for applied patch ${patchName}`)

  const parsed = parsePatchName(patchName)
  const targetFile = join(patchesDir, parsed.group, `${parsed.name}.patch`)
  const current = await fs.readFile(targetFile, 'utf8').catch(() => null)
  const cached = cache[patchName]

  let patch = current
  if (patch === null || cached?.commitId !== commitId || cached.hash !== hashPatch(patch)) {
    step(`Exporting ${patchName} -> ${relative(rootDir, targetFile)}`)
    patch = await generateStablePatchFromCommit(repoDir, commitId)
    regenerated++
    if (patch !== current) {
      await ensureDir(join(patchesDir, parsed.group))
      await fs.writeFile(targetFile, patch)
    }
  }

  if (!patch.includes('\ndiff --git ')) {
    warn(`Patch ${patchName} is empty`)
  }

  nextCache[patchName] = { commitId, hash: hashPatch(patch) }
  exported.push({ seriesEntry: parsed.seriesEntry, targetFile })
}

const targetFiles = new Set(exported.map(it => it.targetFile))
for (const file of await listFilesRecursive(patchesDir)) {
  if (file.endsWith('.patch') && !targetFiles.has(file)) {
    step(`Removing stale ${relative(rootDir, file)}`)
    await fs.unlink(file)
  }
}

await writeSeries(exported.map(it => it.seriesEntry))
await fs.writeFile(cacheFile, JSON.stringify(nextCache))

if (dirty) {
  warn(`Worktree has uncommitted changes:\n${dirty}`)
}

success(`Exported ${exported.length} ${exported.length === 1 ? 'patch' : 'patches'} (${regenerated} regenerated)`)
