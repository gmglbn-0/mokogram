package dev.mokogram.ui

import org.drinkless.tdlib.TdApi
import org.thunderdog.challegram.R
import org.thunderdog.challegram.core.Lang
import org.thunderdog.challegram.data.TD
import org.thunderdog.challegram.player.TGPlayerController
import org.thunderdog.challegram.telegram.Tdlib
import java.util.Locale

internal object MokoProfileMusicHelper {

  fun toFakeMessage(audio: TdApi.Audio): TdApi.Message {
    return TD.newFakeMessage(audio)
  }

  fun playOrPause(tdlib: Tdlib, targetAudio: TdApi.Audio, allAudios: List<TdApi.Audio>) {
    val tracks = if (allAudios.isEmpty()) listOf(targetAudio) else allAudios
    val messages = ArrayList<TdApi.Message>(tracks.size)
    var targetMessage: TdApi.Message? = null
    for (audio in tracks) {
      val msg = toFakeMessage(audio)
      messages.add(msg)
      if (targetMessage == null && isSameAudio(audio, targetAudio)) {
        targetMessage = msg
      }
    }
    val chosen = targetMessage ?: toFakeMessage(targetAudio).also { messages.add(0, it) }

    val builder = object : TGPlayerController.PlayListBuilder {
      override fun buildPlayList(fromMessage: TdApi.Message): TGPlayerController.PlayList {
        // Reverse order with PLAYLIST_FLAG_REVERSE so playback advances 0 -> 1 -> 2 ...
        val reversed = ArrayList<TdApi.Message>(messages.size)
        var originIndex = 0
        for (i in messages.size - 1 downTo 0) {
          val msg = messages[i]
          if (TGPlayerController.compareTracks(msg, fromMessage)) {
            originIndex = reversed.size
          }
          reversed.add(msg)
        }
        return TGPlayerController.PlayList(reversed, originIndex)
          .setPlayListFlags(TGPlayerController.PLAYLIST_FLAG_REVERSE)
          .setReachedEnds(true, true)
      }

      override fun wouldReusePlayList(
        fromMessage: TdApi.Message,
        isReverse: Boolean,
        hasAltered: Boolean,
        trackList: MutableList<TdApi.Message>,
        playListChatId: Long
      ): Boolean {
        if (!isReverse || hasAltered || playListChatId != 0L || trackList.size != messages.size) {
          return false
        }
        for (msg in trackList) {
          if (TGPlayerController.compareTracks(msg, fromMessage)) {
            return true
          }
        }
        return false
      }
    }

    tdlib.context().player().playPauseMessage(tdlib, chosen, builder)
  }

  fun isSameAudio(a: TdApi.Audio?, b: TdApi.Audio?): Boolean {
    if (a == null || b == null) return false
    if (a === b) return true
    val fa = a.audio
    val fb = b.audio
    if (fa != null && fb != null) {
      if (fa.id != 0 && fb.id != 0 && fa.id == fb.id) return true
      val ra = fa.remote?.uniqueId
      val rb = fb.remote?.uniqueId
      if (!ra.isNullOrEmpty() && ra == rb) return true
    }
    return false
  }

  fun displayTitle(audio: TdApi.Audio): String {
    val title = audio.title?.trim()
    if (!title.isNullOrEmpty()) return title
    val fileName = audio.fileName?.trim()
    if (!fileName.isNullOrEmpty()) {
      val dot = fileName.lastIndexOf('.')
      return if (dot > 0) fileName.substring(0, dot) else fileName
    }
    return Lang.getString(R.string.moko_profile_music_unknown_title)
  }

  fun displayPerformer(audio: TdApi.Audio): String {
    val performer = audio.performer?.trim()
    return if (!performer.isNullOrEmpty()) {
      performer
    } else {
      Lang.getString(R.string.moko_profile_music_unknown_artist)
    }
  }

  fun formatDuration(seconds: Int): String {
    val safe = if (seconds < 0) 0 else seconds
    val hrs = safe / 3600
    val mins = (safe % 3600) / 60
    val secs = safe % 60
    return if (hrs > 0) {
      String.format(Locale.US, "%d:%02d:%02d", hrs, mins, secs)
    } else {
      String.format(Locale.US, "%d:%02d", mins, secs)
    }
  }

  fun formatTrackCount(count: Int): String {
    return if (count == 1) {
      Lang.getString(R.string.moko_profile_music_track_one, count)
    } else {
      Lang.getString(R.string.moko_profile_music_track_other, count)
    }
  }
}
