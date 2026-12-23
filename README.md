# Mokogram

A patchset-based fork of [Telegram X](https://github.com/TGX-Android/Telegram-X), inspired by [teidesu/inugram](https://github.com/teidesu/inugram).

## Patchset, not a traditional fork

Instead of maintaining a diverging fork of Telegram X's massive repository, Mokogram stores:

- `upstream-commit` — the pinned `TGX-Android/Telegram-X` commit SHA
- `patches/` — small, focused patches grouped by type (`bugfix/`, `feature/`, `debloat/`, `hooks/`, `misc/`)
- `series` — patch application order
- `src/fork/` — custom Kotlin code symlinked into `app/src/moko/kotlin/dev/mokogram`
- `src/res/` — custom Android resources symlinked into `app/src/moko/res`
- `scripts/` — TypeScript tooling (`setup`, `export`, `rebase`, `gradle`, `lint-patches`, `find-patches`)

## Requirements

- Node.js 20+ & `pnpm`
- `git` & `git-lfs` (Telegram X stores prebuilt TDLib/OpenSSL `.so` files in LFS)
- `stgit` (`stg`, e.g. `brew install stgit`) for local patch development (not required for `--ci` builds)
- Android SDK / NDK & Rust toolchain matching `version.properties` in Telegram X

## Getting started

```bash
pnpm install
pnpm run setup
```

To keep the Telegram X checkout outside this repository, pass `--worktree <path>` or set `MOKO_WORKTREE`:

```bash
MOKO_WORKTREE=~/src/tgx-worktree pnpm run setup
```

For a fast patch-only checkout without submodules or `stgit`:

```bash
pnpm run setup -- --ci --no-submodules
```

### Adding a new patch

```bash
cd worktree # (or your $MOKO_WORKTREE)
stg new feature__my-tweak -m 'feature: add my tweak'
# ...edit files in worktree...
stg refresh
cd ..
pnpm run export
```

### Modifying an existing patch

```bash
# Edit in-place:
stg refresh -p feature__my-tweak
pnpm run export

# Or float to the top of the stack:
stg float feature__my-tweak
stg refresh
pnpm run export
```

### Rebasing onto a new Telegram X release

```bash
pnpm run rebase v0.29.3.1840-beta
# or:
pnpm run rebase latest
# then after resolving any conflicts:
pnpm run export
```

### Building & linting

```bash
pnpm run lint-patches -- --check
pnpm run build-debug
pnpm run test-unit
```

## Automated upstream beta sync (GitHub Actions)

1. **`.github/workflows/upstream-sync.yml`** runs on a schedule (every 6 hours) and via manual dispatch:
   - Polls `TGX-Android/Telegram-X` releases (including `-beta` prereleases).
   - When a new release commit is found, applies `series` patches onto it.
   - If any patch conflicts, opens an issue labeled `upstream-conflict` with the failing patch name and local rebase instructions.
   - If all patches apply cleanly, builds & runs unit tests (`:app:assembleLatestDebug` & `:app:testLatestDebugUnitTest`, or fast patch-check mode if `ENABLE_ANDROID_BUILD` repo variable is not set yet).
   - Once green, opens a Pull Request updating `upstream-commit` (and any cleanly 3-way-rebased patches) asking you to review and approve the release commit.
2. **`.github/workflows/ci.yml`** validates TypeScript scripts, patch linting, and clean patch application on every PR and push to `main`.
3. **`.github/workflows/release.yml`** builds and publishes a GitHub Release when you push a `v*` tag or trigger it manually after merging the sync PR.
