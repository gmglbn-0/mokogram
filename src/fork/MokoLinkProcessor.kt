package dev.mokogram

import android.content.Context
import android.text.SpannableStringBuilder
import android.text.Spanned
import java.util.Locale
import java.util.regex.Pattern

/**
 * Cleans tracking query parameters (such as ?si=*, utm_*, and Instagram's randomized share flags)
 * and applies user-configured regex replacements to URLs for web previews and pasted text.
 */
object MokoLinkProcessor {
  private val URL_TOKEN_PATTERN = Pattern.compile(
    "(?:https?://)[^\\s<>()\\[\\]\"']+",
    Pattern.CASE_INSENSITIVE
  )

  private val GLOBAL_TRACKING_PARAMS = setOf(
    "si",
    "fbclid",
    "gclid",
    "gbraid",
    "wbraid",
    "dclid",
    "msclkid",
    "twclid",
    "yclid",
    "mc_cid",
    "mc_eid",
    "igshid",
    "igsh",
    "_hsenc",
    "_hsmi",
    "mkt_tok",
    "vero_id",
    "oly_enc_id",
    "oly_anon_id",
    "rb_clickid",
    "s_cid",
    "spm",
    "fb_action_ids",
    "fb_action_types",
    "fb_source",
    "fb_ref",
    "ga_source",
    "ga_medium",
    "ga_term",
    "ga_content",
    "ga_campaign",
    "ga_place",
    "wickedid",
    "epik",
    "scid",
    "hsa_acc",
    "hsa_cam",
    "hsa_grp",
    "hsa_ad",
    "hsa_src",
    "hsa_tgt",
    "hsa_kw",
    "hsa_mt",
    "hsa_net",
    "hsa_ver",
    "trk",
    "trkcampaign",
    "sc_campaign",
    "sc_channel",
    "sc_content",
    "sc_medium",
    "sc_outcome",
    "sc_geo",
    "sc_country",
  )

  private val INSTAGRAM_HOSTS = setOf(
    "instagram.com",
    "instagr.am",
    "kkinstagram.com",
    "kkclip.com",
    "ddinstagram.com",
    "eeinstagram.com",
    "vxinstagram.com",
    "threads.net",
    "threads.com",
  )

  /**
   * Instagram & Threads now randomize tracking query parameter keys on shared links.
   * Keep only functional parameters on those hosts and strip everything else.
   */
  private val INSTAGRAM_ALLOWED_PARAMS = setOf(
    "img_index",
    "q",
    "media_id",
    "tag_name",
  )

  private val YOUTUBE_TRACKING_PARAMS = setOf(
    "si",
    "pp",
    "feature",
    "ab_channel",
    "kw",
    "app",
    "embeds_referring_euri",
    "source_ve_path",
  )

  private val SPOTIFY_TRACKING_PARAMS = setOf(
    "si",
    "pt",
    "context",
    "dl_branch",
    "nd",
    "pi",
    "sp_cid",
  )

  private val TWITTER_TRACKING_PARAMS = setOf(
    "s",
    "t",
    "ref_src",
    "ref_url",
    "cxt",
    "cn",
    "src",
    "mx",
    "twclid",
  )

  private val TIKTOK_TRACKING_PARAMS = setOf(
    "is_from_webapp",
    "sender_device",
    "sender_web_id",
    "is_copy_url",
    "_r",
    "_t",
    "u_code",
    "checksum",
    "sec_uid",
    "share_app_id",
    "share_item_id",
    "share_link_id",
    "social_sharing",
    "tt_from",
    "timestamp",
    "user_id",
    "preview_pb",
    "language",
    "enter_from",
    "enter_method",
    "source",
    "ug_btm",
    "r_t",
    "enable_checksum",
  )

  private val REDDIT_TRACKING_PARAMS = setOf(
    "share_id",
    "rdt",
    "ref",
    "ref_source",
    "correlation_id",
    "ref_campaign",
  )

  private val AMAZON_TRACKING_PARAMS = setOf(
    "ref",
    "ref_",
    "qid",
    "sr",
    "sprefix",
    "crid",
    "dib",
    "dib_tag",
    "dchild",
    "tag",
    "linkcode",
    "camp",
    "creative",
    "creativeasin",
    "ascsubtag",
  )

