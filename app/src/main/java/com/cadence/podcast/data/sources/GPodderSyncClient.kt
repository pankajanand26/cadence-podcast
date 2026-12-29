package com.cadence.podcast.data.sources

import com.cadence.podcast.data.model.SourceConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

data class SyncResult(
    val pulledFeedUrls: List<String>,
    val pushedCount: Int,
    val message: String
)

/**
 * gPodder / Nextcloud Podcast Sync (gpoddernet) REST client.
 * Compatible with gpodder.net, Nextcloud GPodder Sync, and AntennaPod self-hosted sync servers.
 */
class GPodderSyncClient(private val client: OkHttpClient) {

    suspend fun syncSubscriptions(
        config: SourceConfig,
        localFeedUrls: List<String>
    ): Result<SyncResult> = withContext(Dispatchers.IO) {
        if (!config.isConfigured) {
            return@withContext Result.failure(IllegalStateException("Enter server URL, username, and password first."))
        }
        val base = config.serverUrl.trim().trimEnd('/')
        val auth = Credentials.basic(config.userId.trim(), config.apiSecret.trim())
        val deviceId = "cadence-android"

        try {
            // Supports both standard gPodder API and Nextcloud GPodder Sync paths
            val pullEndpoint = if (base.contains("gpoddersync")) {
                "$base/subscriptions"
            } else {
                "$base/api/2/subscriptions/${config.userId.trim()}/$deviceId.json"
            }
            val pullReq = Request.Builder()
                .url(pullEndpoint)
                .header("Authorization", auth)
                .build()

            val pulled = mutableListOf<String>()
            client.newCall(pullReq).execute().use { res ->
                if (res.isSuccessful) {
                    val body = res.body?.string().orEmpty()
                    val obj = runCatching { JSONObject(body) }.getOrNull()
                    val addArr = obj?.optJSONArray("add")
                    if (addArr != null) {
                        for (i in 0 until addArr.length()) {
                            val u = addArr.optString(i)
                            if (u.startsWith("http")) pulled += u
                        }
                    } else {
                        val rootArr = runCatching { JSONArray(body) }.getOrNull()
                        if (rootArr != null) {
                            for (i in 0 until rootArr.length()) {
                                val u = rootArr.optString(i)
                                if (u.startsWith("http")) pulled += u
                            }
                        }
                    }
                }
            }

            // Push missing local subscriptions
            val toPush = localFeedUrls.filterNot { it in pulled }
            var pushedCount = 0
            if (toPush.isNotEmpty()) {
                val payload = JSONObject()
                    .put("add", JSONArray(toPush))
                    .put("remove", JSONArray())
                    .toString()
                val pushReq = Request.Builder()
                    .url(pullEndpoint)
                    .header("Authorization", auth)
                    .post(payload.toRequestBody("application/json".toMediaType()))
                    .build()
                client.newCall(pushReq).execute().use { res ->
                    if (res.isSuccessful) pushedCount = toPush.size
                }
            }

            Result.success(
                SyncResult(
                    pulledFeedUrls = pulled,
                    pushedCount = pushedCount,
                    message = "Synced: ${pulled.size} remote, $pushedCount pushed"
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
