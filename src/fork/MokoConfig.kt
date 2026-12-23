package dev.mokogram

/**
 * Central configuration and feature flags for Mokogram patches.
 * Add fork-specific constants, toggles, and helper entry points here so
 * upstream patches in `patches/` stay minimal and easy to rebase.
 */
object MokoConfig {
  const val APP_NAME = "Mokogram"
  const val APP_ID = "dev.mokogram.app"
}
