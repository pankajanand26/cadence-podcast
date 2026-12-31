package com.cadence.podcast.work

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.cadence.podcast.CadenceApplication
import com.cadence.podcast.MainActivity
import com.cadence.podcast.data.domain.DownloadResumeHelper
import com.cadence.podcast.data.local.EpisodeDao
import com.cadence.podcast.data.model.DownloadStatus
import com.cadence.podcast.data.model.Episode
import com.cadence.podcast.data.parser.TimeUtils
import com.cadence.podcast.data.sources.YouTubeAudioResolver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

class EpisodeDownloadManager(
    private val context: Context,
    internal val client: OkHttpClient,
    internal val episodeDao: EpisodeDao,
    internal val youTubeAudioResolver: YouTubeAudioResolver? = null
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val workManager: WorkManager by lazy { WorkManager.getInstance(context) }

    internal val downloadRoot: File
        get() = File(context.getExternalFilesDir(null) ?: context.filesDir, "episodes").apply { mkdirs() }

    fun enqueueDownload(episode: Episode, requireUnmetered: Boolean = false) {
        if (episode.downloadStatus == DownloadStatus.DOWNLOADED &&
            !episode.localPath.isNullOrBlank() &&
            File(episode.localPath).exists()
        ) {
            return
        }

        scope.launch {
            episodeDao.updateDownloadState(
                id = episode.id,
                status = DownloadStatus.QUEUED.name,
                progress = episode.downloadProgress.coerceIn(0f, 0.99f),
                localPath = null,
                sizeBytes = episode.fileSizeBytes
            )
        }

        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (requireUnmetered) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .build()

        val request = OneTimeWorkRequestBuilder<EpisodeDownloadWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
            .setInputData(workDataOf(EpisodeDownloadWorker.KEY_EPISODE_ID to episode.id))
            .addTag(DOWNLOAD_WORK_TAG)
            .addTag(episodeTag(episode.id))
            .build()

        workManager.enqueueUniqueWork(
            uniqueWorkName(episode.id),
            ExistingWorkPolicy.KEEP,
            request
        )
    }

    fun cancelDownload(episodeId: String) {
        workManager.cancelUniqueWork(uniqueWorkName(episodeId))
        scope.launch {
            val ep = episodeDao.getById(episodeId)
            deleteEpisodePartFiles(ep?.podcastId, episodeId)
            episodeDao.updateDownloadState(episodeId, DownloadStatus.NONE.name, 0f, null, 0L)
        }
    }

    suspend fun deleteDownload(episodeId: String) {
        workManager.cancelUniqueWork(uniqueWorkName(episodeId))
        val ep = episodeDao.getById(episodeId)
        ep?.localPath?.let { path -> runCatching { File(path).delete() } }
        deleteEpisodePartFiles(ep?.podcastId, episodeId)
        episodeDao.updateDownloadState(episodeId, DownloadStatus.NONE.name, 0f, null, 0L)
    }

    suspend fun cleanupPlayedDownloads() {
        val played = episodeDao.getPlayedDownloads()
        for (ep in played) {
            workManager.cancelUniqueWork(uniqueWorkName(ep.id))
            ep.localPath?.let { runCatching { File(it).delete() } }
            deleteEpisodePartFiles(ep.podcastId, ep.id)
            episodeDao.updateDownloadState(ep.id, DownloadStatus.NONE.name, 0f, null, 0L)
        }
    }

    suspend fun deleteAllDownloads() {
        workManager.cancelAllWorkByTag(DOWNLOAD_WORK_TAG)
        val downloadedRoot = downloadRoot
        downloadedRoot.deleteRecursively()
        downloadedRoot.mkdirs()
        episodeDao.clearAllDownloadStates()
    }

    /**
     * Reconciles orphaned `.part` files and stale QUEUED/DOWNLOADING database states left behind
     * by earlier crashes or hard process kills without active WorkManager jobs.
     */
    suspend fun reconcileOrphanedDownloads() = withContext(Dispatchers.IO) {
        val infos = runCatching { workManager.getWorkInfosByTag(DOWNLOAD_WORK_TAG).await() }.getOrDefault(emptyList())
        val activeWorkEpisodeIds = infos
            .filter { !it.state.isFinished }
            .flatMap { it.tags }
            .filter { it.startsWith(EPISODE_TAG_PREFIX) }
            .map { it.removePrefix(EPISODE_TAG_PREFIX) }
            .toSet()

        val staleDbIds = episodeDao.getInFlightDownloadIds().filterNot { it in activeWorkEpisodeIds }
        staleDbIds.forEach { epId ->
            episodeDao.updateDownloadState(epId, DownloadStatus.NONE.name, 0f, null, 0L)
        }

        val orphanParts = DownloadResumeHelper.collectOrphanPartFiles(downloadRoot, activeWorkEpisodeIds)
        orphanParts.forEach { file ->
            runCatching { file.delete() }
        }
    }

    internal fun deleteEpisodePartFiles(podcastId: String?, episodeId: String) {
        val searchDir = if (!podcastId.isNullOrBlank()) File(downloadRoot, podcastId) else downloadRoot
        if (!searchDir.exists()) return
        searchDir.walkTopDown()
            .filter { it.isFile && it.name.startsWith("$episodeId.") && it.name.endsWith(".part", ignoreCase = true) }
            .forEach { runCatching { it.delete() } }
    }

    companion object {
        internal const val DOWNLOAD_WORK_TAG = "cadence_episode_download"
        internal const val EPISODE_TAG_PREFIX = "dl_ep_"

        internal fun uniqueWorkName(episodeId: String): String = "cadence_dl_$episodeId"
        internal fun episodeTag(episodeId: String): String = "$EPISODE_TAG_PREFIX$episodeId"
    }
}

class EpisodeDownloadWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val episodeId = inputData.getString(KEY_EPISODE_ID) ?: return@withContext Result.failure()
        val app = applicationContext as CadenceApplication
        val manager = app.container.downloadManager
        val episodeDao = manager.episodeDao
        val episode = app.container.repository.getEpisode(episodeId) ?: return@withContext Result.success()

        if (episode.downloadStatus == DownloadStatus.DOWNLOADED &&
            !episode.localPath.isNullOrBlank() &&
            File(episode.localPath).exists()
        ) {
            return@withContext Result.success()
        }

        createNotificationChannel()
        trySetForeground(createForegroundInfo(episode, progressPercent = null, downloadedBytes = 0L, totalBytes = episode.fileSizeBytes))
        episodeDao.updateDownloadState(episode.id, DownloadStatus.DOWNLOADING.name, 0f, null, episode.fileSizeBytes)

        val isYouTube = YouTubeAudioResolver.isYouTubeWatchUrl(episode.audioUrl)
        var activeAudio = if (isYouTube) {
            val resolver = manager.youTubeAudioResolver
                ?: run {
                    episodeDao.updateDownloadState(episode.id, DownloadStatus.FAILED.name, 0f, null, 0L)
                    return@withContext Result.failure()
                }
            val resolved = resolver.resolveAudio(episode.audioUrl).getOrNull()
            if (resolved == null) {
                return@withContext if (runAttemptCount < MAX_RETRY_ATTEMPTS) {
                    episodeDao.updateDownloadState(episode.id, DownloadStatus.QUEUED.name, 0f, null, 0L)
                    Result.retry()
                } else {
                    episodeDao.updateDownloadState(episode.id, DownloadStatus.FAILED.name, 0f, null, 0L)
                    Result.failure()
                }
            }
            if (resolved.durationMs > 0L && episode.durationMs == 0L) {
                episodeDao.updatePosition(episode.id, episode.positionMs, resolved.durationMs)
            }
            resolved
        } else {
            null
        }

        var retriedYouTubeRefresh = false
        var resetRangeOnce = false
        var currentTemp: File? = null

        try {
            while (true) {
                val targetUrl = activeAudio?.streamUrl ?: episode.audioUrl
                val targetMime = activeAudio?.mimeType ?: episode.mimeType
                val ext = activeAudio?.fileSuffix ?: DownloadResumeHelper.guessAudioExtension(targetUrl, targetMime)
                val showDir = File(manager.downloadRoot, episode.podcastId).apply { mkdirs() }
                val destFile = File(showDir, "${episode.id}.$ext")
                val partFile = File(showDir, "${episode.id}.$ext.part")
                currentTemp = partFile

                val existingBytes = if (!resetRangeOnce && partFile.exists()) {
                    partFile.length().coerceAtLeast(0L)
                } else {
                    0L
                }
                val reqBuilder = Request.Builder().url(targetUrl)
                DownloadResumeHelper.buildRangeHeaderValue(existingBytes)?.let { rangeVal ->
                    reqBuilder.header("Range", rangeVal)
                }

                var actionAfterCall = LoopAction.DONE
                manager.client.newCall(reqBuilder.build()).execute().use { response ->
                    when {
                        response.code == 416 && existingBytes > 0L && !resetRangeOnce -> {
                            partFile.delete()
                            resetRangeOnce = true
                            actionAfterCall = LoopAction.RETRY_LOOP
                        }
                        !response.isSuccessful -> {
                            if (isYouTube && !retriedYouTubeRefresh && YouTubeAudioResolver.isRetryableHttpCode(response.code)) {
                                retriedYouTubeRefresh = true
                                partFile.delete()
                                resetRangeOnce = true
                                activeAudio = manager.youTubeAudioResolver
                                    ?.resolveAudio(episode.audioUrl, forceRefresh = true)
                                    ?.getOrNull()
                                    ?: throw IOException("Unable to refresh YouTube audio stream")
                                actionAfterCall = LoopAction.RETRY_LOOP
                            } else if (response.code >= 500 || response.code == 429) {
                                throw IOException("Transient HTTP ${response.code}")
                            } else {
                                throw IllegalStateException("HTTP ${response.code}")
                            }
                        }
                        else -> {
                            val body = response.body ?: throw IOException("Empty response body")
                            val decision = DownloadResumeHelper.resolveHttpResponse(
                                responseCode = response.code,
                                requestedOffset = existingBytes,
                                contentLength = body.contentLength(),
                                contentRangeHeader = response.header("Content-Range")
                            )
                            var downloaded = decision.startByteOffset
                            val totalBytes = decision.totalBytes.takeIf { it > 0L } ?: episode.fileSizeBytes
                            var lastReportMs = 0L

                            body.byteStream().use { input ->
                                FileOutputStream(partFile, decision.appendToPartFile).use { output ->
                                    val buffer = ByteArray(16 * 1024)
                                    while (currentCoroutineContext().isActive) {
                                        val read = input.read(buffer)
                                        if (read == -1) break
                                        output.write(buffer, 0, read)
                                        downloaded += read
                                        val now = System.currentTimeMillis()
                                        if (now - lastReportMs >= PROGRESS_INTERVAL_MS) {
                                            lastReportMs = now
                                            val progress = DownloadResumeHelper.computeProgress(downloaded, totalBytes)
                                            episodeDao.updateDownloadState(
                                                id = episode.id,
                                                status = DownloadStatus.DOWNLOADING.name,
                                                progress = progress,
                                                localPath = null,
                                                sizeBytes = downloaded
                                            )
                                            val pct = if (totalBytes > 0L) (progress * 100).toInt().coerceIn(0, 99) else null
                                            trySetForeground(createForegroundInfo(episode, pct, downloaded, totalBytes))
                                        }
                                    }
                                    output.flush()
                                }
                            }

                            if (!currentCoroutineContext().isActive) {
                                throw CancellationException("Download worker cancelled")
                            }
                            if (destFile.exists()) destFile.delete()
                            if (!partFile.renameTo(destFile)) {
                                partFile.copyTo(destFile, overwrite = true)
                                partFile.delete()
                            }
                            episodeDao.updateDownloadState(
                                id = episode.id,
                                status = DownloadStatus.DOWNLOADED.name,
                                progress = 1.0f,
                                localPath = destFile.absolutePath,
                                sizeBytes = destFile.length()
                            )
                        }
                    }
                }

                if (actionAfterCall == LoopAction.RETRY_LOOP) {
                    continue
                }
                break
            }
            Result.success()
        } catch (ce: CancellationException) {
            withContext(NonCancellable) {
                val dbStatus = episodeDao.getById(episode.id)?.downloadStatus
                val stoppedByCancel = isExplicitCancellation(id)
                if (dbStatus == DownloadStatus.NONE.name || stoppedByCancel) {
                    manager.deleteEpisodePartFiles(episode.podcastId, episode.id)
                    episodeDao.updateDownloadState(episode.id, DownloadStatus.NONE.name, 0f, null, 0L)
                } else {
                    val partialSize = currentTemp?.takeIf { it.exists() }?.length() ?: 0L
                    episodeDao.updateDownloadState(episode.id, DownloadStatus.QUEUED.name, 0f, null, partialSize)
                }
            }
            throw ce
        } catch (io: IOException) {
            Log.w("EpisodeDownloadWorker", "Transient download error for ${episode.id}: ${io.message}", io)
            if (runAttemptCount < MAX_RETRY_ATTEMPTS) {
                val partialSize = currentTemp?.takeIf { it.exists() }?.length() ?: 0L
                episodeDao.updateDownloadState(episode.id, DownloadStatus.QUEUED.name, 0f, null, partialSize)
                Result.retry()
            } else {
                manager.deleteEpisodePartFiles(episode.podcastId, episode.id)
                episodeDao.updateDownloadState(episode.id, DownloadStatus.FAILED.name, 0f, null, 0L)
                Result.failure()
            }
        } catch (e: Exception) {
            Log.w("EpisodeDownloadWorker", "Download failed for ${episode.id}: ${e.message}", e)
            manager.deleteEpisodePartFiles(episode.podcastId, episode.id)
            episodeDao.updateDownloadState(episode.id, DownloadStatus.FAILED.name, 0f, null, 0L)
            Result.failure()
        }
    }

    private suspend fun isExplicitCancellation(workId: java.util.UUID): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && stopReason == WorkInfo.STOP_REASON_CANCELLED_BY_APP) {
            return true
        }
        return runCatching {
            WorkManager.getInstance(applicationContext).getWorkInfoById(workId).await()?.state == WorkInfo.State.CANCELLED
        }.getOrDefault(false)
    }

    private suspend fun trySetForeground(info: ForegroundInfo) {
        try {
            setForeground(info)
        } catch (e: Exception) {
            Log.d("EpisodeDownloadWorker", "Foreground promotion skipped: ${e.message}")
        }
    }

    private fun createNotificationChannel() {
        val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (nm.getNotificationChannel(DOWNLOAD_CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                DOWNLOAD_CHANNEL_ID,
                "Episode Downloads",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows progress for background podcast and audio downloads"
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun createForegroundInfo(
        episode: Episode,
        progressPercent: Int?,
        downloadedBytes: Long,
        totalBytes: Long
    ): ForegroundInfo {
        val openIntent = PendingIntent.getActivity(
            applicationContext,
            episode.id.hashCode(),
            Intent(applicationContext, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val cancelIntent = WorkManager.getInstance(applicationContext).createCancelPendingIntent(id)
        val detailLine = when {
            downloadedBytes > 0L && totalBytes > 0L ->
                "${episode.podcastTitle} · ${TimeUtils.formatFileSize(downloadedBytes)} / ${TimeUtils.formatFileSize(totalBytes)}"
            downloadedBytes > 0L ->
                "${episode.podcastTitle} · ${TimeUtils.formatFileSize(downloadedBytes)}"
            else -> "${episode.podcastTitle} · Preparing download…"
        }

        val notification = NotificationCompat.Builder(applicationContext, DOWNLOAD_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(episode.title)
            .setContentText(detailLine)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(openIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Cancel", cancelIntent)
            .setProgress(100, progressPercent ?: 0, progressPercent == null)
            .build()

        val notifId = NOTIF_ID_BASE + (episode.id.hashCode() and 0x0FFF)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(notifId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(notifId, notification)
        }
    }

    private enum class LoopAction {
        DONE,
        RETRY_LOOP
    }

    companion object {
        const val KEY_EPISODE_ID = "episode_id"
        private const val DOWNLOAD_CHANNEL_ID = "cadence_downloads"
        private const val NOTIF_ID_BASE = 4100
        private const val PROGRESS_INTERVAL_MS = 450L
        private const val MAX_RETRY_ATTEMPTS = 4
    }
}
