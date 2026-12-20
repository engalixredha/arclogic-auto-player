package com.arlogic.autoplayer.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.arlogic.autoplayer.data.Library

sealed interface WatchSource {
    data class Direct(val url: String, val title: String) : WatchSource
    data class Youtube(val id: String, val url: String) : WatchSource
    data class Web(val url: String) : WatchSource
}

private val YT_REGEX =
    Regex("""(?:youtu\.be/|youtube\.com/(?:watch\?(?:.*&)?v=|embed/|shorts/|live/))([A-Za-z0-9_-]{11})""")

private val DIRECT_EXT = listOf(
    ".mp4", ".mkv", ".webm", ".mov", ".m3u8", ".mpd", ".ts", ".mp3", ".aac", ".flac", ".m4a", ".ogg",
)

fun classifyLink(raw: String): WatchSource? {
    val text = raw.trim()
    if (text.isEmpty()) return null
    val url = if (text.startsWith("http://") || text.startsWith("https://")) text else "https://$text"
    YT_REGEX.find(url)?.let { return WatchSource.Youtube(it.groupValues[1], url) }
    val path = url.substringBefore('?').lowercase()
    if (DIRECT_EXT.any { path.endsWith(it) }) return WatchSource.Direct(url, url.substringAfterLast('/'))
    return WatchSource.Web(url)
}

fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

/** Lets embedded players (e.g. the YouTube fullscreen button) go fullscreen over the whole window. */
private class FullscreenChromeClient(private val activity: Activity?) : WebChromeClient() {
    private var customView: View? = null
    private var callback: CustomViewCallback? = null

    override fun onShowCustomView(view: View, cb: CustomViewCallback) {
        val act = activity
        if (customView != null || act == null) {
            cb.onCustomViewHidden()
            return
        }
        customView = view
        callback = cb
        (act.window.decorView as ViewGroup).addView(
            view,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
        )
        act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    }

    override fun onHideCustomView() {
        customView?.let { (it.parent as? ViewGroup)?.removeView(it) }
        customView = null
        callback?.onCustomViewHidden()
        callback = null
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }
}

@Composable
private fun ExoVideo(url: String, modifier: Modifier) {
    val ctx = LocalContext.current
    val player = remember(url) {
        ExoPlayer.Builder(ctx)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
            .also {
                it.setMediaItem(MediaItem.fromUri(url))
                it.prepare()
                it.playWhenReady = true
            }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    AndroidView(
        modifier = modifier,
        factory = { c ->
            PlayerView(c).apply {
                this.player = player
                useController = true
                keepScreenOn = true
            }
        },
        update = { it.player = player },
    )
}

@Composable
private fun YoutubeEmbed(id: String, modifier: Modifier) {
    val html = remember(id) {
        """
        <html><body style="margin:0;background:#000">
        <iframe style="position:absolute;top:0;left:0;width:100%;height:100%;border:0"
          src="https://www.youtube.com/embed/$id?playsinline=1&autoplay=1&rel=0"
          allow="autoplay; encrypted-media; picture-in-picture; fullscreen" allowfullscreen></iframe>
        </body></html>
        """.trimIndent()
    }
    AndroidView(
        modifier = modifier,
        factory = { c ->
            WebView(c).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.mediaPlaybackRequiresUserGesture = false
                setBackgroundColor(android.graphics.Color.BLACK)
                webChromeClient = FullscreenChromeClient(c.findActivity())
                webViewClient = WebViewClient()
                loadDataWithBaseURL("https://www.youtube.com", html, "text/html", "utf-8", null)
            }
        },
        onRelease = { it.destroy() },
    )
}

@Composable
private fun WebBrowser(url: String, onRef: (WebView?) -> Unit, modifier: Modifier) {
    AndroidView(
        modifier = modifier,
        factory = { c ->
            WebView(c).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.mediaPlaybackRequiresUserGesture = false
                settings.loadWithOverviewMode = true
                webChromeClient = FullscreenChromeClient(c.findActivity())
                webViewClient = WebViewClient()
                loadUrl(url)
                onRef(this)
            }
        },
        onRelease = {
            onRef(null)
            it.destroy()
        },
    )
}

@Composable
fun WatchScreen(ps: PlayerState?, landscape: Boolean, onWatching: (Boolean) -> Unit) {
    val ctx = LocalContext.current
    val local by Library.local.collectAsState()
    val links by Library.links.collectAsState()
    var input by remember { mutableStateOf("") }
    var source by remember { mutableStateOf<WatchSource?>(null) }
    var webRef by remember { mutableStateOf<WebView?>(null) }
    val videos = remember(local) { local.filter { it.isVideo } }

    LaunchedEffect(source) { onWatching(source != null) }
    BackHandler(enabled = source != null) {
        val w = webRef
        if (source is WatchSource.Web && w != null && w.canGoBack()) w.goBack() else source = null
    }

    fun start(s: WatchSource?) {
        if (s != null) {
            ps?.controller?.pause()
            source = s
        }
    }

    val src = source
    val fullBleed = src != null && landscape

    Column(Modifier.fillMaxSize()) {
        if (!fullBleed) {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = input, onValueChange = { input = it }, singleLine = true,
                    placeholder = { Text("YouTube, video link or website") },
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Button(enabled = input.isNotBlank(), onClick = { start(classifyLink(input)) }) { Text("Go") }
            }
        }

        if (src != null) {
            val boxMod = when {
                fullBleed -> Modifier.fillMaxSize()
                src is WatchSource.Web -> Modifier.weight(1f).fillMaxWidth()
                else -> Modifier.fillMaxWidth().aspectRatio(16f / 9f)
            }
            Box(boxMod.background(Color.Black)) {
                key(src) {
                    when (src) {
                        is WatchSource.Direct -> ExoVideo(src.url, Modifier.fillMaxSize())
                        is WatchSource.Youtube -> YoutubeEmbed(src.id, Modifier.fillMaxSize())
                        is WatchSource.Web -> WebBrowser(src.url, { webRef = it }, Modifier.fillMaxSize())
                    }
                }
            }
            if (!fullBleed) {
                Row(Modifier.padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { source = null }) { Text("Close") }
                    if (src is WatchSource.Youtube) {
                        TextButton(onClick = {
                            try {
                                ctx.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse(src.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                )
                            } catch (_: Exception) {
                            }
                        }) { Text("Open in YouTube app") }
                    }
                }
            }
        }

        if (!fullBleed && src !is WatchSource.Web) {
            LazyColumn(Modifier.fillMaxSize()) {
                item {
                    Text(
                        "Local videos", fontWeight = FontWeight.Bold, fontSize = 18.sp,
                        modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 4.dp),
                    )
                    if (videos.isEmpty()) {
                        Text(
                            "No videos found on this phone", color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                }
                items(videos, key = { it.id }) { v ->
                    Row(
                        Modifier.fillMaxWidth().clickable { start(WatchSource.Direct(v.uri, v.title)) }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.Movie, contentDescription = null, modifier = Modifier.size(32.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(v.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                item {
                    Text(
                        "Saved YouTube links", fontWeight = FontWeight.Bold, fontSize = 18.sp,
                        modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
                    )
                    if (links.isEmpty()) {
                        Text(
                            "Save links in the Streams tab and they show up here",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                }
                items(links, key = { it.id }) { l ->
                    Column(
                        Modifier.fillMaxWidth().clickable { start(classifyLink(l.url)) }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Text(l.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                        Text(
                            l.group, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
