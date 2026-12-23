package dev.mokogram

import org.drinkless.tdlib.TdApi

/**
 * Helpers for converting TDLib [TdApi.RichMessage] (Articles / Rich Markdown posts)
 * into in-chat formatted excerpts, chat-list snippets, and synthetic
 * [TdApi.WebPageInstantView] objects for Telegram X's InstantViewController.
 */
object MokoRichMessage {

  private const val MAX_PREVIEW_CHARS = 520
  private const val MAX_PREVIEW_BLOCKS = 6

  @JvmStatic
  fun wrapAsInstantView(richMessage: TdApi.RichMessage): TdApi.WebPageInstantView {
    return TdApi.WebPageInstantView(
      richMessage.blocks ?: emptyArray(),
      0,
      2,
      richMessage.isRtl,
      richMessage.isFull,
      null
    )
  }

  @JvmStatic
  fun extractPlainSummary(richMessage: TdApi.RichMessage?, maxLength: Int): String {
    if (richMessage == null || richMessage.blocks == null) return ""
    val sb = StringBuilder()
    for (block in richMessage.blocks) {
      if (sb.length >= maxLength) break
      appendBlockPlainText(block, sb, maxLength)
    }
    val result = sb.toString().replace(Regex("\\s+"), " ").trim()
    if (result.length <= maxLength) return result
    return result.substring(0, maxLength - 1).trimEnd() + "…"
  }

  @JvmStatic
  fun buildPreviewFormattedText(richMessage: TdApi.RichMessage?): TdApi.FormattedText {
    if (richMessage == null || richMessage.blocks.isNullOrEmpty()) {
      return TdApi.FormattedText("Article", arrayOf(TdApi.TextEntity(0, 7, TdApi.TextEntityTypeBold())))
    }

    val sb = StringBuilder()
    val entities = ArrayList<TdApi.TextEntity>()
    val stats = MediaStats()
    countStats(richMessage.blocks, stats)

    var renderedBlocks = 0
    var truncated = !richMessage.isFull

    for (block in richMessage.blocks) {
      if (renderedBlocks >= MAX_PREVIEW_BLOCKS || sb.length >= MAX_PREVIEW_CHARS) {
        truncated = true
        break
      }
      val beforeLen = sb.length
      appendBlockPreview(block, sb, entities, MAX_PREVIEW_CHARS)
      if (sb.length > beforeLen) {
        renderedBlocks++
      }
    }

    // Trim trailing whitespace/newlines
    while (sb.isNotEmpty() && sb[sb.length - 1].isWhitespace()) {
      sb.setLength(sb.length - 1)
    }

    if (sb.isEmpty()) {
      val fallback = "Article"
      sb.append(fallback)
      entities.add(TdApi.TextEntity(0, fallback.length, TdApi.TextEntityTypeBold()))
    } else if (truncated && !sb.endsWith("…")) {
      sb.append("…")
    }

    val summaryParts = ArrayList<String>()
    if (stats.photos > 0) summaryParts.add(if (stats.photos == 1) "🖼 1 photo" else "🖼 ${stats.photos} photos")
    if (stats.videos > 0) summaryParts.add(if (stats.videos == 1) "🎬 1 video" else "🎬 ${stats.videos} videos")
    if (stats.tables > 0) summaryParts.add(if (stats.tables == 1) "📊 1 table" else "📊 ${stats.tables} tables")
    if (stats.codeBlocks > 0) summaryParts.add("💻 Code")
    if (stats.files > 0) summaryParts.add(if (stats.files == 1) "📎 1 file" else "📎 ${stats.files} files")
    if (stats.mathBlocks > 0) summaryParts.add("∑ Math")

    if (summaryParts.isNotEmpty()) {
      sb.append("\n\n")
      val summaryStart = sb.length
      val summary = summaryParts.joinToString(" · ")
      sb.append(summary)
      entities.add(TdApi.TextEntity(summaryStart, summary.length, TdApi.TextEntityTypeItalic()))
    }

    val finalLen = sb.length
    val validEntities = entities.filter { it.offset >= 0 && it.length > 0 && it.offset + it.length <= finalLen }
    return TdApi.FormattedText(sb.toString(), validEntities.toTypedArray())
  }