  /**
   * Transforms a single URL for fetching/sending a web preview.
   * Declutters tracking parameters if enabled, then applies regex replacements if enabled.
   */
  @JvmStatic
  fun transformForWebPreview(context: Context?, url: String): String {
    if (context == null || url.isEmpty()) return url
    var result = url
    if (MokoPrefs.isDeclutterLinksEnabled(context)) {
      result = declutterUrl(result)
    }
    if (MokoPrefs.isWebPreviewReplacementsEnabled(context)) {
      result = applyReplacements(result, MokoPrefs.getWebPreviewRules(context))
    }
    return result
  }

  /**
   * Transforms pasted text in the chat input box.
   * Declutters tracking parameters if enabled, and applies regex replacements if both
   * web preview replacements and replace-when-pasting are enabled.
   */
  @JvmStatic
  fun transformOnPaste(context: Context?, text: CharSequence): CharSequence {
    if (context == null || text.length < 8) return text
    val declutter = MokoPrefs.isDeclutterLinksEnabled(context)
    val replace = MokoPrefs.isWebPreviewReplacementsEnabled(context) &&
      MokoPrefs.isWebPreviewReplaceOnPasteEnabled(context)
    if (!declutter && !replace) return text

    val rules = if (replace) MokoPrefs.getWebPreviewRules(context) else emptyList()
    val raw = text.toString()
    if (!raw.contains("://")) return text

    val matcher = URL_TOKEN_PATTERN.matcher(raw)
    val edits = ArrayList<Triple<Int, Int, String>>()
    while (matcher.find()) {
      val start = matcher.start()
      var end = matcher.end()
      // Exclude trailing sentence punctuation that is not part of the URL.
      while (end > start && raw[end - 1] in ".,;:!?") {
        end--
      }
      if (end <= start) continue
      val originalUrl = raw.substring(start, end)
      var updatedUrl = originalUrl
      if (declutter) {
        updatedUrl = declutterUrl(updatedUrl)
      }
      if (replace && rules.isNotEmpty()) {
        updatedUrl = applyReplacements(updatedUrl, rules)
      }
      if (updatedUrl != originalUrl) {
        edits.add(Triple(start, end, updatedUrl))
      }
    }

    if (edits.isEmpty()) return text

    return if (text is Spanned) {
      val sb = SpannableStringBuilder(text)
      for (i in edits.size - 1 downTo 0) {
        val (start, end, replacement) = edits[i]
        sb.replace(start, end, replacement)
      }
      sb
    } else {
      val sb = StringBuilder(raw)
      for (i in edits.size - 1 downTo 0) {
        val (start, end, replacement) = edits[i]
        sb.replace(start, end, replacement)
      }
      sb.toString()
    }
  }

  /**
   * Strips tracking query parameters from a URL while preserving functional parameters,
   * path encoding, and fragments.
   */
  @JvmStatic
  fun declutterUrl(url: String): String {
    val qIndex = url.indexOf('?')
    if (qIndex == -1) return url

    val hashIndex = url.indexOf('#', qIndex)
    val base = url.substring(0, qIndex)
    val query = if (hashIndex != -1) url.substring(qIndex + 1, hashIndex) else url.substring(qIndex + 1)
    val fragment = if (hashIndex != -1) url.substring(hashIndex) else ""

    if (query.isEmpty()) {
      return base + fragment
    }

    val host = extractNormalizedHost(base)
    val path = extractPath(base)
    val isInstagramLike = host != null && matchesAnyDomain(host, INSTAGRAM_HOSTS)

    val pairs = query.split('&')
    val kept = ArrayList<String>(pairs.size)
    var changed = false

    for (pair in pairs) {
      if (pair.isEmpty()) {
        changed = true
        continue
      }
      val eqIndex = pair.indexOf('=')
      val rawKey = if (eqIndex != -1) pair.substring(0, eqIndex) else pair
      val key = rawKey.lowercase(Locale.ROOT)

      val shouldStrip = if (isInstagramLike) {
        val allowed = INSTAGRAM_ALLOWED_PARAMS.contains(key) ||
          (key == "next" && path.startsWith("/accounts/"))
        !allowed
      } else {
        isTrackingParam(host, key)
      }

      if (shouldStrip) {
        changed = true
      } else {
        kept.add(pair)
      }
    }

    if (!changed) return url
    return if (kept.isEmpty()) {
      base + fragment
    } else {
      "$base?${kept.joinToString("&")}$fragment"
    }
  }

