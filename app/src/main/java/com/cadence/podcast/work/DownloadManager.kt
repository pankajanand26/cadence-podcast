package com.cadence.podcast.work

import android.content.Context
import com.cadence.podcast.data.local.EpisodeDao
import com.cadence.podcast.data.model.DownloadStatus
import com.cadence.podcast.data.model.Episode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap

class EpisodeDownloadManager(
    private val context: Context,
    private val client: OkHttpClient,
    private val episodeDao: EpisodeDao
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = ConcurrentHashMap<String, Job>()

    private val downloadRoot: File
        get() = File(context.getExternalFilesDir(null) ?: context.filesDir, "episodes").apply { mkdirs() }

    fun enqueueDownload(episode: Episode) {
        if (episode.downloadStatus == DownloadStatus.DOWNLOADED && !episode.localPath.isNullOrBlank() && File(episode.localPath).exists()) {
            return
        }
        if (activeJobs.containsKey(episode.id)) return

        val job = scope.launch {
            episodeDao.updateDownloadState(episode.id, DownloadStatus.DOWNLOADING.name, 0f, null, episode.fileSizeBytes)
            val ext = guessExtension(episode.audioUrl, episode.mimeType)
            val showDir = File(downloadRoot, episode.podcastId).apply { mkdirs() }
            val destFile = File(showDir, "${episode.id}.$ext")
            val tempFile = File(showDir, "${episode.id}.$ext.part")

            try {
                val request = Request.Builder().url(episode.audioUrl).build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IllegalStateException("HTTP ${response.code}")
                    }
                    val body = response.body ?: throw IllegalStateException("Empty response")
                    val totalBytes = body.contentLength().takeIf { it > 0 } ?: episode.fileSizeBytes
                    var downloaded = 0L
                    var lastReportMs = 0L

                    body.byteStream().use { input ->
                        FileOutputStream(tempFile).use { output ->
                            val buffer = ByteArray(16 * 1024)
                            while (true) {
                                val read = input.read(buffer)
                                if (read == -1) break
                                output.write(buffer, 0, read)
                                downloaded += read
                                val now = System.currentTimeMillis()
                                if (now - lastReportMs > 350L) {
                                    lastReportMs = now
                                    val progress = if (totalBytes > 0) {
                                        (downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 0.99f)
                                    } else 0.5f
                                    episodeDao.updateDownloadState(
                                        episode.id,
                                        DownloadStatus.DOWNLOADING.name,
                                        progress,
                                        null,
                                        downloaded
                                    )
                                }
                            }
                        }
                    }

                    if (destFile.exists()) destFile.delete()
                    tempFile.renameTo(destFile)
                    episodeDao.updateDownloadState(
                        episode.id,
                        DownloadStatus.DOWNLOADED.name,
                        1.0f,
                        destFile.absolutePath,
                        destFile.length()
                    )
                }
            } catch (_: Exception) {
                tempFile.delete()
                episodeDao.updateDownloadState(episode.id, DownloadStatus.FAILED.name, 0f, null, episode.fileSizeBytes)
            } finally {
                activeJobs.remove(episode.id)
            }
        }
        activeJobs[episode.id] = job
    }

    fun cancelDownload(episodeId: String) {
        activeJobs.remove(episodeId)?.cancel()
        scope.launch {
            episodeDao.updateDownloadState(episodeId, DownloadStatus.NONE.name, 0f, null, 0L)
        }
    }

    suspend fun deleteDownload(episodeId: String) {
        activeJobs.remove(episodeId)?.cancel()
        val ep = episodeDao.getById(episodeId)
        ep?.localPath?.let { path -> runCatching { File(path).delete() } }
        episodeDao.updateDownloadState(episodeId, DownloadStatus.NONE.name, 0f, null, ep?.fileSizeBytes ?: 0L)
    }

    suspend fun cleanupPlayedDownloads() {
        val played = episodeDao.getPlayedDownloads()
        for (ep in played) {
            ep.localPath?.let { runCatching { File(it).delete() } }
            episodeDao.updateDownloadState(ep.id, DownloadStatus.NONE.name, 0f, null, ep.fileSizeBytes)
        }
    }

    suspend fun deleteAllDownloads() {
        activeJobs.values.forEach { it.cancel() }
        activeJobs.clear()
        val downloadedRoot = downloadRoot
        downloadedRoot.deleteRecursively()
        downloadedRoot.mkdirs()
    }

    private fun guessExtension(url: String, mimeType: String): String = when {
        mimeType.contains("mp4", true) || url.contains(".m4a", true) -> "m4a"
        mimeType.contains("ogg", true) || url.contains(".ogg", true) -> "ogg"
        mimeType.contains("opus", true) || url.contains(".opus", true) -> "opus"
        else -> "mp3"
    }
}
