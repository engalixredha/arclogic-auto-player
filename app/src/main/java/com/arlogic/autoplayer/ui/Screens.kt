package com.arlogic.autoplayer.ui

import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import coil.compose.AsyncImage
import com.arlogic.autoplayer.data.Library
import com.arlogic.autoplayer.data.Track
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// ---------------------------------------------------------------------------------------------
// Root scaffold: tabs, mini-player, full-screen player
// ---------------------------------------------------------------------------------------------

@Composable
fun AppScaffold(ps: PlayerState?) {
    var tab by remember { mutableIntStateOf(0) }
    var detail by remember { mutableStateOf<Pair<String, String>?>(null) }
    var showPlayer by remember { mutableStateOf(false) }
    var watching by remember { mutableStateOf(false) }
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val hideChrome = tab == 4 && watching && landscape

    BackHandler(enabled = detail != null && !showPlayer) { detail = null }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                if (!hideChrome) Column {
                    if (ps?.current != null) MiniPlayer(ps) { showPlayer = true }
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        val items = listOf(
                            "Library" to Icons.Filled.LibraryMusic,
                            "Search" to Icons.Filled.Search,
                            "Playlists" to Icons.AutoMirrored.Filled.QueueMusic,
                            "Streams" to Icons.Filled.Cloud,
                            "Watch" to Icons.Filled.Movie,
                        )
                        items.forEachIndexed { i, (label, icon) ->
                            NavigationBarItem(
                                selected = tab == i,
                                onClick = { tab = i; detail = null },
                                icon = { Icon(icon, contentDescription = label) },
                                label = { Text(label) },
                            )
                        }
                    }
                }
            },
        ) { padding ->
            Box(Modifier.padding(padding).fillMaxSize()) {
                val d = detail
                if (d != null) {
                    DetailScreen(d.first, d.second, ps) { detail = null }
                } else when (tab) {
                    0 -> LibraryScreen(ps) { k, t -> detail = k to t }
                    1 -> SearchScreen(ps)
                    2 -> PlaylistsScreen { k, t -> detail = k to t }
                    3 -> StreamsScreen(ps)
                    else -> WatchScreen(ps, landscape) { watching = it }
                }
            }
        }
        val cur = ps
        if (showPlayer && cur != null) {
            FullPlayer(cur) { showPlayer = false }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Shared building blocks
// ---------------------------------------------------------------------------------------------

@Composable
fun Artwork(uri: String?, modifier: Modifier = Modifier, iconSize: Dp = 24.dp) {
    Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
        Icon(
            Icons.Filled.MusicNote, contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(iconSize),
        )
        if (uri != null) {
            AsyncImage(
                model = uri, contentDescription = null,
                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
fun TrackRow(track: Track, ps: PlayerState?, playlistId: String? = null, onClick: () -> Unit) {
    val favs by Library.favorites.collectAsState()
    val playlists by Library.playlists.collectAsState()
    var menu by remember { mutableStateOf(false) }
    val isFav = track.id in favs
    val isCurrent = ps?.current?.mediaId == track.id

    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(track.artworkUri, Modifier.size(48.dp).clip(RoundedCornerShape(4.dp)))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                track.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Medium,
            )
            Text(
                (if (track.isVideo) "Video · " else "") + track.artist,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp,
            )
        }
        IconButton(onClick = { Library.toggleFavorite(track.id) }) {
            Icon(
                if (isFav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                contentDescription = "Favorite",
                tint = if (isFav) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Box {
            IconButton(onClick = { menu = true }) {
                Icon(Icons.Filled.MoreVert, contentDescription = "More", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Play next") }, onClick = { ps?.playNext(track); menu = false })
                if (playlistId != null) {
                    DropdownMenuItem(
                        text = { Text("Remove from this playlist") },
                        onClick = { Library.removeFromPlaylist(playlistId, track.id); menu = false },
                    )
                }
                if (playlists.isEmpty()) {
                    DropdownMenuItem(text = { Text("Create a playlist first") }, onClick = { menu = false })
                }
                playlists.forEach { pl ->
                    DropdownMenuItem(
                        text = { Text("Add to ${pl.name}") },
                        onClick = { Library.addToPlaylist(pl.id, track.id); menu = false },
                    )
                }
            }
        }
    }
}

@Composable
fun TrackList(tracks: List<Track>, ps: PlayerState?, playlistId: String? = null) {
    if (tracks.isEmpty()) {
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text("Nothing here yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    LazyColumn(Modifier.fillMaxSize()) {
        itemsIndexed(tracks, key = { _, t -> t.id }) { index, t ->
            TrackRow(t, ps, playlistId) { ps?.playTracks(tracks, index) }
        }
    }
}

@Composable
fun GroupList(names: List<String>, prefix: String, onOpen: (String, String) -> Unit) {
    val local by Library.local.collectAsState()
    if (names.isEmpty()) {
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text("Nothing here yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    LazyColumn(Modifier.fillMaxSize()) {
        items(names, key = { it }) { name ->
            val members = local.filter {
                when (prefix) {
                    "album:" -> it.album == name
                    "artist:" -> it.artist == name
                    else -> it.folder == name
                }
            }
            Row(
                Modifier.fillMaxWidth().clickable { onOpen(prefix + name, name) }.padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Artwork(members.firstOrNull { it.artworkUri != null }?.artworkUri, Modifier.size(52.dp).clip(RoundedCornerShape(4.dp)))
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                    Text("${members.size} tracks", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Tabs
// ---------------------------------------------------------------------------------------------

@Composable
fun LibraryScreen(ps: PlayerState?, onOpen: (String, String) -> Unit) {
    val local by Library.local.collectAsState()
    val streams by Library.streams.collectAsState()
    val favs by Library.favorites.collectAsState()
    var sub by remember { mutableIntStateOf(0) }
    val labels = listOf("Songs", "Albums", "Artists", "Folders", "Favorites")

    Column(Modifier.fillMaxSize()) {
        Text(
            "Your library", fontSize = 26.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
        )
        ScrollableTabRow(
            selectedTabIndex = sub, edgePadding = 8.dp,
            containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.primary,
        ) {
            labels.forEachIndexed { i, l ->
                Tab(selected = sub == i, onClick = { sub = i }, text = { Text(l) })
            }
        }
        when (sub) {
            0 -> TrackList(local, ps)
            1 -> GroupList(remember(local) { Library.albums() }, "album:", onOpen)
            2 -> GroupList(remember(local) { Library.artists() }, "artist:", onOpen)
            3 -> GroupList(remember(local) { Library.folders() }, "folder:", onOpen)
            else -> TrackList(remember(local, streams, favs) { Library.tracksFor("fav") }, ps)
        }
    }
}

@Composable
fun DetailScreen(key: String, title: String, ps: PlayerState?, onBack: () -> Unit) {
    val local by Library.local.collectAsState()
    val streams by Library.streams.collectAsState()
    val playlists by Library.playlists.collectAsState()
    val favs by Library.favorites.collectAsState()
    val tracks = remember(key, local, streams, playlists, favs) { Library.tracksFor(key) }
    val playlistId = if (key.startsWith("pl:")) key.removePrefix("pl:") else null

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
            Text(title, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { ps?.playTracks(tracks, 0) }) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("Play")
            }
            OutlinedButton(onClick = { ps?.playTracks(tracks, 0, shuffleOn = true) }) {
                Icon(Icons.Filled.Shuffle, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("Shuffle")
            }
        }
        TrackList(tracks, ps, playlistId)
    }
}

@Composable
fun SearchScreen(ps: PlayerState?) {
    val local by Library.local.collectAsState()
    val streams by Library.streams.collectAsState()
    var q by remember { mutableStateOf("") }
    val results = remember(q, local, streams) { Library.search(q) }

    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = q, onValueChange = { q = it }, singleLine = true,
            placeholder = { Text("Songs, artists, albums") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            modifier = Modifier.fillMaxWidth().padding(16.dp),
        )
        if (q.isBlank()) {
            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text("Search your music, videos and streams", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            TrackList(results, ps)
        }
    }
}

@Composable
fun PlaylistsScreen(onOpen: (String, String) -> Unit) {
    val playlists by Library.playlists.collectAsState()
    var creating by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Playlists", fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Button(onClick = { creating = true }) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("New")
            }
        }
        if (playlists.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text("Create a playlist, then add songs from any track's menu", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                items(playlists, key = { it.id }) { pl ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onOpen("pl:" + pl.id, pl.name) }.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = null, modifier = Modifier.size(40.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(pl.name, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${pl.trackIds.size} tracks", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                        }
                        IconButton(onClick = { Library.deletePlaylist(pl.id) }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Delete", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }

    if (creating) {
        AlertDialog(
            onDismissRequest = { creating = false },
            title = { Text("New playlist") },
            text = {
                OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, placeholder = { Text("Name") })
            },
            confirmButton = {
                TextButton(onClick = { Library.createPlaylist(name); name = ""; creating = false }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { creating = false }) { Text("Cancel") } },
        )
    }
}

@Composable
fun StreamsScreen(ps: PlayerState?) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val streams by Library.streams.collectAsState()
    val links by Library.links.collectAsState()
    var url by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var ytTitle by remember { mutableStateOf("") }
    var ytUrl by remember { mutableStateOf("") }
    var ytGroup by remember { mutableStateOf("") }

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Text("Podcasts & streams", fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(16.dp))
            OutlinedTextField(
                value = url, onValueChange = { url = it }, singleLine = true,
                placeholder = { Text("RSS feed or direct audio URL") },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )
            Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = !busy && url.isNotBlank(), onClick = {
                    busy = true
                    scope.launch {
                        try {
                            val n = Library.importFeed(url)
                            status = "Added $n episodes"
                            url = ""
                        } catch (e: Exception) {
                            status = "Could not load feed: ${e.message}"
                        }
                        busy = false
                    }
                }) { Text("Add feed") }
                OutlinedButton(enabled = url.isNotBlank(), onClick = {
                    Library.addStreamUrl(url)
                    status = "Stream added"
                    url = ""
                }) { Text("Add stream") }
            }
            if (status.isNotEmpty()) {
                Text(status, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp))
            }
        }
        itemsIndexed(streams, key = { _, t -> t.id }) { index, t ->
            Row(
                Modifier.fillMaxWidth().clickable { ps?.playTracks(streams, index) }.padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Artwork(t.artworkUri, Modifier.size(44.dp).clip(RoundedCornerShape(4.dp)))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                    Text(t.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                }
                IconButton(onClick = { Library.removeStream(t.id) }) {
                    Icon(Icons.Filled.Delete, contentDescription = "Remove", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        item {
            Text("YouTube links", fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, top = 24.dp, end = 16.dp))
            Text(
                "Links open in the official YouTube app. YouTube doesn't allow background audio extraction, so they can't play through the Android Auto player.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            OutlinedTextField(
                value = ytUrl, onValueChange = { ytUrl = it }, singleLine = true,
                placeholder = { Text("https://youtube.com/watch?v=...") },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            )
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = ytTitle, onValueChange = { ytTitle = it }, singleLine = true,
                    placeholder = { Text("Title") }, modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = ytGroup, onValueChange = { ytGroup = it }, singleLine = true,
                    placeholder = { Text("Playlist") }, modifier = Modifier.weight(1f),
                )
            }
            Button(
                enabled = ytUrl.contains("youtube.com") || ytUrl.contains("youtu.be"),
                onClick = {
                    Library.addLink(ytTitle, ytUrl, ytGroup)
                    ytUrl = ""; ytTitle = ""
                },
                modifier = Modifier.padding(16.dp),
            ) { Text("Save link") }
        }
        val grouped = links.groupBy { it.group }
        grouped.forEach { (group, groupLinks) ->
            item(key = "g-$group") {
                Text(
                    group, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp),
                )
            }
            items(groupLinks, key = { it.id }) { l ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(l.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                        Text(l.url, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                    }
                    IconButton(onClick = {
                        try {
                            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(l.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        } catch (_: Exception) {
                        }
                    }) { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = "Open in YouTube") }
                    IconButton(onClick = { Library.removeLink(l.id) }) {
                        Icon(Icons.Filled.Delete, contentDescription = "Remove", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

// ---------------------------------------------------------------------------------------------
// Players
// ---------------------------------------------------------------------------------------------

@Composable
fun MiniPlayer(ps: PlayerState, onOpen: () -> Unit) {
    val md = ps.current?.mediaMetadata
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).clickable(onClick = onOpen).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(md?.artworkUri?.toString(), Modifier.size(44.dp).clip(RoundedCornerShape(4.dp)))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(md?.title?.toString() ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
            Text(md?.artist?.toString() ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        }
        IconButton(onClick = { ps.togglePlay() }) {
            Icon(if (ps.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, contentDescription = "Play/Pause")
        }
        IconButton(onClick = { ps.controller.seekToNext() }) {
            Icon(Icons.Filled.SkipNext, contentDescription = "Next")
        }
    }
}

private fun formatTime(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}

@Composable
fun FullPlayer(ps: PlayerState, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    var showQueue by remember { mutableStateOf(false) }
    var pos by remember { mutableLongStateOf(0L) }
    var dur by remember { mutableLongStateOf(0L) }
    var dragging by remember { mutableStateOf(false) }
    val md = ps.current?.mediaMetadata

    LaunchedEffect(ps.current, ps.isPlaying) {
        while (true) {
            if (!dragging) pos = ps.controller.currentPosition
            dur = ps.controller.duration.coerceAtLeast(0L)
            delay(400)
        }
    }

    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).systemBarsPadding().padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Close", modifier = Modifier.size(32.dp)) }
            Text("Now playing", modifier = Modifier.weight(1f), fontWeight = FontWeight.Medium)
            IconButton(onClick = { showQueue = !showQueue }) {
                Icon(
                    Icons.AutoMirrored.Filled.QueueMusic, contentDescription = "Queue",
                    tint = if (showQueue) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
                )
            }
        }

        if (showQueue) {
            LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                itemsIndexed(ps.queue) { i, item ->
                    val current = i == ps.queueIndex
                    Row(
                        Modifier.fillMaxWidth().clickable {
                            ps.controller.seekToDefaultPosition(i)
                            ps.controller.play()
                        }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Artwork(item.mediaMetadata.artworkUri?.toString(), Modifier.size(44.dp).clip(RoundedCornerShape(4.dp)))
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(
                                item.mediaMetadata.title?.toString() ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis,
                                color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
                            )
                            Text(
                                item.mediaMetadata.artist?.toString() ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp,
                            )
                        }
                    }
                }
            }
        } else {
            Spacer(Modifier.height(8.dp))
            Artwork(
                md?.artworkUri?.toString(),
                Modifier.weight(1f, fill = false).fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(8.dp)),
                iconSize = 96.dp,
            )
            Spacer(Modifier.weight(1f, fill = false))
        }

        Column(Modifier.fillMaxWidth().padding(top = 16.dp)) {
            Text(md?.title?.toString() ?: "", fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(md?.artist?.toString() ?: "", color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }

        val range = maxOf(dur, 1L).toFloat()
        Slider(
            value = pos.coerceIn(0L, maxOf(dur, 1L)).toFloat(),
            onValueChange = { dragging = true; pos = it.toLong() },
            onValueChangeFinished = { ps.controller.seekTo(pos); dragging = false },
            valueRange = 0f..range,
            enabled = dur > 0,
        )
        Row(Modifier.fillMaxWidth()) {
            Text(formatTime(pos), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            Text(if (dur > 0) formatTime(dur) else "--:--", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        Row(
            Modifier.fillMaxWidth().padding(vertical = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { ps.controller.shuffleModeEnabled = !ps.shuffle }) {
                Icon(
                    Icons.Filled.Shuffle, contentDescription = "Shuffle",
                    tint = if (ps.shuffle) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
                )
            }
            IconButton(onClick = { ps.controller.seekToPrevious() }) {
                Icon(Icons.Filled.SkipPrevious, contentDescription = "Previous", modifier = Modifier.size(36.dp))
            }
            IconButton(
                onClick = { ps.togglePlay() },
                modifier = Modifier.size(68.dp).background(Color.White, CircleShape),
            ) {
                Icon(
                    if (ps.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = "Play/Pause", tint = Color.Black, modifier = Modifier.size(40.dp),
                )
            }
            IconButton(onClick = { ps.controller.seekToNext() }) {
                Icon(Icons.Filled.SkipNext, contentDescription = "Next", modifier = Modifier.size(36.dp))
            }
            IconButton(onClick = {
                ps.controller.repeatMode = when (ps.repeat) {
                    Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                    Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                    else -> Player.REPEAT_MODE_OFF
                }
            }) {
                Icon(
                    if (ps.repeat == Player.REPEAT_MODE_ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                    contentDescription = "Repeat",
                    tint = if (ps.repeat != Player.REPEAT_MODE_OFF) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
                )
            }
        }
    }
}
