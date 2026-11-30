package com.example.data.session

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.kiranaDataStore: DataStore<Preferences> by preferencesDataStore(name = "kiranahub_session")

data class SessionState(
    val activeUserId: String? = null,
    val activeTenantId: String? = null,
    val isOfflineMode: Boolean = false,
    val darkTheme: Boolean = false,
    /** Set when the platform admin (app owner) is signed in. Mutually exclusive with a store session. */
    val adminUserId: String? = null,
    /** False until DataStore has emitted once, so the UI can avoid flashing the login screen. */
    val isLoaded: Boolean = false
)

class SessionPreferences(private val context: Context) {
    private object Keys {
        val ACTIVE_USER_ID = stringPreferencesKey("active_user_id")
        val ACTIVE_TENANT_ID = stringPreferencesKey("active_tenant_id")
        val IS_OFFLINE_MODE = booleanPreferencesKey("is_offline_mode")
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val ADMIN_USER_ID = stringPreferencesKey("admin_user_id")
    }

    val sessionState: Flow<SessionState> = context.kiranaDataStore.data.map { prefs ->
        SessionState(
            activeUserId = prefs[Keys.ACTIVE_USER_ID],
            activeTenantId = prefs[Keys.ACTIVE_TENANT_ID],
            isOfflineMode = prefs[Keys.IS_OFFLINE_MODE] ?: false,
            darkTheme = prefs[Keys.DARK_THEME] ?: false,
            adminUserId = prefs[Keys.ADMIN_USER_ID],
            isLoaded = true
        )
    }

    suspend fun setActiveSession(userId: String, tenantId: String) {
        context.kiranaDataStore.edit { prefs ->
            prefs.remove(Keys.ADMIN_USER_ID)
            prefs[Keys.ACTIVE_USER_ID] = userId
            prefs[Keys.ACTIVE_TENANT_ID] = tenantId
        }
    }

    suspend fun setAdminSession(userId: String) {
        context.kiranaDataStore.edit { prefs ->
            prefs.remove(Keys.ACTIVE_USER_ID)
            prefs.remove(Keys.ACTIVE_TENANT_ID)
            prefs[Keys.ADMIN_USER_ID] = userId
        }
    }

    suspend fun switchTenant(tenantId: String) {
        context.kiranaDataStore.edit { prefs ->
            prefs[Keys.ACTIVE_TENANT_ID] = tenantId
        }
    }

    suspend fun setOfflineMode(offline: Boolean) {
        context.kiranaDataStore.edit { prefs ->
            prefs[Keys.IS_OFFLINE_MODE] = offline
        }
    }

    suspend fun setDarkTheme(dark: Boolean) {
        context.kiranaDataStore.edit { prefs ->
            prefs[Keys.DARK_THEME] = dark
        }
    }

    suspend fun clearSession() {
        context.kiranaDataStore.edit { prefs ->
            prefs.remove(Keys.ACTIVE_USER_ID)
            prefs.remove(Keys.ACTIVE_TENANT_ID)
            prefs.remove(Keys.ADMIN_USER_ID)
        }
    }
}
