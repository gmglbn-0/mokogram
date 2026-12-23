import fs from 'node:fs/promises'
import process from 'node:process'
import { readPinnedUpstreamCommit } from './lib.js'

const UPSTREAM_REPO = 'TGX-Android/Telegram-X'

interface GitHubRelease {
  tag_name: string
  name: string | null
  prerelease: boolean
  html_url: string
}

async function fetchJson<T>(url: string): Promise<T> {
  const headers: Record<string, string> = {
    'Accept': 'application/vnd.github+json',
    'User-Agent': 'mokogram-upstream-sync',
  }
  const token = process.env.GITHUB_TOKEN
  if (token) {
    headers.Authorization = `Bearer ${token}`
  }

  const res = await fetch(url, { headers })
  if (!res.ok) {
    throw new Error(`GitHub API ${url} failed: ${res.status} ${res.statusText}`)
  }
  return await res.json() as T
}

async function resolveCommitForRef(ref: string): Promise<string> {
  const data = await fetchJson<{ sha: string }>(`https://api.github.com/repos/${UPSTREAM_REPO}/commits/${encodeURIComponent(ref)}`)
  return data.sha
}

const currentCommit = await readPinnedUpstreamCommit()
const targetRefArg = process.argv[2]?.trim()

let tag: string
let releaseUrl: string
let prerelease = false
let latestCommit: string

if (targetRefArg) {
  tag = targetRefArg
  releaseUrl = `https://github.com/${UPSTREAM_REPO}/tree/${targetRefArg}`
  latestCommit = await resolveCommitForRef(targetRefArg)
} else {
  const releases = await fetchJson<GitHubRelease[]>(`https://api.github.com/repos/${UPSTREAM_REPO}/releases?per_page=1`)
  if (releases.length === 0) {
    throw new Error(`No releases found on ${UPSTREAM_REPO}`)
  }
  const latest = releases[0]
  tag = latest.tag_name
  releaseUrl = latest.html_url
  prerelease = latest.prerelease
  latestCommit = await resolveCommitForRef(latest.tag_name)
}

const hasUpdate = latestCommit.toLowerCase() !== currentCommit.toLowerCase()

const output = {
  currentCommit,
  latestCommit,
  tag,
  prerelease,
  releaseUrl,
  hasUpdate,
}

console.log(JSON.stringify(output, null, 2))

if (process.env.GITHUB_OUTPUT) {
  const lines = [
    `current_commit=${currentCommit}`,
    `latest_commit=${latestCommit}`,
    `tag=${tag}`,
    `prerelease=${prerelease}`,
    `release_url=${releaseUrl}`,
    `has_update=${hasUpdate}`,
  ]
  await fs.appendFile(process.env.GITHUB_OUTPUT, `${lines.join('\n')}\n`)
}
