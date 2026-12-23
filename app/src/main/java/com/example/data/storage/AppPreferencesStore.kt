package com.example.data.storage

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.BuildConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.tapLinkPrefs: DataStore<Preferences> by preferencesDataStore(name = "taplink_prefs")

data class AppPreferences(
  val apiBaseUrl: String,
  val overlayEnabled: Boolean,
  val alertSoundEnabled: Boolean,
  val alertVibrationEnabled: Boolean,
  val pendingFcmToken: String?,
  val lastEventId: Long,
  val logoutRevocationPending: Boolean,
  val lastAccountId: Long,
)

class AppPreferencesStore(private val context: Context) {

  val preferences: Flow<AppPreferences> = context.tapLinkPrefs.data.map { p ->
    AppPreferences(
      apiBaseUrl = p[KEY_API_BASE_URL] ?: BuildConfig.DEFAULT_COURIER_API_URL,
      overlayEnabled = p[KEY_OVERLAY_ENABLED] ?: false,
      alertSoundEnabled = p[KEY_ALERT_SOUND] ?: true,
      alertVibrationEnabled = p[KEY_ALERT_VIBRATION] ?: true,
      pendingFcmToken = p[KEY_PENDING_FCM_TOKEN],
      lastEventId = p[KEY_LAST_EVENT_ID] ?: 0L,
      logoutRevocationPending = p[KEY_LOGOUT_PENDING] ?: false,
      lastAccountId = p[KEY_LAST_ACCOUNT_ID] ?: 0L,
    )
  }

  suspend fun current(): AppPreferences = preferences.first()

  suspend fun setApiBaseUrl(baseUrl: String) {
    context.tapLinkPrefs.edit { it[KEY_API_BASE_URL] = baseUrl }
  }

  suspend fun setOverlayEnabled(enabled: Boolean) {
    context.tapLinkPrefs.edit { it[KEY_OVERLAY_ENABLED] = enabled }
  }

  suspend fun setAlertSoundEnabled(enabled: Boolean) {
    context.tapLinkPrefs.edit { it[KEY_ALERT_SOUND] = enabled }
  }

  suspend fun setAlertVibrationEnabled(enabled: Boolean) {
    context.tapLinkPrefs.edit { it[KEY_ALERT_VIBRATION] = enabled }
  }

  suspend fun setPendingFcmToken(token: String?) {
    context.tapLinkPrefs.edit {
      if (token.isNullOrBlank()) {
        it.remove(KEY_PENDING_FCM_TOKEN)
      } else {
        it[KEY_PENDING_FCM_TOKEN] = token.trim()
      }
    }
  }

  suspend fun setLastEventId(eventId: Long) {
    context.tapLinkPrefs.edit { it[KEY_LAST_EVENT_ID] = eventId }
  }

  suspend fun setLogoutRevocationPending(pending: Boolean) {
    context.tapLinkPrefs.edit { it[KEY_LOGOUT_PENDING] = pending }
  }

  suspend fun setLastAccountId(accountId: Long) {
    context.tapLinkPrefs.edit { it[KEY_LAST_ACCOUNT_ID] = accountId }
  }

  companion object {
    private val KEY_API_BASE_URL = stringPreferencesKey("api_base_url")
    private val KEY_OVERLAY_ENABLED = booleanPreferencesKey("overlay_enabled")
    private val KEY_ALERT_SOUND = booleanPreferencesKey("alert_sound_enabled")
    private val KEY_ALERT_VIBRATION = booleanPreferencesKey("alert_vibration_enabled")
    private val KEY_PENDING_FCM_TOKEN = stringPreferencesKey("pending_fcm_token")
    private val KEY_LAST_EVENT_ID = longPreferencesKey("last_event_id")
    private val KEY_LOGOUT_PENDING = booleanPreferencesKey("logout_revocation_pending")
    private val KEY_LAST_ACCOUNT_ID = longPreferencesKey("last_account_id")
  }
}
