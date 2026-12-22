package com.jmbroadband.smsgateway

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

class GatewayConfig private constructor(context: Context) {
    private val p = run {
        val masterKey = MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        val encrypted = EncryptedSharedPreferences.create(
            context, "gateway_config_secure", masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
        val legacy = context.getSharedPreferences("gateway_config", Context.MODE_PRIVATE)
        if (legacy.all.isNotEmpty()) {
            val edit = encrypted.edit()
            legacy.all.forEach { (key, value) ->
                when (value) {
                    is String -> edit.putString(key, value)
                    is Int -> edit.putInt(key, value)
                    is Boolean -> edit.putBoolean(key, value)
                    is Long -> edit.putLong(key, value)
                    is Float -> edit.putFloat(key, value)
                }
            }
            if (edit.commit()) legacy.edit().clear().commit()
        }
        encrypted
    }

    var baseUrl: String
        get() {
            val value = (p.getString("base_url", "") ?: "").trim().trimEnd('/')
            if (value.isBlank()) return ""
            return if (value.endsWith("/api/sms-gateway/v1")) value else "$value/api/sms-gateway/v1"
        }
        set(value) {
            val raw = value.trim().trimEnd('/')
            val host = when {
                raw.isBlank() -> ""
                raw.startsWith("https://", true) -> raw
                raw.startsWith("http://", true) -> "https://" + raw.removePrefix("http://")
                else -> "https://$raw"
            }
            val endpoint = if (host.isBlank() || host.endsWith("/api/sms-gateway/v1")) host else "$host/api/sms-gateway/v1"
            p.edit().putString("base_url", endpoint).apply()
        }

    var token: String
        get() = p.getString("token", "") ?: ""
        set(value) { p.edit().putString("token", value.trim()).apply() }

    var deviceId: String
        get() = p.getString("device_id", "") ?: ""
        set(value) { p.edit().putString("device_id", value.trim()).apply() }

    val installationId: String
        get() {
            val existing = p.getString("installation_id", "") ?: ""
            if (existing.isNotBlank()) return existing
            val generated = java.util.UUID.randomUUID().toString()
            p.edit().putString("installation_id", generated).commit()
            return p.getString("installation_id", generated) ?: generated
        }

    var deviceOwnerLabel: String
        get() = p.getString("device_owner_label", "Not assigned") ?: "Not assigned"
        set(value) { p.edit().putString("device_owner_label", value.take(120)).apply() }

    var subscriptionId: Int
        get() = p.getInt("subscription_id", -1)
        set(value) { p.edit().putInt("subscription_id", value).apply() }

    var darkTheme: Boolean
        get() = p.getBoolean("dark_theme", true)
        set(value) { p.edit().putBoolean("dark_theme", value).apply() }

    var autoUpdatesEnabled: Boolean
        get() = p.getBoolean("auto_updates_enabled", true)
        set(value) { p.edit().putBoolean("auto_updates_enabled", value).apply() }

    var heartbeatMinutes: Int
        get() = p.getInt("heartbeat_minutes", 10)
        set(value) { p.edit().putInt("heartbeat_minutes", value.coerceIn(1, 1440)).apply() }

    var lastHeartbeat: String
        get() = p.getString("last_heartbeat", "") ?: ""
        set(value) { p.edit().putString("last_heartbeat", value).apply() }

    var senderAllowlist: String
        get() = p.getString("sender_allowlist", DEFAULT_SENDERS) ?: DEFAULT_SENDERS
        set(value) { p.edit().putString("sender_allowlist", value).apply() }

    fun isSenderAllowed(sender: String): Boolean {
        val normalizedSender = normalizeSender(sender)
        if (normalizedSender.isBlank()) return false
        val configured = senderAllowlist.split(',', '\n', ';') +
            (p.getString("server_sender_allowlist", "") ?: "").split(',', '\n', ';')
        return configured.map(::normalizeSender)
            .filter(String::isNotBlank)
            .any { allowed -> normalizedSender == allowed || normalizedSender.startsWith(allowed) }
    }

    fun mergeServerSenders(senders: List<String>) {
        val normalized = senders.map(String::trim)
            .filter(String::isNotBlank)
            .distinctBy(::normalizeSender)
        p.edit().putString("server_sender_allowlist", normalized.joinToString(", ")).apply()
    }

    private fun normalizeSender(value: String): String =
        value.trim().lowercase().filter { it.isLetterOrDigit() || it == '+' }

    var lastSyncAttempt: Long
        get() = p.getLong("last_sync_attempt", 0L)
        set(value) { p.edit().putLong("last_sync_attempt", value).apply() }

    var lastSyncSuccessAt: Long
        get() = p.getLong("last_sync_success_at", 0L)
        set(value) { p.edit().putLong("last_sync_success_at", value).apply() }

    var lastError: String
        get() = p.getString("last_error", "") ?: ""
        set(value) { p.edit().putString("last_error", value.take(240)).apply() }

    companion object {
        const val DEFAULT_SENDERS = "bKash, NAGAD, ROCKET"

        @Volatile private var instance: GatewayConfig? = null

        fun get(context: Context): GatewayConfig {
            return instance ?: synchronized(this) {
                instance ?: GatewayConfig(context.applicationContext).also { instance = it }
            }
        }
    }
}
