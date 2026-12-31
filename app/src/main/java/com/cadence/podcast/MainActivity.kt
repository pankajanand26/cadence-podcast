package com.cadence.podcast

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.cadence.podcast.ui.navigation.CadenceApp
import com.cadence.podcast.ui.viewmodel.CadenceViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: CadenceViewModel by viewModels {
        val container = (application as CadenceApplication).container
        CadenceViewModel.Factory(container.repository, container.playbackController)
    }

    private val pendingSharedUrl = mutableStateOf<Pair<Long, String>?>(null)

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        handleIncomingIntent(intent)

        setContent {
            CadenceApp(
                viewModel = viewModel,
                incomingSharedUrl = pendingSharedUrl.value?.second,
                incomingSharedNonce = pendingSharedUrl.value?.first ?: 0L,
                onConsumeSharedUrl = { pendingSharedUrl.value = null }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            Intent.ACTION_SEND -> {
                val shared = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
                val extractedUrl = com.cadence.podcast.data.sources.YouTubeAudioResolver.extractHttpUrlOnly(shared)
                if (!extractedUrl.isNullOrBlank()) {
                    pendingSharedUrl.value = System.nanoTime() to extractedUrl
                }
            }
            Intent.ACTION_VIEW -> {
                val data = intent.data ?: return
                val scheme = data.scheme.orEmpty().lowercase()
                if (scheme == "content") {
                    runCatching {
                        contentResolver.openInputStream(data)?.bufferedReader()?.use { it.readText() }
                    }.getOrNull()?.let { xml ->
                        if (xml.contains("<opml", ignoreCase = true)) {
                            viewModel.importOpml(xml)
                        }
                    }
                } else {
                    pendingSharedUrl.value = System.nanoTime() to data.toString()
                }
            }
        }
    }
}
