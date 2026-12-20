package com.arlogic.autoplayer.data

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata

/** Separator between a browse-parent key and a track id inside a browse-tree media id. */
const val SEP = "@@"

object Ids {
    const val ROOT = "root"
}

fun Track.toMediaItem(parentKey: String? = null): MediaItem {
    val md = MediaMetadata.Builder()
        .setTitle(title)
        .setArtist(artist)
        .setAlbumTitle(album)
        .setArtworkUri(artworkUri?.let { Uri.parse(it) })
        .setIsPlayable(true)
        .setIsBrowsable(false)
        .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
        .build()
    return MediaItem.Builder()
        .setMediaId(if (parentKey != null) "$parentKey$SEP$id" else id)
        .setUri(uri)
        .setMediaMetadata(md)
        .build()
}

fun browsableItem(id: String, title: String, mediaType: Int, subtitle: String? = null): MediaItem {
    val md = MediaMetadata.Builder()
        .setTitle(title)
        .setSubtitle(subtitle)
        .setIsBrowsable(true)
        .setIsPlayable(false)
        .setMediaType(mediaType)
        .build()
    return MediaItem.Builder().setMediaId(id).setMediaMetadata(md).build()
}
