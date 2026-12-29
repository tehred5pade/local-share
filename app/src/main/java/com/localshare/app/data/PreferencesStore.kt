package com.localshare.app.data

import android.content.Context
import android.os.Build
import com.localshare.app.network.NetworkUtils
import java.util.UUID

class PreferencesStore(context: Context) {
    private val prefs = context.getSharedPreferences("local_share_prefs", Context.MODE_PRIVATE)
    private val isTv = NetworkUtils.isTelevision(context)

    fun getDeviceId(): String {
        val existing = prefs.getString(KEY_DEVICE_ID, null)
        if (!existing.isNullOrBlank()) return existing
        val created = UUID.randomUUID().toString()
        prefs.edit().putString(KEY_DEVICE_ID, created).apply()
        return created
    }

    fun getDeviceName(): String {
        val existing = prefs.getString(KEY_DEVICE_NAME, null)
        if (!existing.isNullOrBlank()) return existing
        val model = Build.MODEL?.trim().orEmpty().ifBlank { "Android Device" }
        val defaultName = if (isTv) {
            if (model.contains("TV", ignoreCase = true) || model.contains("Chromecast", ignoreCase = true)) {
                model
            } else {
                "Google TV ($model)"
            }
        } else {
            model
        }
        return defaultName
    }

    fun setDeviceName(name: String) {
        val cleaned = name.trim().take(40)
        if (cleaned.isNotEmpty()) {
            prefs.edit().putString(KEY_DEVICE_NAME, cleaned).apply()
        }
    }

    fun getAutoAcceptInReceiveMode(): Boolean {
        return prefs.getBoolean(KEY_AUTO_ACCEPT_RECEIVE, false)
    }

    fun setAutoAcceptInReceiveMode(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_ACCEPT_RECEIVE, enabled).apply()
    }

    fun getAutoCheckUpdates(): Boolean {
        return prefs.getBoolean(KEY_AUTO_CHECK_UPDATES, true)
    }

    fun setAutoCheckUpdates(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_CHECK_UPDATES, enabled).apply()
    }

    companion object {
        private const val KEY_DEVICE_ID = "device_id"
        private const val KEY_DEVICE_NAME = "device_name"
        private const val KEY_AUTO_ACCEPT_RECEIVE = "auto_accept_receive"
        private const val KEY_AUTO_CHECK_UPDATES = "auto_check_updates"
    }
}
