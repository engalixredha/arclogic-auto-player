package com.arlogic.autoplayer.data

data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val uri: String,
    val durationMs: Long,
    val folder: String,
    val isVideo: Boolean = false,
    val isStream: Boolean = false,
    val artworkUri: String? = null,
)

data class Playlist(
    val id: String,
    val name: String,
    val trackIds: List<String>,
)

/** A saved YouTube (or other web) link, organised into a named group. */
data class SavedLink(
    val id: String,
    val title: String,
    val url: String,
    val group: String,
)
