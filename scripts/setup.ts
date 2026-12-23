import fs from 'node:fs/promises'
import { join } from 'node:path'
import process from 'node:process'
import { $ } from 'zx'
import { defaultBranch, patchesDir } from './config.js'
import {
  applySubmodulePatches,
  cd,
  cloneUpstream,
  ensureGitExclude,
  ensureUpstreamRemote,
  extractWorktreeArg,
  getAllPatchNames,
  getAppliedPatchNames,
  getCurrentBranch,
  hasGitRepo,
  hasLocalBranch,
  hasStgitStack,
  linkForkSource,
  patchNameFromSeriesEntry,
  readPinnedUpstreamCommit,
  readSeries,
  step,
  success,
  syncSubmodules,
} from './lib.js'

const { worktreeDir, rest } = extractWorktreeArg(process.argv.slice(2))
const force = rest.includes('--force')
const ci = rest.includes('--ci')
const noSubmodules = rest.includes('--no-submodules')

function sameOrder(actual: string[], expected: string[]) {
  return actual.length === expected.length && actual.every((value, index) => value === expected[index])
}

async function assertCleanWorktree(action: string) {
  const dirty = (await cd(worktreeDir)`git status --porcelain`).stdout.trim()
  if (dirty) {
    throw new Error(`Worktree has uncommitted changes; commit/stash them before ${action}:\n${dirty}`)
  }
}

async function ensureWorktree(commit: string) {
  if (!hasGitRepo(worktreeDir)) {
    await cloneUpstream(worktreeDir, commit)
    return
  }
  step(`Reusing existing checkout in ${worktreeDir}`)
  await ensureUpstreamRemote(worktreeDir)
}

async function ensureBranch(commit: string) {
  const repo = cd(worktreeDir)
  const existed = await hasLocalBranch(worktreeDir, defaultBranch)

  if (existed) {
    const current = await getCurrentBranch(worktreeDir)
    if (current !== defaultBranch) {
      step(`Switching to branch ${defaultBranch}`)
      await repo`git checkout ${defaultBranch}`
    }
    return true
  }

  step(`Creating branch ${defaultBranch} at ${commit}`)
  await repo`git checkout -B ${defaultBranch} ${commit}`
  return false
}

async function ensureStgitStack(commit: string, branchExisted: boolean, forceReset: boolean) {
  const repo = cd(worktreeDir)
  if (await hasStgitStack(worktreeDir, defaultBranch)) {
    return
  }
  if (branchExisted && !forceReset) {
    throw new Error(`Branch ${defaultBranch} exists without an StGit stack (use --force to initialize)`)
  }
  step(`Initializing StGit stack on ${defaultBranch}`)
  await repo`stg init`
  if (forceReset) {
    await repo`stg rebase ${commit}`
  }
}

async function importSeries(seriesEntries: string[]) {
  const repo = cd(worktreeDir)
  for (const entry of seriesEntries) {
    const patchName = patchNameFromSeriesEntry(entry)
    step(`Importing ${entry} as ${patchName}`)
    await repo`stg import -n ${patchName} ${join(patchesDir, entry)}`
  }
}

function isPrefix(prefix: string[], full: string[]) {
  return prefix.length <= full.length && prefix.every((name, i) => name === full[i])
}

async function isStackOnCommit(commit: string) {
  const base = (await cd(worktreeDir)`stg id {base}`).stdout.trim()
  return base.startsWith(commit)
}