  private class MediaStats {
    var photos = 0
    var videos = 0
    var tables = 0
    var codeBlocks = 0
    var files = 0
    var mathBlocks = 0
  }

  private fun countStats(blocks: Array<TdApi.PageBlock>?, stats: MediaStats) {
    if (blocks == null) return
    for (block in blocks) {
      when (block) {
        is TdApi.PageBlockPhoto -> stats.photos++
        is TdApi.PageBlockVideo, is TdApi.PageBlockAnimation -> stats.videos++
        is TdApi.PageBlockTable -> stats.tables++
        is TdApi.PageBlockPreformatted -> stats.codeBlocks++
        is TdApi.PageBlockDocument, is TdApi.PageBlockAudio, is TdApi.PageBlockVoiceNote -> stats.files++
        is TdApi.PageBlockMathematicalExpression -> stats.mathBlocks++
        is TdApi.PageBlockCover -> if (block.cover != null) countStats(arrayOf(block.cover), stats)
        is TdApi.PageBlockCollage -> countStats(block.blocks, stats)
        is TdApi.PageBlockSlideshow -> countStats(block.blocks, stats)
        is TdApi.PageBlockBlockQuote -> countStats(block.blocks, stats)
        is TdApi.PageBlockExpandableBlockQuote -> countStats(block.blocks, stats)
        is TdApi.PageBlockDetails -> countStats(block.blocks, stats)
        is TdApi.PageBlockEmbeddedPost -> countStats(block.blocks, stats)
        is TdApi.PageBlockList -> {
          block.items?.forEach { countStats(it.blocks, stats) }
        }
      }
    }
  }

  private fun appendSeparator(sb: StringBuilder) {
    if (sb.isNotEmpty()) {
      if (!sb.endsWith("\n\n")) {
        if (sb.endsWith("\n")) sb.append("\n") else sb.append("\n\n")
      }
    }
  }

  private fun appendBlockPreview(
    block: TdApi.PageBlock?,
    sb: StringBuilder,
    entities: MutableList<TdApi.TextEntity>,
    limit: Int
  ) {
    if (block == null || sb.length >= limit) return
    when (block) {
      is TdApi.PageBlockTitle -> appendHeading(block.title, sb, entities, limit)
      is TdApi.PageBlockSubtitle -> appendHeading(block.subtitle, sb, entities, limit)
      is TdApi.PageBlockHeader -> appendHeading(block.header, sb, entities, limit)
      is TdApi.PageBlockSubheader -> appendHeading(block.subheader, sb, entities, limit)
      is TdApi.PageBlockSectionHeading -> appendHeading(block.text, sb, entities, limit)
      is TdApi.PageBlockKicker -> appendHeading(block.kicker, sb, entities, limit)
      is TdApi.PageBlockParagraph -> {
        appendSeparator(sb)
        appendRichText(block.text, sb, entities, limit)
      }
      is TdApi.PageBlockFooter -> {
        appendSeparator(sb)
        val start = sb.length
        appendRichText(block.footer, sb, entities, limit)
        val len = sb.length - start
        if (len > 0) entities.add(TdApi.TextEntity(start, len, TdApi.TextEntityTypeItalic()))
      }
      is TdApi.PageBlockPreformatted -> {
        appendSeparator(sb)
        val start = sb.length
        appendRichTextPlain(block.text, sb, minOf(limit, start + 180))
        val len = sb.length - start
        if (len > 0) {
          entities.add(TdApi.TextEntity(start, len, TdApi.TextEntityTypePreCode(block.language ?: "")))
        }
      }
      is TdApi.PageBlockMathematicalExpression -> {
        if (!block.expression.isNullOrEmpty()) {
          appendSeparator(sb)
          val start = sb.length
          val expr = block.expression.take(120)
          sb.append(expr)
          entities.add(TdApi.TextEntity(start, expr.length, TdApi.TextEntityTypeCode()))
        }
      }
      is TdApi.PageBlockBlockQuote -> {
        val start = sb.length
        block.blocks?.forEach { if (sb.length < limit) appendBlockPreview(it, sb, entities, limit) }
        val len = sb.length - start
        if (len > 0) entities.add(TdApi.TextEntity(start, len, TdApi.TextEntityTypeBlockQuote()))
      }
      is TdApi.PageBlockExpandableBlockQuote -> {
        val start = sb.length
        block.blocks?.forEach { if (sb.length < limit) appendBlockPreview(it, sb, entities, limit) }
        val len = sb.length - start
        if (len > 0) entities.add(TdApi.TextEntity(start, len, TdApi.TextEntityTypeExpandableBlockQuote()))
      }
      is TdApi.PageBlockPullQuote -> {
        appendSeparator(sb)
        val start = sb.length
        appendRichText(block.text, sb, entities, limit)
        val len = sb.length - start
        if (len > 0) entities.add(TdApi.TextEntity(start, len, TdApi.TextEntityTypeBlockQuote()))
      }
      is TdApi.PageBlockThinking -> {
        appendSeparator(sb)
        val start = sb.length
        appendRichText(block.text, sb, entities, limit)
        val len = sb.length - start
        if (len > 0) entities.add(TdApi.TextEntity(start, len, TdApi.TextEntityTypeItalic()))
      }
      is TdApi.PageBlockList -> {
        block.items?.forEach { item ->
          if (sb.length >= limit) return@forEach
          if (sb.isNotEmpty() && !sb.endsWith("\n")) sb.append("\n")
          val label = if (item.label.isNullOrEmpty()) "• " else "${item.label} "
          sb.append(label)
          item.blocks?.forEach { inner ->
            if (sb.length < limit) {
              if (inner is TdApi.PageBlockParagraph) {
                appendRichText(inner.text, sb, entities, limit)
              } else {
                appendBlockPlainText(inner, sb, limit)
              }
            }
          }
        }
      }
      is TdApi.PageBlockDetails -> {
        appendHeading(block.header, sb, entities, limit)
      }
      is TdApi.PageBlockCover -> {
        if (block.cover != null) appendBlockPreview(block.cover, sb, entities, limit)
      }
    }
  }

