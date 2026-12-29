package com.cadence.podcast.data.sources

import com.cadence.podcast.data.model.Chapter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Headers
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request as NpRequest
import org.schabi.newpipe.extractor.downloader.Response as NpResponse
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.stream.StreamInfo
import java.io.IOException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class AudioStreamCandidate(
    val url: String,
    val mimeType: String,
    val averageBitrateKbps: Int,
    val fileSuffix: String,
    val isM4a: Boolean
)

data class ResolvedYouTubeAudio(
    val videoId: String,
    val watchUrl: String,
    val streamUrl: String,
    val mimeType: String,
    val fileSuffix: String,
    val averageBitrateKbps: Int,
    val title: String,
    val author: String,
    val description: String,
    val artworkUrl: String,
    val durationMs: Long,
    val chapters: List<Chapter>,
    val resolvedAtMs: Long = System.currentTimeMillis()
)

/**
 * Resolves YouTube video watch URLs (watch?v=, youtu.be/, shorts/, live/) directly into
 * audio-only streams (M4A/AAC preferred, WebM/Opus fallback) using NewPipeExtractor,
 * allowing Cadence's existing ExoPlayer service & download manager to treat YouTube videos
 * identically to audio podcasts (background playback, screen-off, speed, trim silence,
 * voice boost, chapters, sleep timer, queue, playlists, stats, and offline audio downloads).
 */
class YouTubeAudioResolver(private val client: OkHttpClient) {

    private val streamCache = ConcurrentHashMap<String, ResolvedYouTubeAudio>()

