package com.cadence.podcast.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.cadence.podcast.data.model.AppSettings
import com.cadence.podcast.data.model.AutoDownloadPolicy
import com.cadence.podcast.data.model.RepeatMode
import com.cadence.podcast.data.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.cadenceDataStore: DataStore<Preferences> by preferencesDataStore(name = "cadence_settings")

class SettingsDataStore(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val REGION_CODE = stringPreferencesKey("region_code")
        val DEFAULT_SPEED = floatPreferencesKey("default_speed")
        val SKIP_BACK_SECONDS = intPreferencesKey("skip_back_seconds")
        val SKIP_FORWARD_SECONDS = intPreferencesKey("skip_forward_seconds")
        val TRIM_SILENCE = booleanPreferencesKey("trim_silence")
        val VOICE_BOOST = booleanPreferencesKey("voice_boost")
        val AUTO_DOWNLOAD_POLICY = stringPreferencesKey("auto_download_policy")
        val AUTO_DELETE_PLAYED = booleanPreferencesKey("auto_delete_played")
        val REFRESH_INTERVAL_HOURS = intPreferencesKey("refresh_interval_hours")
        val KEEP_LATEST_EPISODES = intPreferencesKey("keep_latest_episodes")
        val STREAM_ON_CELLULAR = booleanPreferencesKey("stream_on_cellular")
        val CONTINUOUS_QUEUE = booleanPreferencesKey("continuous_queue")
        val REPEAT_MODE = stringPreferencesKey("repeat_mode")
        val ONBOARDING_SEEDED = booleanPreferencesKey("onboarding_seeded")
        val LAST_EPISODE_ID = stringPreferencesKey("last_episode_id")
        val GPODDER_SYNCED_URLS = stringSetPreferencesKey("gpodder_synced_urls")
        val GPODDER_SYNC_TIMESTAMP = longPreferencesKey("gpodder_sync_timestamp")
    }

    private fun readSettings(prefs: Preferences): AppSettings = AppSettings(
        themeMode = prefs[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
            ?: ThemeMode.LIGHT,
        regionCode = prefs[Keys.REGION_CODE] ?: "in",
        defaultPlaybackSpeed = prefs[Keys.DEFAULT_SPEED] ?: 1.0f,
        skipBackSeconds = prefs[Keys.SKIP_BACK_SECONDS] ?: 15,
        skipForwardSeconds = prefs[Keys.SKIP_FORWARD_SECONDS] ?: 30,
        trimSilence = prefs[Keys.TRIM_SILENCE] ?: false,
        voiceBoost = prefs[Keys.VOICE_BOOST] ?: false,
        autoDownloadPolicy = prefs[Keys.AUTO_DOWNLOAD_POLICY]
            ?.let { runCatching { AutoDownloadPolicy.valueOf(it) }.getOrNull() }
            ?: AutoDownloadPolicy.WIFI_ONLY,
        autoDeletePlayed = prefs[Keys.AUTO_DELETE_PLAYED] ?: true,
        refreshIntervalHours = prefs[Keys.REFRESH_INTERVAL_HOURS] ?: 4,
        keepLatestEpisodesPerShow = prefs[Keys.KEEP_LATEST_EPISODES] ?: 3,
        streamOnCellular = prefs[Keys.STREAM_ON_CELLULAR] ?: true,
        continuousQueuePlayback = prefs[Keys.CONTINUOUS_QUEUE] ?: true,
        repeatMode = prefs[Keys.REPEAT_MODE]?.let { runCatching { RepeatMode.valueOf(it) }.getOrNull() }
            ?: RepeatMode.OFF
    )

    val settingsFlow: Flow<AppSettings> = context.cadenceDataStore.data.map(::readSettings)

    val lastEpisodeIdFlow: Flow<String?> = context.cadenceDataStore.data.map { it[Keys.LAST_EPISODE_ID] }

    val gPodderSyncedUrlsFlow: Flow<Set<String>> = context.cadenceDataStore.data.map {
        it[Keys.GPODDER_SYNCED_URLS] ?: emptySet()
    }

    val gPodderSyncTimestampFlow: Flow<Long> = context.cadenceDataStore.data.map {
        it[Keys.GPODDER_SYNC_TIMESTAMP] ?: 0L
    }

    val isSeededFlow: Flow<Boolean> = context.cadenceDataStore.data.map { it[Keys.ONBOARDING_SEEDED] ?: false }

    suspend fun markSeeded() {
        context.cadenceDataStore.edit { it[Keys.ONBOARDING_SEEDED] = true }
    }

    suspend fun setLastEpisodeId(episodeId: String) {
        context.cadenceDataStore.edit { it[Keys.LAST_EPISODE_ID] = episodeId }
    }

    suspend fun saveGPodderSyncState(syncedUrls: Set<String>, syncTimestampSeconds: Long) {
        context.cadenceDataStore.edit {
            it[Keys.GPODDER_SYNCED_URLS] = syncedUrls
            it[Keys.GPODDER_SYNC_TIMESTAMP] = syncTimestampSeconds
        }
    }

    suspend fun update(transform: (AppSettings) -> AppSettings): AppSettings {
        var updated = AppSettings()
        context.cadenceDataStore.edit { prefs ->
            val current = readSettings(prefs)
            val next = transform(current)
            updated = next
            prefs[Keys.THEME_MODE] = next.themeMode.name
            prefs[Keys.REGION_CODE] = next.regionCode
            prefs[Keys.DEFAULT_SPEED] = next.defaultPlaybackSpeed
            prefs[Keys.SKIP_BACK_SECONDS] = next.skipBackSeconds
            prefs[Keys.SKIP_FORWARD_SECONDS] = next.skipForwardSeconds
            prefs[Keys.TRIM_SILENCE] = next.trimSilence
            prefs[Keys.VOICE_BOOST] = next.voiceBoost
            prefs[Keys.AUTO_DOWNLOAD_POLICY] = next.autoDownloadPolicy.name
            prefs[Keys.AUTO_DELETE_PLAYED] = next.autoDeletePlayed
            prefs[Keys.REFRESH_INTERVAL_HOURS] = next.refreshIntervalHours
            prefs[Keys.KEEP_LATEST_EPISODES] = next.keepLatestEpisodesPerShow
            prefs[Keys.STREAM_ON_CELLULAR] = next.streamOnCellular
            prefs[Keys.CONTINUOUS_QUEUE] = next.continuousQueuePlayback
            prefs[Keys.REPEAT_MODE] = next.repeatMode.name
        }
        return updated
    }
}
