import process from 'node:process'
import { $ } from 'zx'
import {
  applySubmodulePatches,
  cd,
  extractWorktreeArg,
  getAllPatchNames,
  step,
  success,
  syncSubmodules,
  warn,
  writePinnedUpstreamCommit,
} from './lib.js'

const { worktreeDir, rest } = extractWorktreeArg(process.argv.slice(2))
const target = rest[0]
if (!target) {
  throw new Error('Usage: pnpm run rebase [--worktree <path>] <commit-or-tag|latest>')
}

const repo = cd(worktreeDir)
step('Fetching upstream')
await repo`git fetch --tags upstream`

const resolvedCommit = target === 'latest'
  ? (await repo`git rev-parse upstream/HEAD`).stdout.trim()
  : (await repo`git rev-parse ${target}^{commit}`).stdout.trim()

await writePinnedUpstreamCommit(resolvedCommit)

step(`Rebasing stack onto ${resolvedCommit}`)
const result = await $({ cwd: worktreeDir, nothrow: true })`stg rebase ${resolvedCommit}`

if (result.exitCode !== 0) {
  const patchNames = await getAllPatchNames(worktreeDir).catch(() => [])
  const conflicts = patchNames.filter(patchName =>
    result.stdout.includes(patchName) || result.stderr.includes(patchName),
  )

  if (conflicts.length > 0) {
    warn(`Conflicts in: ${conflicts.join(', ')}`)
  } else {
    warn('Rebase reported conflicts')
  }

  if (result.stderr.trim()) {
    console.error(result.stderr.trim())
  }

  warn('Resolve conflicts with `stg refresh` / `stg push -a`, then run `pnpm run export` and `pnpm run setup`')
  process.exit(result.exitCode)
}

await syncSubmodules(worktreeDir)
await applySubmodulePatches(worktreeDir)
success(`Rebased onto ${resolvedCommit}. Run \`pnpm run export\` to update patches/.`)
