import fs from 'node:fs/promises'
import { join, relative } from 'node:path'
import process from 'node:process'
import { patchesDir } from './config.js'
import { patchNameFromSeriesEntry, readSeries, success, warn } from './lib.js'

const check = process.argv.includes('--check')

async function listPatchFiles(dir: string): Promise<string[]> {
  const entries = await fs.readdir(dir, { withFileTypes: true }).catch(() => [])
  const files: string[] = []
  for (const entry of entries) {
    const full = join(dir, entry.name)
    if (entry.isDirectory()) {
      files.push(...await listPatchFiles(full))
    } else if (entry.name.endsWith('.patch')) {
      files.push(relative(patchesDir, full).replaceAll('\\', '/'))
    }
  }
  return files
}

const series = await readSeries()
const onDisk = new Set(await listPatchFiles(patchesDir))
let issues = 0

const seen = new Set<string>()
for (const entry of series) {
  try {
    patchNameFromSeriesEntry(entry)
  } catch (err) {
    warn((err as Error).message)
    issues++
    continue
  }

  if (seen.has(entry)) {
    warn(`Duplicate series entry: ${entry}`)
    issues++
  }
  seen.add(entry)

  const fullPath = join(patchesDir, entry)
  const content = await fs.readFile(fullPath, 'utf8').catch(() => null)
  if (content === null) {
    warn(`Missing patch file referenced in series: ${entry}`)
    issues++
    continue
  }

  if (!content.includes('\ndiff --git ') && !content.startsWith('diff --git ')) {
    warn(`Patch contains no diff hunks: ${entry}`)
    issues++
  }
}

for (const file of onDisk) {
  if (!seen.has(file)) {
    warn(`Orphan patch file not listed in series: ${file}`)
    issues++
  }
}

if (issues > 0) {
  console.error(`Found ${issues} patch issue(s)`)
  if (check) process.exit(1)
} else {
  success(`All ${series.length} patch(es) in series look clean`)
}
