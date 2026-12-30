package com.cadence.podcast.data.sources

import com.cadence.podcast.data.model.SourceConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

data class SyncResult(
    val pulledFeedUrls: List<String>,
    val removedFeedUrls: List<String> = emptyList(),
    val pushedAddedCount: Int = 0,
    val pushedRemovedCount: Int = 0,
    val nextSyncTimestampSeconds: Long = 0L,
    val syncedFeedUrls: Set<String> = emptySet(),
    val message: String
)

internal data class GPodderPullPayload(
    val addUrls: List<String>,
    val removeUrls: List<String>,
    val serverTimestampSeconds: Long?
)

internal data class GPodderUploadDelta(
    val toAdd: List<String>,
    val toRemove: List<String>
)

/**
 * gPodder / Nextcloud Podcast Sync (gpoddernet) REST client.
 * Compatible with gpodder.net, Nextcloud GPodder Sync, and AntennaPod self-hosted sync servers.
 */
class GPodderSyncClient(private val client: OkHttpClient) {

    suspend fun syncSubscriptions(
        config: SourceConfig,
        localFeedUrls: List<String>,
        previousSyncedFeedUrls: Set<String> = emptySet(),
        sinceTimestampSeconds: Long = 0L
    ): Result<SyncResult> = withContext(Dispatchers.IO) {
        if (!config.isConfigured) {
            return@withContext Result.failure(IllegalStateException("Enter server URL, username, and password first."))
        }
        val base = config.serverUrl.trim().trimEnd('/')
        val userId = config.userId.trim()
        val auth = Credentials.basic(userId, config.apiSecret.trim())
        val deviceId = "cadence-android"

        try {
            val baseEndpoint = buildSubscriptionsEndpoint(base, userId, deviceId)
            val pullUrl = buildPullUrl(base, userId, deviceId, sinceTimestampSeconds)
            val pullReq = Request.Builder()
                .url(pullUrl)
                .header("Authorization", auth)
                .build()

            val pullPayload = client.newCall(pullReq).execute().use { res ->
                if (!res.isSuccessful) {
                    throw IllegalStateException("gPodder pull failed (HTTP ${res.code})")
                }
                val body = res.body?.string().orEmpty()
                parsePullResponse(body)
            }

            val uploadDelta = computeUploadDelta(
                localFeedUrls = localFeedUrls,
                previousSyncedFeedUrls = previousSyncedFeedUrls,
                pulledAdded = pullPayload.addUrls,
                pulledRemoved = pullPayload.removeUrls
            )

            var pushedAdded = 0
            var pushedRemoved = 0
            var pushTimestamp: Long? = null
            if (uploadDelta.toAdd.isNotEmpty() || uploadDelta.toRemove.isNotEmpty()) {
                val payload = JSONObject()
                    .put("add", JSONArray(uploadDelta.toAdd))
                    .put("remove", JSONArray(uploadDelta.toRemove))
                    .toString()
                val pushReq = Request.Builder()
                    .url(baseEndpoint)
                    .header("Authorization", auth)
                    .post(payload.toRequestBody("application/json".toMediaType()))
                    .build()
                client.newCall(pushReq).execute().use { res ->
                    if (!res.isSuccessful) {
                        throw IllegalStateException("gPodder push failed (HTTP ${res.code})")
                    }
                    val pushBody = res.body?.string().orEmpty()
                    pushTimestamp = runCatching { JSONObject(pushBody).optLong("timestamp", -1L) }
                        .getOrNull()
                        ?.takeIf { it > 0L }
                    pushedAdded = uploadDelta.toAdd.size
                    pushedRemoved = uploadDelta.toRemove.size
                }
            }

            val mergedSynced = ((localFeedUrls.toSet() + pullPayload.addUrls) - pullPayload.removeUrls.toSet())
            val nextTimestamp = pushTimestamp
                ?: pullPayload.serverTimestampSeconds
                ?: (System.currentTimeMillis() / 1000L)

            val summary = buildString {
                append("Synced: +${pullPayload.addUrls.size}/-${pullPayload.removeUrls.size} remote")
                if (pushedAdded > 0 || pushedRemoved > 0) {
                    append(", +$pushedAdded/-$pushedRemoved pushed")
                }
            }

            Result.success(
                SyncResult(
                    pulledFeedUrls = pullPayload.addUrls,
                    removedFeedUrls = pullPayload.removeUrls,
                    pushedAddedCount = pushedAdded,
                    pushedRemovedCount = pushedRemoved,
                    nextSyncTimestampSeconds = nextTimestamp,
                    syncedFeedUrls = mergedSynced,
                    message = summary
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    companion object {
        internal fun buildSubscriptionsEndpoint(
            baseUrl: String,
            userId: String,
            deviceId: String = "cadence-android"
        ): String {
            val cleanBase = baseUrl.trim().trimEnd('/')
            return if (cleanBase.contains("gpoddersync")) {
                "$cleanBase/subscriptions"
            } else {
                val encodedUser = URLEncoder.encode(userId.trim(), "UTF-8")
                "$cleanBase/api/2/subscriptions/$encodedUser/$deviceId.json"
            }
        }

        internal fun buildPullUrl(
            baseUrl: String,
            userId: String,
            deviceId: String = "cadence-android",
            sinceTimestampSeconds: Long = 0L
        ): String {
            val endpoint = buildSubscriptionsEndpoint(baseUrl, userId, deviceId)
            return if (sinceTimestampSeconds > 0L) {
                "$endpoint?since=$sinceTimestampSeconds"
            } else {
                endpoint
            }
        }

        internal fun parsePullResponse(body: String): GPodderPullPayload {
            val trimmed = body.trim()
            if (trimmed.isEmpty()) {
                return GPodderPullPayload(emptyList(), emptyList(), null)
            }
            val addUrls = mutableListOf<String>()
            val removeUrls = mutableListOf<String>()
            var timestamp: Long? = null

            val obj = runCatching { JSONObject(trimmed) }.getOrNull()
            if (obj != null) {
                val addArr = obj.optJSONArray("add")
                if (addArr != null) {
                    for (i in 0 until addArr.length()) {
                        val u = addArr.optString(i).trim()
                        if (u.startsWith("http")) addUrls += u
                    }
                }
                val removeArr = obj.optJSONArray("remove")
                if (removeArr != null) {
                    for (i in 0 until removeArr.length()) {
                        val u = removeArr.optString(i).trim()
                        if (u.startsWith("http")) removeUrls += u
                    }
                }
                val ts = obj.optLong("timestamp", -1L)
                if (ts > 0L) timestamp = ts
                return GPodderPullPayload(addUrls.distinct(), removeUrls.distinct(), timestamp)
            }

            val rootArr = JSONArray(trimmed)
            for (i in 0 until rootArr.length()) {
                val u = rootArr.optString(i).trim()
                if (u.startsWith("http")) addUrls += u
            }
            return GPodderPullPayload(addUrls.distinct(), emptyList(), null)
        }

        internal fun computeUploadDelta(
            localFeedUrls: List<String>,
            previousSyncedFeedUrls: Set<String>,
            pulledAdded: List<String>,
            pulledRemoved: List<String>
        ): GPodderUploadDelta {
            val localSet = localFeedUrls.filter { it.startsWith("http") }.toSet()
            val pulledAddSet = pulledAdded.toSet()
            val pulledRemoveSet = pulledRemoved.toSet()

            val toAdd = (localSet - previousSyncedFeedUrls - pulledAddSet).toList()
            val toRemove = if (previousSyncedFeedUrls.isNotEmpty()) {
                (previousSyncedFeedUrls - localSet - pulledRemoveSet).toList()
            } else {
                emptyList()
            }
            return GPodderUploadDelta(toAdd = toAdd, toRemove = toRemove)
        }
    }
}

