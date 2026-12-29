package com.cadence.podcast

import android.app.Application
import com.cadence.podcast.data.local.CadenceDatabase
import com.cadence.podcast.data.local.SettingsDataStore
import com.cadence.podcast.data.repository.PodcastRepository
import com.cadence.podcast.data.sources.YouTubeAudioResolver
import com.cadence.podcast.playback.PlaybackController
import com.cadence.podcast.work.EpisodeDownloadManager
import com.cadence.podcast.work.FeedRefreshWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class AppContainer(application: Application) {
    val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .addInterceptor { chain ->
            val request = chain.request().newBuilder()
                .header("User-Agent", "CadencePodcast/1.0 (Android; RSS/Podcasting2.0)")
                .build()
            chain.proceed(request)
        }
        .build()

    val database: CadenceDatabase = CadenceDatabase.getInstance(application)
    val settingsStore: SettingsDataStore = SettingsDataStore(application)
    val youTubeAudioResolver: YouTubeAudioResolver = YouTubeAudioResolver(okHttpClient)
    val downloadManager: EpisodeDownloadManager = EpisodeDownloadManager(
        context = application,
        client = okHttpClient,
        episodeDao = database.episodeDao(),
        youTubeAudioResolver = youTubeAudioResolver
    )
    val repository: PodcastRepository = PodcastRepository(
        context = application,
        okHttpClient = okHttpClient,
        podcastDao = database.podcastDao(),
        episodeDao = database.episodeDao(),
        queueDao = database.queueDao(),
        bookmarkDao = database.bookmarkDao(),
        sourceConfigDao = database.sourceConfigDao(),
        playlistDao = database.playlistDao(),
        playbackEventDao = database.playbackEventDao(),
        settingsStore = settingsStore,
        downloadManager = downloadManager,
        youTubeAudioResolver = youTubeAudioResolver
    )
    val playbackController: PlaybackController = PlaybackController(application, repository)
}

class CadenceApplication : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        appScope.launch {
            container.repository.ensureDefaultsInitialized()
            val settings = container.settingsStore.settingsFlow.first()
            FeedRefreshWorker.schedule(this@CadenceApplication, settings.refreshIntervalHours)
        }
    }
}
