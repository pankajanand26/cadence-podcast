package com.cadence.podcast

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.mutableStateOf
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.cadence.podcast.ui.navigation.CadenceApp
import com.cadence.podcast.ui.viewmodel.CadenceViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: CadenceViewModel by viewModels {
        val container = (application as CadenceApplication).container
        CadenceViewModel.Factory(container.repository, container.playbackController)
    }

    private val pendingSharedUrl = mutableStateOf<Pair<Long, String>?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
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
