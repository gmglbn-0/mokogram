import fs from 'node:fs/promises'
import { join } from 'node:path'
import process from 'node:process'
import { patchesDir } from './config.js'
import { readSeries } from './lib.js'

const query = process.argv[2]?.toLowerCase()
if (!query) {
  console.error('Usage: pnpm run find-patches <file-or-keyword>')
  process.exit(1)
}

const entries = await readSeries()
let matches = 0

for (const entry of entries) {
  const content = await fs.readFile(join(patchesDir, entry), 'utf8').catch(() => '')
  const touchedFiles = [...content.matchAll(/^diff --git a\/(\S+) b\/(\S+)$/gm)].map(m => m[2])
  const matchedFiles = touchedFiles.filter(f => f.toLowerCase().includes(query))

  if (entry.toLowerCase().includes(query) || matchedFiles.length > 0 || content.toLowerCase().includes(query)) {
    matches++
    console.log(entry)
    for (const file of matchedFiles) {
      console.log(`  - ${file}`)
    }
  }
}

if (matches === 0) {
  console.log(`No patches matched "${query}"`)
}
