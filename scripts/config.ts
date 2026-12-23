import { dirname, isAbsolute, join, resolve } from 'node:path'
import process from 'node:process'
import { fileURLToPath } from 'node:url'

export const upstreamUrl = 'https://github.com/TGX-Android/Telegram-X'
export const rootDir = resolve(dirname(fileURLToPath(import.meta.url)), '..')
export const patchesDir = join(rootDir, 'patches')
export const seriesFile = join(rootDir, 'series')
export const upstreamCommitFile = join(rootDir, 'upstream-commit')

export const defaultBranch = 'mokogram'
export const debugAppId = 'dev.mokogram.app'

export function getWorktreeDir(override?: string): string {
  const raw = override || process.env.MOKO_WORKTREE
  if (!raw) {
    return join(rootDir, 'worktree')
  }
  return isAbsolute(raw) ? raw : resolve(rootDir, raw)
}

export interface SubmodulePatch {
  submodule: string
  patch: string
}

// Patches applied against a submodule's pinned commit after `git submodule update --init`.
export const submodulePatches: SubmodulePatch[] = []

// Nested submodules to skip during recursive submodule update, if any.
export const skippedSubmodules: string[] = []

export interface ForkSyncFile {
  source: string
  target: string
  directory?: boolean
  replace?: boolean
}

// Custom fork sources and resources symlinked into the Telegram X worktree.
// Paths are automatically added to `.git/info/exclude` so `git status` and `stg refresh` stay clean.
export const forkSyncFiles: ForkSyncFile[] = [
  {
    source: 'src/fork',
    target: 'app/src/moko/kotlin/dev/mokogram',
    directory: true,
  },
  {
    source: 'src/res',
    target: 'app/src/moko/res',
    directory: true,
  },
]