  private fun appendHeading(
    richText: TdApi.RichText?,
    sb: StringBuilder,
    entities: MutableList<TdApi.TextEntity>,
    limit: Int
  ) {
    if (richText == null || sb.length >= limit) return
    appendSeparator(sb)
    val start = sb.length
    appendRichText(richText, sb, entities, limit)
    val len = sb.length - start
    if (len > 0) {
      entities.add(TdApi.TextEntity(start, len, TdApi.TextEntityTypeBold()))
    }
  }

  private fun appendRichText(
    richText: TdApi.RichText?,
    sb: StringBuilder,
    entities: MutableList<TdApi.TextEntity>,
    limit: Int
  ) {
    if (richText == null || sb.length >= limit) return
    when (richText) {
      is TdApi.RichTextPlain -> appendCapped(richText.text, sb, limit)
      is TdApi.RichTexts -> richText.texts?.forEach { appendRichText(it, sb, entities, limit) }
      is TdApi.RichTextBold -> wrapEntity(richText.text, TdApi.TextEntityTypeBold(), sb, entities, limit)
      is TdApi.RichTextItalic -> wrapEntity(richText.text, TdApi.TextEntityTypeItalic(), sb, entities, limit)
      is TdApi.RichTextUnderline -> wrapEntity(richText.text, TdApi.TextEntityTypeUnderline(), sb, entities, limit)
      is TdApi.RichTextStrikethrough -> wrapEntity(richText.text, TdApi.TextEntityTypeStrikethrough(), sb, entities, limit)
      is TdApi.RichTextSpoiler -> wrapEntity(richText.text, TdApi.TextEntityTypeSpoiler(), sb, entities, limit)
      is TdApi.RichTextFixed -> wrapEntity(richText.text, TdApi.TextEntityTypeCode(), sb, entities, limit)
      is TdApi.RichTextUrl -> {
        val type = if (!richText.url.isNullOrEmpty()) TdApi.TextEntityTypeTextUrl(richText.url) else null
        if (type != null) wrapEntity(richText.text, type, sb, entities, limit) else appendRichText(richText.text, sb, entities, limit)
      }
      is TdApi.RichTextCustomEmoji -> {
        val alt = richText.alternativeText
        if (!alt.isNullOrEmpty() && sb.length + alt.length <= limit) {
          val start = sb.length
          sb.append(alt)
          entities.add(TdApi.TextEntity(start, alt.length, TdApi.TextEntityTypeCustomEmoji(richText.customEmojiId)))
        }
      }
      is TdApi.RichTextMathematicalExpression -> {
        if (!richText.expression.isNullOrEmpty()) {
          val start = sb.length
          appendCapped(richText.expression, sb, limit)
          val len = sb.length - start
          if (len > 0) entities.add(TdApi.TextEntity(start, len, TdApi.TextEntityTypeCode()))
        }
      }
      is TdApi.RichTextSubscript -> appendRichText(richText.text, sb, entities, limit)
      is TdApi.RichTextSuperscript -> appendRichText(richText.text, sb, entities, limit)
      is TdApi.RichTextMarked -> wrapEntity(richText.text, TdApi.TextEntityTypeBold(), sb, entities, limit)
      is TdApi.RichTextMention -> appendRichText(richText.text, sb, entities, limit)
      is TdApi.RichTextMentionName -> appendRichText(richText.text, sb, entities, limit)
      is TdApi.RichTextHashtag -> appendRichText(richText.text, sb, entities, limit)
      is TdApi.RichTextCashtag -> appendRichText(richText.text, sb, entities, limit)
      is TdApi.RichTextEmailAddress -> appendRichText(richText.text, sb, entities, limit)
      is TdApi.RichTextPhoneNumber -> appendRichText(richText.text, sb, entities, limit)
      is TdApi.RichTextBankCardNumber -> appendRichText(richText.text, sb, entities, limit)
      is TdApi.RichTextTonAddress -> appendRichText(richText.text, sb, entities, limit)
      is TdApi.RichTextBotCommand -> appendRichText(richText.text, sb, entities, limit)
      is TdApi.RichTextDateTime -> appendRichText(richText.text, sb, entities, limit)
      is TdApi.RichTextAnchorLink -> appendRichText(richText.text, sb, entities, limit)
      is TdApi.RichTextReferenceLink -> appendRichText(richText.text, sb, entities, limit)
      is TdApi.RichTextDiff -> appendRichText(richText.text, sb, entities, limit)
      is TdApi.RichTextButton -> appendRichText(richText.button?.text, sb, entities, limit)
    }
  }

