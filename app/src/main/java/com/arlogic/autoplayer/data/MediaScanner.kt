package com.arlogic.autoplayer.data

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import java.io.File

/** Scans MediaStore for local audio files and video files (played as audio only). */
object MediaScanner {

    private val albumArtBase: Uri = Uri.parse("content://media/external/audio/albumart")

    fun scan(context: Context): List<Track> {
        val out = ArrayList<Track>()
        try {
            scanAudio(context, out)
        } catch (_: SecurityException) {
        } catch (_: Exception) {
        }
        try {
            scanVideo(context, out)
        } catch (_: SecurityException) {
        } catch (_: Exception) {
        }
        return out
    }

    private fun scanAudio(context: Context, out: MutableList<Track>) {
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DATA,
        )
        val selection = "${MediaStore.Audio.Media.DURATION} >= 5000 AND " +
            "${MediaStore.Audio.Media.IS_RINGTONE} = 0 AND " +
            "${MediaStore.Audio.Media.IS_NOTIFICATION} = 0 AND " +
            "${MediaStore.Audio.Media.IS_ALARM} = 0"
        context.contentResolver.query(
            collection, projection, selection, null,
            "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC",
        )?.use { c ->
            val iId = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val iTitle = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val iArtist = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val iAlbum = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val iAlbumId = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val iDur = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val iData = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)
            while (c.moveToNext()) {
                val id = c.getLong(iId)
                val artist = c.getString(iArtist).cleanUnknown("Unknown artist")
                val album = c.getString(iAlbum).cleanUnknown("Unknown album")
                val albumId = c.getLong(iAlbumId)
                out.add(
                    Track(
                        id = "a$id",
                        title = c.getString(iTitle) ?: "Untitled",
                        artist = artist,
                        album = album,
                        uri = ContentUris.withAppendedId(collection, id).toString(),
                        durationMs = c.getLong(iDur),
                        folder = folderOf(c.getString(iData)),
                        artworkUri = ContentUris.withAppendedId(albumArtBase, albumId).toString(),
                    ),
                )
            }
        }
    }

    private fun scanVideo(context: Context, out: MutableList<Track>) {
        val collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.TITLE,
            MediaStore.Video.Media.ARTIST,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.DATA,
        )
        context.contentResolver.query(
            collection, projection, "${MediaStore.Video.Media.DURATION} >= 5000", null,
            "${MediaStore.Video.Media.TITLE} COLLATE NOCASE ASC",
        )?.use { c ->
            val iId = c.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
            val iTitle = c.getColumnIndexOrThrow(MediaStore.Video.Media.TITLE)
            val iArtist = c.getColumnIndexOrThrow(MediaStore.Video.Media.ARTIST)
            val iDur = c.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
            val iData = c.getColumnIndexOrThrow(MediaStore.Video.Media.DATA)
            while (c.moveToNext()) {
                val id = c.getLong(iId)
                val folder = folderOf(c.getString(iData))
                out.add(
                    Track(
                        id = "v$id",
                        title = c.getString(iTitle) ?: "Untitled video",
                        artist = c.getString(iArtist).cleanUnknown("Video"),
                        album = folder,
                        uri = ContentUris.withAppendedId(collection, id).toString(),
                        durationMs = c.getLong(iDur),
                        folder = folder,
                        isVideo = true,
                    ),
                )
            }
        }
    }

    private fun folderOf(path: String?): String =
        if (path.isNullOrEmpty()) "Unknown folder" else File(path).parentFile?.name ?: "Unknown folder"

    private fun String?.cleanUnknown(fallback: String): String =
        if (this.isNullOrBlank() || this == "<unknown>") fallback else this
}
