package com.arlogic.autoplayer

import android.Manifest
import android.content.ComponentName
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.arlogic.autoplayer.data.Library
import com.arlogic.autoplayer.service.PlaybackService
import com.arlogic.autoplayer.ui.ArTheme
import com.arlogic.autoplayer.ui.AppScaffold
import com.arlogic.autoplayer.ui.PlayerState
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            lifecycleScope.launch { Library.refresh() }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Library.init(applicationContext)
        lifecycleScope.launch { Library.refresh() }

        val perms = if (Build.VERSION.SDK_INT >= 33) {
            arrayOf(
                Manifest.permission.READ_MEDIA_AUDIO,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.POST_NOTIFICATIONS,
            )
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        permissionLauncher.launch(perms)

        setContent {
            ArTheme {
                val ctx = LocalContext.current
                var ps by remember { mutableStateOf<PlayerState?>(null) }
                DisposableEffect(Unit) {
                    val token = SessionToken(ctx, ComponentName(ctx, PlaybackService::class.java))
                    val future = MediaController.Builder(ctx, token).buildAsync()
                    future.addListener({
                        try {
                            ps = PlayerState(future.get())
                        } catch (_: Exception) {
                        }
                    }, ContextCompat.getMainExecutor(ctx))
                    onDispose {
                        ps = null
                        MediaController.releaseFuture(future)
                    }
                }
                AppScaffold(ps)
            }
        }
    }
}
