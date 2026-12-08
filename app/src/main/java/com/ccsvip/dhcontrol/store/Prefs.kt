package com.ccsvip.dhcontrol.store

import android.content.Context
import com.ccsvip.dhcontrol.protocol.ConnectionConfig
import com.ccsvip.dhcontrol.protocol.Defaults
import org.json.JSONArray
import org.json.JSONObject

data class DeviceHistory(val code: String, val name: String, val lastUsedAt: String)
data class ServerHistory(val server: String, val port: String, val name: String, val lastUsedAt: String)
data class PresenceAlert(
    val enabled: Boolean = true,
    val onlineText: String = "{name}已上线",
    val offlineText: String = "{name}已离线，请及时检查",
)

class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("digital-human-controller", Context.MODE_PRIVATE)

    fun loadConfig(): ConnectionConfig {
        val raw = sp.getString(CONFIG, null) ?: return ConnectionConfig()
        return try {
            val json = JSONObject(raw)
            ConnectionConfig(
                server = json.optString("server", Defaults.SERVER).ifBlank { Defaults.SERVER },
                port = json.optString("port", Defaults.PORT).ifBlank { Defaults.PORT },
                deviceCode = json.optString("deviceCode", Defaults.DEVICE_CODE).ifBlank { Defaults.DEVICE_CODE },
            )
        } catch (_: Exception) {
            ConnectionConfig()
        }
    }

    fun saveConfig(config: ConnectionConfig) {
        sp.edit().putString(
            CONFIG,
            JSONObject()
                .put("server", config.server)
                .put("port", config.port)
                .put("deviceCode", config.deviceCode)
                .toString(),
        ).apply()
    }

    fun loadDevices(): List<DeviceHistory> = readArray(DEVICES).mapNotNull { item ->
        if (item !is JSONObject) return@mapNotNull null
        val code = item.optString("code").trim()
        if (code.isEmpty()) return@mapNotNull null
        DeviceHistory(code, item.optString("name"), item.optString("lastUsedAt"))
    }.take(DEVICE_LIMIT)

    fun saveDevices(list: List<DeviceHistory>) {
        writeArray(DEVICES, list.take(DEVICE_LIMIT).map {
            JSONObject().put("code", it.code).put("name", it.name).put("lastUsedAt", it.lastUsedAt)
        })
    }

    fun loadServers(): List<ServerHistory> = readArray(SERVERS).mapNotNull { item ->
        if (item !is JSONObject) return@mapNotNull null
        val server = item.optString("server").trim()
        if (server.isEmpty()) return@mapNotNull null
        ServerHistory(server, item.optString("port").trim(), item.optString("name"), item.optString("lastUsedAt"))
    }.take(10)

    fun saveServers(list: List<ServerHistory>) {
        writeArray(SERVERS, list.take(10).map {
            JSONObject().put("server", it.server).put("port", it.port).put("name", it.name).put("lastUsedAt", it.lastUsedAt)
        })
    }

    fun loadPresence(): PresenceAlert {
        val raw = sp.getString(PRESENCE, null) ?: return PresenceAlert()
        return try {
            val json = JSONObject(raw)
            val base = PresenceAlert()
            PresenceAlert(
                enabled = if (json.has("enabled")) json.optBoolean("enabled") else base.enabled,
                onlineText = json.optString("onlineText", base.onlineText),
                offlineText = json.optString("offlineText", base.offlineText),
            )
        } catch (_: Exception) {
            PresenceAlert()
        }
    }

    fun savePresence(value: PresenceAlert) {
        sp.edit().putString(
            PRESENCE,
            JSONObject()
                .put("enabled", value.enabled)
                .put("onlineText", value.onlineText)
                .put("offlineText", value.offlineText)
                .toString(),
        ).apply()
    }

    fun loadTexts(kind: String): List<String> = readArray("text.$kind").mapNotNull { item ->
        when (item) {
            is String -> item
            is JSONObject -> item.optString("text").ifBlank { null }
            else -> null
        }
    }.take(20)

    fun saveTexts(kind: String, list: List<String>) {
        writeArray("text.$kind", list.take(20).map { JSONObject().put("text", it) })
    }

    private fun readArray(key: String): List<Any> {
        val raw = sp.getString(key, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            List(array.length()) { array.get(it) }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun writeArray(key: String, items: List<JSONObject>) {
        val array = JSONArray()
        items.forEach { array.put(it) }
        sp.edit().putString(key, array.toString()).apply()
    }

    companion object {
        private const val CONFIG = "digital-human-controller.config.v1"
        private const val DEVICES = "digital-human-controller.device-history.v1"
        private const val SERVERS = "digital-human-controller.server-history.v1"
        private const val PRESENCE = "digital-human-controller.presence-alert.v1"
        private const val DEVICE_LIMIT = 20
    }
}

fun serverKey(server: String, port: String) = "${server.trim().trimEnd('/')}|${port.trim()}"