  private fun wrapEntity(
    inner: TdApi.RichText?,
    type: TdApi.TextEntityType,
    sb: StringBuilder,
    entities: MutableList<TdApi.TextEntity>,
    limit: Int
  ) {
    val start = sb.length
    appendRichText(inner, sb, entities, limit)
    val len = sb.length - start
    if (len > 0) {
      entities.add(TdApi.TextEntity(start, len, type))
    }
  }

  private fun appendBlockPlainText(block: TdApi.PageBlock?, sb: StringBuilder, limit: Int) {
    if (block == null || sb.length >= limit) return
    when (block) {
      is TdApi.PageBlockTitle -> appendRichTextPlainWithSpace(block.title, sb, limit)
      is TdApi.PageBlockSubtitle -> appendRichTextPlainWithSpace(block.subtitle, sb, limit)
      is TdApi.PageBlockHeader -> appendRichTextPlainWithSpace(block.header, sb, limit)
      is TdApi.PageBlockSubheader -> appendRichTextPlainWithSpace(block.subheader, sb, limit)
      is TdApi.PageBlockSectionHeading -> appendRichTextPlainWithSpace(block.text, sb, limit)
      is TdApi.PageBlockKicker -> appendRichTextPlainWithSpace(block.kicker, sb, limit)
      is TdApi.PageBlockParagraph -> appendRichTextPlainWithSpace(block.text, sb, limit)
      is TdApi.PageBlockPreformatted -> appendRichTextPlainWithSpace(block.text, sb, limit)
      is TdApi.PageBlockFooter -> appendRichTextPlainWithSpace(block.footer, sb, limit)
      is TdApi.PageBlockPullQuote -> appendRichTextPlainWithSpace(block.text, sb, limit)
      is TdApi.PageBlockThinking -> appendRichTextPlainWithSpace(block.text, sb, limit)
      is TdApi.PageBlockMathematicalExpression -> {
        if (!block.expression.isNullOrEmpty()) {
          if (sb.isNotEmpty()) sb.append(' ')
          appendCapped(block.expression, sb, limit)
        }
      }
      is TdApi.PageBlockBlockQuote -> block.blocks?.forEach { appendBlockPlainText(it, sb, limit) }
      is TdApi.PageBlockExpandableBlockQuote -> block.blocks?.forEach { appendBlockPlainText(it, sb, limit) }
      is TdApi.PageBlockDetails -> appendRichTextPlainWithSpace(block.header, sb, limit)
      is TdApi.PageBlockList -> block.items?.forEach { item -> item.blocks?.forEach { appendBlockPlainText(it, sb, limit) } }
      is TdApi.PageBlockCover -> if (block.cover != null) appendBlockPlainText(block.cover, sb, limit)
    }
  }

