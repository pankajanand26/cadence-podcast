package com.cadence.podcast.data.sources

import android.util.Log
import com.cadence.podcast.data.model.Chapter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.Dns
import okhttp3.Headers
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request as NpRequest
import org.schabi.newpipe.extractor.downloader.Response as NpResponse
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.stream.StreamInfo
import java.net.Inet4Address
import java.net.InetAddress
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

data class AudioStreamCandidate(
    val url: String,
    val mimeType: String,
    val averageBitrateKbps: Int,
    val fileSuffix: String,
    val isM4a: Boolean
)

data class VideoFallbackCandidate(
    val url: String,
    val mimeType: String,
    val height: Int,
    val fileSuffix: String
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
 * audio-only streams (M4A/AAC preferred, WebM/Opus fallback, muxed MP4 last resort with
 * ExoPlayer video disabled) using NewPipeExtractor, allowing Cadence's existing ExoPlayer
 * service & download manager to treat YouTube videos identically to audio podcasts.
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
        } else {
            streamCache.remove(videoId)
        }

        val httpTrace = resetHttpTrace()
        try {
            withTimeout(EXTRACTION_TIMEOUT_MS) {
                ensureInitialized(client)
                val info = StreamInfo.getInfo(watchUrl)
                val audioCandidates = runCatching { info.audioStreams }
                    .getOrDefault(emptyList())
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

                val videoCandidates = runCatching { info.videoStreams }
                    .getOrDefault(emptyList())
                    .filter { it.isUrl && it.content.isNotBlank() }
                    .map { stream ->
                        val fmt = stream.format
                        VideoFallbackCandidate(
                            url = stream.content,
                            mimeType = fmt?.mimeType ?: "video/mp4",
                            height = stream.height.coerceAtLeast(0),
                            fileSuffix = fmt?.suffix ?: "mp4"
                        )
                    }

                val best = pickBestAudioStream(audioCandidates)
                    ?: pickFallbackVideoStream(videoCandidates)?.let { fallback ->
                        AudioStreamCandidate(
                            url = fallback.url,
                            mimeType = fallback.mimeType,
                            averageBitrateKbps = 0,
                            fileSuffix = fallback.fileSuffix,
                            isM4a = fallback.mimeType.contains("mp4", true)
                        )
                    }
                    ?: run {
                        val hasHls = runCatching { info.hlsUrl.isNotBlank() }.getOrDefault(false)
                        val hasDash = runCatching { info.dashMpdUrl.isNotBlank() }.getOrDefault(false)
                        val trace = httpTrace.takeLast(6).joinToString(" -> ")
                        return@withTimeout Result.failure(
                            IllegalStateException(
                                "No playable audio stream found (audio=${audioCandidates.size}, video=${videoCandidates.size}, hls=$hasHls, dash=$hasDash). Trace: $trace"
                            )
                        )
                    }

                val bestThumb = runCatching {
                    info.thumbnails.maxByOrNull { it.width * it.height }?.url.orEmpty()
                }.getOrDefault("")

                val segments = runCatching { info.streamSegments }.getOrDefault(emptyList())
                val chapters = segments.mapIndexed { idx, seg ->
                    val startMs = seg.startTimeSeconds.coerceAtLeast(0) * 1000L
                    val nextStartMs = segments.getOrNull(idx + 1)?.startTimeSeconds?.let { it * 1000L }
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
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ReCaptchaException) {
            Log.w(TAG, "YouTube ReCaptcha challenge for $videoId", e)
            val trace = httpTrace.takeLast(4).joinToString(" -> ")
            Result.failure(
                IllegalStateException(
                    "YouTube temporarily requested verification (HTTP 429 / ReCaptcha). Try again later." +
                        if (trace.isNotBlank()) " [$trace]" else ""
                )
            )
        } catch (t: Throwable) {
            Log.w(TAG, "YouTube extraction failed for $videoId: ${t.javaClass.simpleName}: ${t.message}", t)
            val trace = httpTrace.takeLast(4).joinToString(" -> ")
            val msg = formatExtractionError(t) + if (trace.isNotBlank()) " [$trace]" else ""
            Result.failure(IllegalStateException(msg))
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
        private const val TAG = "YouTubeAudioResolver"
        const val EXTRACTION_TIMEOUT_MS: Long = 90_000L
        const val DEFAULT_USER_AGENT: String =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0"
        const val CACHE_TTL_MS: Long = 30 * 60_000L
        const val PREFERRED_MAX_BITRATE_KBPS: Int = 192

        private val FIRST_URL_REGEX = Regex("""https?://\S+""", RegexOption.IGNORE_CASE)
        private val VIDEO_ID_REGEX = Regex("^[A-Za-z0-9_-]{11}$")
        private val WATCH_PARAM_REGEX = Regex("[?&]v=([A-Za-z0-9_-]{11})")
        private val PATH_VIDEO_REGEX = Regex(
            "(?:youtu\\.be/|youtube\\.com/(?:shorts|live|embed|v)/)([A-Za-z0-9_-]{11})",
            RegexOption.IGNORE_CASE
        )

        private val recentHttpTrace = CopyOnWriteArrayList<String>()

        private fun resetHttpTrace(): CopyOnWriteArrayList<String> {
            recentHttpTrace.clear()
            return recentHttpTrace
        }

        internal fun recordHttpEvent(entry: String) {
            recentHttpTrace.add(entry)
            while (recentHttpTrace.size > 16) {
                recentHttpTrace.removeAt(0)
            }
        }

        @Volatile
        private var initialized: Boolean = false

        private fun ensureInitialized(client: OkHttpClient) {
            if (!initialized) {
                synchronized(this) {
                    if (!initialized) {
                        NewPipe.init(
                            OkHttpNewPipeDownloader(client),
                            Localization.DEFAULT,
                            ContentCountry.DEFAULT
                        )
                        initialized = true
                    }
                }
            }
        }

        fun extractFirstUrl(rawText: String?): String {
            val trimmed = rawText?.trim().orEmpty()
            if (trimmed.isBlank()) return ""
            val matched = FIRST_URL_REGEX.find(trimmed)?.value ?: trimmed
            return matched.trimEnd('.', ',', ';', ')', ']', '>', '"', '\'')
        }

        fun ipv4FirstDns(delegate: Dns = Dns.SYSTEM): Dns = object : Dns {
            override fun lookup(hostname: String): List<InetAddress> {
                val addresses = delegate.lookup(hostname)
                return addresses.sortedBy { if (it is Inet4Address) 0 else 1 }
            }
        }

        fun inMemoryCookieJar(): CookieJar = object : CookieJar {
            private val store = ConcurrentHashMap<String, List<Cookie>>()

            override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
                if (cookies.isEmpty()) return
                val existing = store[url.host].orEmpty().associateBy { it.name }.toMutableMap()
                cookies.forEach { cookie ->
                    if (cookie.expiresAt < System.currentTimeMillis()) {
                        existing.remove(cookie.name)
                    } else {
                        existing[cookie.name] = cookie
                    }
                }
                store[url.host] = existing.values.toList()
            }

            override fun loadForRequest(url: HttpUrl): List<Cookie> {
                val now = System.currentTimeMillis()
                return store[url.host].orEmpty().filter { it.expiresAt >= now && it.matches(url) }
            }
        }

        fun isYouTubeMediaHost(host: String?): Boolean {
            val h = host?.lowercase(Locale.US).orEmpty()
            return h == "googlevideo.com" || h.endsWith(".googlevideo.com") ||
                h == "youtube.com" || h.endsWith(".youtube.com") ||
                h == "youtu.be" || h.endsWith(".youtu.be") ||
                h == "ytimg.com" || h.endsWith(".ytimg.com") ||
                h == "googleapis.com" || h.endsWith(".googleapis.com")
        }

        fun buildOkHttpHeaders(rawHeaders: Map<String, List<String>>): Headers {
            val builder = Headers.Builder()
            rawHeaders.forEach { (name, values) ->
                if (name.equals("Content-Length", ignoreCase = true)) return@forEach
                // OkHttp only auto-decompresses gzip; drop Accept-Encoding containing br/zstd
                if (name.equals("Accept-Encoding", ignoreCase = true) &&
                    values.any { it.contains("br", true) || it.contains("zstd", true) }
                ) {
                    return@forEach
                }
                builder.removeAll(name)
                values.forEach { value -> builder.add(name, value) }
            }
            val hasUserAgent = rawHeaders.keys.any { it.equals("User-Agent", ignoreCase = true) }
            if (!hasUserAgent) {
                builder.set("User-Agent", DEFAULT_USER_AGENT)
            }
            val hasAcceptLang = rawHeaders.keys.any { it.equals("Accept-Language", ignoreCase = true) }
            if (!hasAcceptLang) {
                builder.set("Accept-Language", "en-US, en;q=0.9")
            }
            return builder.build()
        }

        fun isRetryableHttpCode(code: Int): Boolean = code == 403 || code == 410

        fun formatExtractionError(error: Throwable): String {
            val detail = error.message?.trim().orEmpty()
            val type = error.javaClass.simpleName.ifBlank { "Error" }
            val cause = error.cause?.takeIf { it !== error }?.let { c ->
                val cType = c.javaClass.simpleName.ifBlank { "Cause" }
                val cMsg = c.message?.trim().orEmpty()
                if (cMsg.isNotBlank()) " (caused by $cType: $cMsg)" else " (caused by $cType)"
            }.orEmpty()
            return when {
                detail.contains("Sign in to confirm", ignoreCase = true) ->
                    "YouTube blocked anonymous access (bot check). Try another network or retry later."
                detail.contains("Timed out waiting for", ignoreCase = true) ->
                    "YouTube extraction timed out after 90s. Check connection and retry."
                detail.isBlank() -> "YouTube error ($type)$cause"
                else -> "YouTube error ($type): $detail$cause"
            }
        }

        fun extractVideoId(rawUrl: String?): String? {
            val trimmed = extractFirstUrl(rawUrl)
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

        /**
         * Last-resort fallback when YouTube omits standalone audio streams: picks the lowest-resolution
         * progressive muxed MP4 stream so ExoPlayer can play audio-only with minimal bandwidth.
         */
        fun pickFallbackVideoStream(candidates: List<VideoFallbackCandidate>): VideoFallbackCandidate? {
            val valid = candidates.filter { it.url.isNotBlank() }
            if (valid.isEmpty()) return null
            val mp4Pool = valid.filter { it.mimeType.contains("mp4", ignoreCase = true) }.ifEmpty { valid }
            val knownHeights = mp4Pool.filter { it.height > 0 }
            return if (knownHeights.isNotEmpty()) {
                knownHeights.minByOrNull { it.height }
            } else {
                mp4Pool.first()
            }
        }
    }
}

private class OkHttpNewPipeDownloader(private val client: OkHttpClient) : Downloader() {

    override fun execute(request: NpRequest): NpResponse {
        val headers = YouTubeAudioResolver.buildOkHttpHeaders(request.headers())
        val contentType = request.headers().entries
            .firstOrNull { it.key.equals("Content-Type", ignoreCase = true) }
            ?.value?.firstOrNull()
            ?.toMediaTypeOrNull()

        val data = request.dataToSend()
        val body = when {
            data != null -> data.toRequestBody(contentType)
            request.httpMethod().equals("POST", ignoreCase = true) -> ByteArray(0).toRequestBody(contentType)
            else -> null
        }

        val okReq = okhttp3.Request.Builder()
            .url(request.url())
            .method(request.httpMethod(), body)
            .headers(headers)
            .build()

        val shortTarget = "${okReq.url.host}${okReq.url.encodedPath}".take(44)
        val startedNs = System.nanoTime()
        YouTubeAudioResolver.recordHttpEvent("TRY ${okReq.method} $shortTarget")
        try {
            client.newCall(okReq).execute().use { res ->
                val ms = (System.nanoTime() - startedNs) / 1_000_000L
                YouTubeAudioResolver.recordHttpEvent("${okReq.method} $shortTarget=${res.code} (${ms}ms)")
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
        } catch (t: Throwable) {
            val ms = (System.nanoTime() - startedNs) / 1_000_000L
            YouTubeAudioResolver.recordHttpEvent("FAIL ${okReq.method} $shortTarget ${t.javaClass.simpleName} (${ms}ms)")
            throw t
        }
    }
}