async function ensurePatches(expected: string[], seriesEntries: string[], commit: string) {
  const repo = cd(worktreeDir)
  const existing = await getAllPatchNames(worktreeDir)
  if (!await isStackOnCommit(commit)) {
    throw new Error(`Stack base is not the pinned upstream ${commit} (use --force to reset)`)
  }

  if (existing.length === 0) {
    await importSeries(seriesEntries)
  } else if (sameOrder(existing, expected)) {
    // up to date
  } else if (isPrefix(existing, expected)) {
    const applied = await getAppliedPatchNames(worktreeDir)
    if (!sameOrder(applied, existing)) {
      step('Pushing existing patches before import')
      await repo`stg push -a`
    }
    await importSeries(seriesEntries.slice(existing.length))
  } else {
    throw new Error('Existing StGit stack diverges from series (use --force to reset)')
  }

  const applied = await getAppliedPatchNames(worktreeDir)
  if (!sameOrder(applied, expected)) {
    step('Pushing remaining patches')
    await repo`stg push -a`
  }
}

async function forceReimportPatches(seriesEntries: string[], commit: string) {
  const repo = cd(worktreeDir)
  await assertCleanWorktree('force-reimport')

  const existing = await getAllPatchNames(worktreeDir)
  const applied = await getAppliedPatchNames(worktreeDir)

  if (applied.length > 0) {
    step(`Popping ${applied.length} patch(es)`)
    await repo`stg pop -a`
  }
  for (const name of [...existing].reverse()) {
    step(`Deleting ${name}`)
    await repo`stg delete ${name}`
  }

  if (!await isStackOnCommit(commit)) {
    const known = await $({ cwd: worktreeDir, nothrow: true })`git cat-file -e ${commit}^{commit}`
    if (known.exitCode !== 0) {
      step(`Fetching upstream ${commit}`)
      await repo`git fetch upstream ${commit}`
    }
    step(`Moving stack base to ${commit}`)
    await repo`stg rebase ${commit}`
  }

  await importSeries(seriesEntries)
}

async function writeExcludedFile(relativePath: string, content: string) {
  const fullPath = join(worktreeDir, relativePath)
  const existing = await fs.readFile(fullPath, 'utf8').catch(() => null)
  if (existing !== content) {
    await fs.writeFile(fullPath, content)
    await ensureGitExclude(worktreeDir, relativePath)
    return true
  }
  await ensureGitExclude(worktreeDir, relativePath)
  return false
}

const commit = await readPinnedUpstreamCommit()
const seriesEntries = await readSeries()

if (ci) {
  if (hasGitRepo(worktreeDir)) {
    throw new Error(`--ci needs a fresh worktree (${worktreeDir} already exists)`)
  }
  await cloneUpstream(worktreeDir, commit, true)
  const repo = cd(worktreeDir)
  for (const entry of seriesEntries) {
    step(`Applying ${entry}`)
    await repo`git apply --index ${join(patchesDir, entry)}`
  }
} else {
  const hasStg = (await $({ nothrow: true })`stg --version`).exitCode === 0
  if (!hasStg) {
    throw new Error('stgit (`stg`) is required for local development. Install it (e.g. `brew install stgit`) or pass `--ci` for a plain git-apply checkout.')
  }
  await ensureWorktree(commit)
  const branchExisted = await ensureBranch(commit)
  await ensureStgitStack(commit, branchExisted, force)
  if (force) {
    await forceReimportPatches(seriesEntries, commit)
  } else {
    await ensurePatches(seriesEntries.map(patchNameFromSeriesEntry), seriesEntries, commit)
  }
}

const taggedCache = await writeExcludedFile('CACHEDIR.TAG', [
  'Signature: 8a477f597d28d172789f06886806bc55',
  '# This file is a cache directory tag created by mokogram setup.',
  '',
].join('\n'))

const syncedSubmodules = noSubmodules ? false : await syncSubmodules(worktreeDir, [], ci)
const patchedSubmodules = noSubmodules ? false : await applySubmodulePatches(worktreeDir)
await ensureGitExclude(worktreeDir, '.kotlin')
await ensureGitExclude(worktreeDir, '.cxx')
const linkedAny = await linkForkSource(worktreeDir)

success(taggedCache || linkedAny || syncedSubmodules || patchedSubmodules ? 'Setup complete' : 'Up to date')