  private fun appendRichTextPlainWithSpace(richText: TdApi.RichText?, sb: StringBuilder, limit: Int) {
    if (richText == null || sb.length >= limit) return
    val before = sb.length
    if (before > 0 && !sb[before - 1].isWhitespace()) sb.append(' ')
    appendRichTextPlain(richText, sb, limit)
  }

  private fun appendRichTextPlain(richText: TdApi.RichText?, sb: StringBuilder, limit: Int) {
    if (richText == null || sb.length >= limit) return
    when (richText) {
      is TdApi.RichTextPlain -> appendCapped(richText.text, sb, limit)
      is TdApi.RichTexts -> richText.texts?.forEach { appendRichTextPlain(it, sb, limit) }
      is TdApi.RichTextBold -> appendRichTextPlain(richText.text, sb, limit)
      is TdApi.RichTextItalic -> appendRichTextPlain(richText.text, sb, limit)
      is TdApi.RichTextUnderline -> appendRichTextPlain(richText.text, sb, limit)
      is TdApi.RichTextStrikethrough -> appendRichTextPlain(richText.text, sb, limit)
      is TdApi.RichTextSpoiler -> appendRichTextPlain(richText.text, sb, limit)
      is TdApi.RichTextFixed -> appendRichTextPlain(richText.text, sb, limit)
      is TdApi.RichTextSubscript -> appendRichTextPlain(richText.text, sb, limit)
      is TdApi.RichTextSuperscript -> appendRichTextPlain(richText.text, sb, limit)
      is TdApi.RichTextMarked -> appendRichTextPlain(richText.text, sb, limit)
      is TdApi.RichTextUrl -> appendRichTextPlain(richText.text, sb, limit)
      is TdApi.RichTextMention -> appendRichTextPlain(richText.text, sb, limit)
      is TdApi.RichTextMentionName -> appendRichTextPlain(richText.text, sb, limit)
      is TdApi.RichTextHashtag -> appendRichTextPlain(richText.text, sb, limit)
      is TdApi.RichTextCashtag -> appendRichTextPlain(richText.text, sb, limit)
      is TdApi.RichTextEmailAddress -> appendRichTextPlain(richText.text, sb, limit)
      is TdApi.RichTextPhoneNumber -> appendRichTextPlain(richText.text, sb, limit)
      is TdApi.RichTextBankCardNumber -> appendRichTextPlain(richText.text, sb, limit)
      is TdApi.RichTextTonAddress -> appendRichTextPlain(richText.text, sb, limit)
      is TdApi.RichTextBotCommand -> appendRichTextPlain(richText.text, sb, limit)
      is TdApi.RichTextDateTime -> appendRichTextPlain(richText.text, sb, limit)
      is TdApi.RichTextAnchorLink -> appendRichTextPlain(richText.text, sb, limit)
      is TdApi.RichTextReferenceLink -> appendRichTextPlain(richText.text, sb, limit)
      is TdApi.RichTextDiff -> appendRichTextPlain(richText.text, sb, limit)
      is TdApi.RichTextCustomEmoji -> appendCapped(richText.alternativeText, sb, limit)
      is TdApi.RichTextMathematicalExpression -> appendCapped(richText.expression, sb, limit)
      is TdApi.RichTextButton -> appendRichTextPlain(richText.button?.text, sb, limit)
    }
  }

  private fun appendCapped(text: String?, sb: StringBuilder, limit: Int) {
    if (text.isNullOrEmpty() || sb.length >= limit) return
    val remaining = limit - sb.length
    if (text.length <= remaining) {
      sb.append(text)
    } else {
      sb.append(text, 0, remaining)
    }
  }
}
