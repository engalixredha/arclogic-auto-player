package com.arlogic.autoplayer.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import com.arlogic.autoplayer.data.Track
import com.arlogic.autoplayer.data.toMediaItem

/** Compose-friendly mirror of the MediaController connected to PlaybackService. */
class PlayerState(val controller: MediaController) : Player.Listener {
    var current by mutableStateOf<MediaItem?>(null)
    var isPlaying by mutableStateOf(false)
    var shuffle by mutableStateOf(false)
    var repeat by mutableIntStateOf(Player.REPEAT_MODE_OFF)
    var queue by mutableStateOf<List<MediaItem>>(emptyList())
    var queueIndex by mutableIntStateOf(0)

    init {
        controller.addListener(this)
        sync(rebuildQueue = true)
    }

    private fun sync(rebuildQueue: Boolean) {
        current = controller.currentMediaItem
        isPlaying = controller.isPlaying
        shuffle = controller.shuffleModeEnabled
        repeat = controller.repeatMode
        queueIndex = controller.currentMediaItemIndex
        if (rebuildQueue) {
            queue = (0 until controller.mediaItemCount).map { controller.getMediaItemAt(it) }
        }
    }

    override fun onEvents(player: Player, events: Player.Events) {
        sync(rebuildQueue = events.contains(Player.EVENT_TIMELINE_CHANGED))
    }

    fun playTracks(list: List<Track>, index: Int, shuffleOn: Boolean? = null) {
        if (list.isEmpty()) return
        if (shuffleOn != null) controller.shuffleModeEnabled = shuffleOn
        controller.setMediaItems(list.map { it.toMediaItem() }, index.coerceIn(0, list.size - 1), 0L)
        controller.prepare()
        controller.play()
    }

    fun playNext(track: Track) {
        val idx = if (controller.mediaItemCount == 0) 0 else controller.currentMediaItemIndex + 1
        controller.addMediaItem(idx, track.toMediaItem())
        if (controller.mediaItemCount == 1) controller.prepare()
    }

    fun togglePlay() {
        if (controller.isPlaying) controller.pause() else {
            if (controller.playbackState == Player.STATE_IDLE) controller.prepare()
            controller.play()
        }
    }
}
