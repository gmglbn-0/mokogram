import { spawn } from 'node:child_process'
import { existsSync, mkdirSync } from 'node:fs'
import { join } from 'node:path'
import process from 'node:process'
import lockfile from 'proper-lockfile'
import { extractWorktreeArg, step } from './lib.js'

const { worktreeDir, rest: args } = extractWorktreeArg(process.argv.slice(2))
if (!existsSync(worktreeDir)) {
  throw new Error(`Worktree not found at ${worktreeDir}. Run \`pnpm run setup\` first.`)
}

mkdirSync(join(worktreeDir, '.gradle'), { recursive: true })

const lockOptions = {
  lockfilePath: join(worktreeDir, '.gradle/moko-gradle.lock'),
  onCompromised: (err: Error) => console.warn(`build lock compromised: ${err.message}`),
}
if (await lockfile.check(worktreeDir, lockOptions)) {
  step('Waiting for another build to finish')
}
const release = await lockfile.lock(worktreeDir, {
  ...lockOptions,
  retries: { forever: true, minTimeout: 200, maxTimeout: 1000 },
})

const isWindows = process.platform === 'win32'
const command = isWindows ? 'gradlew.bat' : './gradlew'
const child = spawn(command, args, { cwd: worktreeDir, stdio: 'inherit', shell: isWindows })

process.on('SIGINT', () => {})
process.on('SIGTERM', () => child.kill('SIGTERM'))

const exitCode = await new Promise<number>((resolve) => {
  child.on('exit', code => resolve(code ?? 1))
  child.on('error', (err) => {
    console.error(err)
    resolve(1)
  })
})

await release()
process.exit(exitCode)
