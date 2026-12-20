package com.arlogic.autoplayer.service

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import com.arlogic.autoplayer.MainActivity
import com.arlogic.autoplayer.data.Ids
import com.arlogic.autoplayer.data.Library
import com.arlogic.autoplayer.data.SEP
import com.arlogic.autoplayer.data.browsableItem
import com.arlogic.autoplayer.data.toMediaItem
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.guava.future

/**
 * Background playback service. Exposes the library tree to Android Auto / Bluetooth / lock screen
 * controllers through a Media3 MediaLibrarySession.
 */
class PlaybackService : MediaLibraryService() {

    private var session: MediaLibrarySession? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        Library.init(applicationContext)

        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        // Video files play as audio only: no video renderer output is ever needed.
        player.trackSelectionParameters = player.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
            .build()

        val activityIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session = MediaLibrarySession.Builder(this, player, LibraryCallback())
            .setSessionActivity(activityIntent)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }

    private fun children(parentId: String): List<MediaItem> = when (parentId) {
        Ids.ROOT -> listOf(
            browsableItem("songs", "Songs", MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
            browsableItem("albums", "Albums", MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS),
            browsableItem("artists", "Artists", MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS),
            browsableItem("folders", "Folders", MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
            browsableItem("playlists", "Playlists", MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS),
            browsableItem("fav", "Favorites", MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
            browsableItem("streams", "Podcasts & streams", MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
        )
        "albums" -> Library.albums().map { browsableItem("album:$it", it, MediaMetadata.MEDIA_TYPE_ALBUM) }
        "artists" -> Library.artists().map { browsableItem("artist:$it", it, MediaMetadata.MEDIA_TYPE_ARTIST) }
        "folders" -> Library.folders().map { browsableItem("folder:$it", it, MediaMetadata.MEDIA_TYPE_FOLDER_MIXED) }
        "playlists" -> Library.playlists.value.map {
            browsableItem("pl:${it.id}", it.name, MediaMetadata.MEDIA_TYPE_PLAYLIST, "${it.trackIds.size} tracks")
        }
        else -> Library.tracksFor(parentId).map { it.toMediaItem(parentId) }
    }

    private fun resolve(item: MediaItem): MediaItem {
        if (item.localConfiguration != null) return item
        val id = item.mediaId.substringAfter(SEP)
        return Library.byId(id)?.toMediaItem() ?: item
    }

    private inner class LibraryCallback : MediaLibrarySession.Callback {

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> = Futures.immediateFuture(
            LibraryResult.ofItem(
                browsableItem(Ids.ROOT, "ArLogic Player", MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
                params,
            ),
        )

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> =
            scope.future<LibraryResult<ImmutableList<MediaItem>>> {
                Library.ensureLoaded()
                val all = children(parentId)
                val from = (page.toLong() * pageSize.toLong()).coerceIn(0L, all.size.toLong()).toInt()
                val to = (from.toLong() + pageSize.toLong()).coerceIn(0L, all.size.toLong()).toInt()
                LibraryResult.ofItemList(ImmutableList.copyOf(all.subList(from, to)), params)
            }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String,
        ): ListenableFuture<LibraryResult<MediaItem>> = scope.future<LibraryResult<MediaItem>> {
            Library.ensureLoaded()
            val track = Library.byId(mediaId.substringAfter(SEP))
            if (track != null) LibraryResult.ofItem(track.toMediaItem(), null)
            else LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE)
        }

        override fun onSearch(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<Void>> = scope.future<LibraryResult<Void>> {
            Library.ensureLoaded()
            session.notifySearchResultChanged(browser, query, Library.search(query).size, params)
            LibraryResult.ofVoid()
        }

        override fun onGetSearchResult(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> =
            scope.future<LibraryResult<ImmutableList<MediaItem>>> {
                Library.ensureLoaded()
                val res = Library.search(query).map { it.toMediaItem() }
                val from = (page.toLong() * pageSize.toLong()).coerceIn(0L, res.size.toLong()).toInt()
                val to = (from.toLong() + pageSize.toLong()).coerceIn(0L, res.size.toLong()).toInt()
                LibraryResult.ofItemList(ImmutableList.copyOf(res.subList(from, to)), params)
            }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> = scope.future<MutableList<MediaItem>> {
            Library.ensureLoaded()
            mediaItems.map { resolve(it) }.toMutableList()
        }

        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> =
            scope.future<MediaSession.MediaItemsWithStartPosition> {
                Library.ensureLoaded()
                val first = mediaItems.firstOrNull()

                // Voice search ("play <something>") arrives as an item with only a search query.
                val query = first?.requestMetadata?.searchQuery
                if (first != null && first.mediaId.isEmpty() && !query.isNullOrBlank()) {
                    val hits = Library.search(query)
                    if (hits.isNotEmpty()) {
                        return@future MediaSession.MediaItemsWithStartPosition(
                            hits.map { it.toMediaItem() }, 0, C.TIME_UNSET,
                        )
                    }
                }

                // Tapping one song in a browse list queues the whole list, starting at that song.
                if (mediaItems.size == 1 && first != null && first.mediaId.contains(SEP)) {
                    val parent = first.mediaId.substringBefore(SEP)
                    val trackId = first.mediaId.substringAfter(SEP)
                    val list = Library.tracksFor(parent)
                    val idx = list.indexOfFirst { it.id == trackId }
                    if (idx >= 0) {
                        return@future MediaSession.MediaItemsWithStartPosition(
                            list.map { it.toMediaItem() }, idx, startPositionMs,
                        )
                    }
                }

                MediaSession.MediaItemsWithStartPosition(
                    mediaItems.map { resolve(it) }, startIndex, startPositionMs,
                )
            }
    }
}