  @JvmStatic
  fun applyReplacements(url: String, rules: List<MokoPrefs.WebPreviewRule>): String {
    if (url.isEmpty() || rules.isEmpty()) return url
    for (rule in rules) {
      if (rule.pattern.isEmpty()) continue
      try {
        val pattern = Pattern.compile(rule.pattern, Pattern.CASE_INSENSITIVE)
        val matcher = pattern.matcher(url)
        if (matcher.find()) {
          return matcher.replaceFirst(rule.replacement)
        }
      } catch (_: Throwable) {
        // Ignore malformed regexes or invalid replacement group references.
      }
    }
    return url
  }

  @JvmStatic
  fun validateRule(pattern: String, replacement: String): String? {
    if (pattern.isBlank()) return "Pattern cannot be empty"
    return try {
      val compiled = Pattern.compile(pattern, Pattern.CASE_INSENSITIVE)
      // Smoke-test replacement syntax with a dummy string if it matches, or check group refs.
      compiled.matcher("").replaceFirst(replacement)
      null
    } catch (t: Throwable) {
      t.message ?: "Invalid regex"
    }
  }

  private fun isTrackingParam(host: String?, key: String): Boolean {
    if (key.startsWith("utm_")) return true
    if (GLOBAL_TRACKING_PARAMS.contains(key)) return true
    if (host == null) return false

    return when {
      matchesDomain(host, "youtube.com") || matchesDomain(host, "youtu.be") ->
        YOUTUBE_TRACKING_PARAMS.contains(key)
      matchesDomain(host, "spotify.com") || matchesDomain(host, "spotify.link") ->
        SPOTIFY_TRACKING_PARAMS.contains(key)
      matchesDomain(host, "x.com") || matchesDomain(host, "twitter.com") ||
        matchesDomain(host, "fxtwitter.com") || matchesDomain(host, "fixupx.com") ||
        matchesDomain(host, "vxtwitter.com") || matchesDomain(host, "girlcockx.com") ->
        TWITTER_TRACKING_PARAMS.contains(key)
      matchesDomain(host, "tiktok.com") || matchesDomain(host, "kktiktok.com") ||
        matchesDomain(host, "vxtiktok.com") || matchesDomain(host, "tnktok.com") ->
        TIKTOK_TRACKING_PARAMS.contains(key)
      matchesDomain(host, "reddit.com") || matchesDomain(host, "rxddit.com") ||
        matchesDomain(host, "vxreddit.com") ->
        REDDIT_TRACKING_PARAMS.contains(key)
      host == "amazon.com" || host.startsWith("amazon.") || host.contains(".amazon.") ->
        AMAZON_TRACKING_PARAMS.contains(key) || key.startsWith("pf_rd_") || key.startsWith("pd_rd_")
      else -> false
    }
  }

  private fun extractNormalizedHost(baseUrl: String): String? {
    val schemeEnd = baseUrl.indexOf("://")
    val hostStart = if (schemeEnd != -1) schemeEnd + 3 else 0
    val pathStart = baseUrl.indexOf('/', hostStart)
    val authority = if (pathStart != -1) baseUrl.substring(hostStart, pathStart) else baseUrl.substring(hostStart)
    if (authority.isEmpty()) return null
    val atIndex = authority.lastIndexOf('@')
    val hostPort = if (atIndex != -1) authority.substring(atIndex + 1) else authority
    val colonIndex = hostPort.indexOf(':')
    val rawHost = (if (colonIndex != -1) hostPort.substring(0, colonIndex) else hostPort)
      .lowercase(Locale.ROOT)
    return rawHost.removePrefix("www.").removePrefix("m.").takeIf { it.isNotEmpty() }
  }

  private fun extractPath(baseUrl: String): String {
    val schemeEnd = baseUrl.indexOf("://")
    val hostStart = if (schemeEnd != -1) schemeEnd + 3 else 0
    val pathStart = baseUrl.indexOf('/', hostStart)
    return if (pathStart != -1) baseUrl.substring(pathStart).lowercase(Locale.ROOT) else "/"
  }

  private fun matchesDomain(host: String, domain: String): Boolean {
    return host == domain || host.endsWith(".$domain")
  }

  private fun matchesAnyDomain(host: String, domains: Set<String>): Boolean {
    for (domain in domains) {
      if (matchesDomain(host, domain)) return true
    }
    return false
  }
}
