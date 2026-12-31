package com.cadence.podcast

import android.app.Application
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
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
import java.io.File
import java.util.concurrent.TimeUnit

@OptIn(UnstableApi::class)
class AppContainer(application: Application) {
    val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .addInterceptor { chain ->
            val req = chain.request()
            val updated = if (req.header("User-Agent") == null) {
                req.newBuilder()
                    .header("User-Agent", "CadencePodcast/1.0 (Android; RSS/Podcasting2.0)")
                    .build()
            } else {
                req
            }
            chain.proceed(updated)
        }
        .build()

    val youTubeHttpClient: OkHttpClient = OkHttpClient.Builder()
        .dns(YouTubeAudioResolver.ipv4FirstDns())
        .protocols(listOf(okhttp3.Protocol.HTTP_1_1))
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .callTimeout(40, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .followRedirects(true)
        .followSslRedirects(true)
        .cookieJar(YouTubeAudioResolver.inMemoryCookieJar())
        .build()

    val mediaHttpClient: OkHttpClient = OkHttpClient.Builder()
        .dns(YouTubeAudioResolver.ipv4FirstDns())
        .protocols(listOf(okhttp3.Protocol.HTTP_1_1))
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .followRedirects(true)
        .followSslRedirects(true)
        .addInterceptor { chain ->
            val req = chain.request()
            val host = req.url.host
            val isYouTubeHost = YouTubeAudioResolver.isYouTubeMediaHost(host)
            val builder = req.newBuilder()
            if (req.header("User-Agent") == null) {
                builder.header(
                    "User-Agent",
                    if (isYouTubeHost) YouTubeAudioResolver.DEFAULT_USER_AGENT
                    else "CadencePodcast/1.0 (Android; RSS/Podcasting2.0)"
                )
            }
            if (isYouTubeHost && req.header("Accept") == null) {
                builder.header("Accept", "*/*")
            }
            chain.proceed(builder.build())
        }
        .build()

    val mediaStreamCache: SimpleCache by lazy {
        val dir = File(application.cacheDir, "media_stream_cache").apply { mkdirs() }
        SimpleCache(
            dir,
            LeastRecentlyUsedCacheEvictor(150L * 1024L * 1024L),
            StandaloneDatabaseProvider(application)
        )
    }

    val database: CadenceDatabase = CadenceDatabase.getInstance(application)
    val settingsStore: SettingsDataStore = SettingsDataStore(application)
    val youTubeAudioResolver: YouTubeAudioResolver = YouTubeAudioResolver(youTubeHttpClient)
    val downloadManager: EpisodeDownloadManager = EpisodeDownloadManager(
        context = application,
        client = mediaHttpClient,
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

class CadenceApplication : Application(), ImageLoaderFactory {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        appScope.launch {
            container.repository.ensureDefaultsInitialized()
            container.downloadManager.reconcileOrphanedDownloads()
            val settings = container.settingsStore.settingsFlow.first()
            FeedRefreshWorker.schedule(this@CadenceApplication, settings.refreshIntervalHours)
        }
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .okHttpClient { container.okHttpClient }
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.20)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(cacheDir, "coil_image_cache"))
                    .maxSizeBytes(64L * 1024L * 1024L)
                    .build()
            }
            .respectCacheHeaders(false)
            .crossfade(false)
            .build()
    }
}
