package dev.mokogram

/**
 * Central configuration and feature flags for Mokogram patches.
 * Add fork-specific constants, toggles, and helper entry points here so
 * upstream patches in `patches/` stay minimal and easy to rebase.
 */
object MokoConfig {
  const val APP_NAME = "Mokogram"
  const val APP_ID = "dev.mokogram.app"
  const val GITHUB_REPO = "gmglbn-0/mokogram"
  const val GITHUB_URL = "https://github.com/gmglbn-0/mokogram"
  const val UPDATES_CHANNEL = "mokogramCI"
  const val CLOUD_BACKUP_BOT = "MissRose_bot"
}