    suspend fun resolveAudio(
        rawUrl: String,
        forceRefresh: Boolean = false
    ): Result<ResolvedYouTubeAudio> = withContext(Dispatchers.IO) {
        val videoId = extractVideoId(rawUrl)
            ?: return@withContext Result.failure(IllegalArgumentException("Not a valid YouTube video URL"))
        val watchUrl = canonicalWatchUrl(videoId)
        val now = System.currentTimeMillis()

        if (!forceRefresh) {
            val cached = streamCache[videoId]
            if (cached != null && isCacheEntryFresh(cached.resolvedAtMs, now)) {
                return@withContext Result.success(cached)
            }
        }

        try {
            ensureInitialized(client)
            val info = StreamInfo.getInfo(watchUrl)
            val candidates = info.audioStreams
                .filter { it.isUrl && it.content.isNotBlank() }
                .map { stream ->
                    val fmt = stream.format
                    AudioStreamCandidate(
                        url = stream.content,
                        mimeType = fmt?.mimeType ?: "audio/mp4",
                        averageBitrateKbps = stream.averageBitrate.coerceAtLeast(0),
                        fileSuffix = fmt?.suffix ?: "m4a",
                        isM4a = fmt == MediaFormat.M4A || fmt?.mimeType?.contains("mp4", true) == true
                    )
                }

            val best = pickBestAudioStream(candidates)
                ?: return@withContext Result.failure(
                    IllegalStateException("No audio-only stream available for this YouTube video.")
                )

            val bestThumb = info.thumbnails
                .maxByOrNull { it.width * it.height }
                ?.url
                .orEmpty()

            val chapters = info.streamSegments.mapIndexed { idx, seg ->
                val startMs = seg.startTimeSeconds.coerceAtLeast(0) * 1000L
                val nextStartMs = info.streamSegments.getOrNull(idx + 1)?.startTimeSeconds?.let { it * 1000L }
                Chapter(
                    title = seg.title.ifBlank { "Chapter ${idx + 1}" },
                    startTimeMs = startMs,
                    endTimeMs = nextStartMs,
                    imageUrl = seg.previewUrl?.takeIf { it.isNotBlank() },
                    url = seg.url?.takeIf { it.isNotBlank() }
                )
            }

            val resolved = ResolvedYouTubeAudio(
                videoId = videoId,
                watchUrl = watchUrl,
                streamUrl = best.url,
                mimeType = best.mimeType,
                fileSuffix = best.fileSuffix,
                averageBitrateKbps = best.averageBitrateKbps,
                title = info.name.ifBlank { "YouTube Audio" },
                author = info.uploaderName.ifBlank { "YouTube" },
                description = runCatching { info.description.content() }.getOrDefault(""),
                artworkUrl = bestThumb,
                durationMs = info.duration.coerceAtLeast(0L) * 1000L,
                chapters = chapters,
                resolvedAtMs = now
            )
            streamCache[videoId] = resolved
            Result.success(resolved)
        } catch (e: ReCaptchaException) {
            Result.failure(IllegalStateException("YouTube temporarily requested verification. Try again later."))
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.message ?: "Unable to extract YouTube audio stream"))
        }
    }

    fun getCachedChapters(rawUrl: String): List<Chapter> {
        val videoId = extractVideoId(rawUrl) ?: return emptyList()
        return streamCache[videoId]?.chapters.orEmpty()
    }

    fun clearCache() {
        streamCache.clear()
    }

    companion object {
        const val CACHE_TTL_MS: Long = 30 * 60_000L
        const val PREFERRED_MAX_BITRATE_KBPS: Int = 192

        private val VIDEO_ID_REGEX = Regex("^[A-Za-z0-9_-]{11}$")
        private val WATCH_PARAM_REGEX = Regex("[?&]v=([A-Za-z0-9_-]{11})")
        private val PATH_VIDEO_REGEX = Regex(
            "(?:youtu\\.be/|youtube\\.com/(?:shorts|live|embed|v)/)([A-Za-z0-9_-]{11})",
            RegexOption.IGNORE_CASE
        )

        @Volatile
        private var initialized: Boolean = false

        private fun ensureInitialized(client: OkHttpClient) {
            if (!initialized) {
                synchronized(this) {
                    if (!initialized) {
                        NewPipe.init(OkHttpNewPipeDownloader(client))
                        initialized = true
                    }
                }
            }
        }

        fun extractVideoId(rawUrl: String?): String? {
            val trimmed = rawUrl?.trim().orEmpty()
            if (trimmed.isBlank()) return null
            val lower = trimmed.lowercase(Locale.US)
            if (!lower.contains("youtube.com") && !lower.contains("youtu.be")) return null
            // Never treat playlist or channel pages as single video IDs
            if (lower.contains("/playlist?") || lower.contains("/channel/") || lower.contains("/feeds/videos.xml")) {
                return null
            }

            val fromQuery = WATCH_PARAM_REGEX.find(trimmed)?.groupValues?.get(1)
            if (fromQuery != null && VIDEO_ID_REGEX.matches(fromQuery)) return fromQuery

            val fromPath = PATH_VIDEO_REGEX.find(trimmed)?.groupValues?.get(1)
            if (fromPath != null && VIDEO_ID_REGEX.matches(fromPath)) return fromPath

            return null
        }

        fun isYouTubeWatchUrl(rawUrl: String?): Boolean = extractVideoId(rawUrl) != null

        fun canonicalWatchUrl(videoId: String): String = "https://www.youtube.com/watch?v=$videoId"

        fun isCacheEntryFresh(resolvedAtMs: Long, nowMs: Long, ttlMs: Long = CACHE_TTL_MS): Boolean {
            if (resolvedAtMs <= 0L || nowMs < resolvedAtMs) return false
            return (nowMs - resolvedAtMs) < ttlMs
        }

        /**
         * Selects the best audio-only stream for podcast playback:
         * 1. Prefers M4A/AAC (universal seeking & `.m4a` offline support across Android devices)
         * 2. Caps preference at <= 192 kbps for fast startup & sensible data usage, otherwise picks best available.
         */
        fun pickBestAudioStream(candidates: List<AudioStreamCandidate>): AudioStreamCandidate? {
            val valid = candidates.filter { it.url.isNotBlank() }
            if (valid.isEmpty()) return null

            val pool = valid.filter { it.isM4a }.ifEmpty { valid }
            val podcastFriendly = pool.filter { it.averageBitrateKbps in 1..PREFERRED_MAX_BITRATE_KBPS }
            return if (podcastFriendly.isNotEmpty()) {
                podcastFriendly.maxByOrNull { it.averageBitrateKbps }
            } else {
                pool.maxByOrNull { it.averageBitrateKbps }
            }
        }
    }
}

private class OkHttpNewPipeDownloader(private val client: OkHttpClient) : Downloader() {

    override fun execute(request: NpRequest): NpResponse {
        val headersBuilder = Headers.Builder()
        request.headers().forEach { (name, values) ->
            headersBuilder.removeAll(name)
            values.forEach { value -> headersBuilder.add(name, value) }
        }
        headersBuilder.set(
            "User-Agent",
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0"
        )
        val hasAcceptLang = request.headers().keys.any { it.equals("Accept-Language", ignoreCase = true) }
        if (!hasAcceptLang) {
            headersBuilder.set("Accept-Language", "en-US, en;q=0.9")
        }

        val data = request.dataToSend()
        val body = when {
            data != null -> data.toRequestBody(null)
            request.httpMethod().equals("POST", ignoreCase = true) -> ByteArray(0).toRequestBody(null)
            else -> null
        }

        val okReq = okhttp3.Request.Builder()
            .url(request.url())
            .method(request.httpMethod(), body)
            .headers(headersBuilder.build())
            .build()

        client.newCall(okReq).execute().use { res ->
            if (res.code == 429) {
                throw ReCaptchaException("reCaptcha Challenge requested", request.url())
            }
            val responseBody = res.body?.string() ?: ""
            val responseHeaders = res.headers.toMultimap()
            return NpResponse(
                res.code,
                res.message,
                responseHeaders,
                responseBody,
                res.request.url.toString()
            )
        }
    }
}
