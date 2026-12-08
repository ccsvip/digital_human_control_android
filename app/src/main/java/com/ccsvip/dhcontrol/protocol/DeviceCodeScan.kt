package com.ccsvip.dhcontrol.protocol

import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder

private val PRIMARY_KEYS = listOf("deviceCode", "device_code", "deviceNo", "device_no", "sn")
private val SECONDARY_KEYS = listOf("code", "id")
private const val DEVICE_QR_PREFIX = "lingzhi:device:"

/**
 * 从扫码原文取出设备号。兼容纯设备码、`lingzhi:device:` 前缀、JSON、URL 查询参数和 `key=value` 文本。
 */
fun parseDeviceCodeFromScan(raw: String): String? {
    val text = stripDeviceQrPrefix(raw.trim().trim('\uFEFF'))
    if (text.isEmpty()) return null
    extractFromJson(text)?.let { return it }
    extractFromUri(text)?.let { return it }
    extractFromPairs(text)?.let { return it }
    val firstLine = text.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() } ?: return null
    return asDeviceCode(firstLine)
}

private fun extractFromJson(text: String): String? {
    val trimmed = text.trim()
    if (!trimmed.startsWith("{") && !trimmed.startsWith("[")) return null
    val value = runCatching {
        if (trimmed.startsWith("{")) JSONObject(trimmed) else JSONArray(trimmed)
    }.getOrNull() ?: return null
    return findCodeInJson(value, primary = true) ?: findCodeInJson(value, primary = false)
}

private fun findCodeInJson(value: Any?, primary: Boolean): String? {
    when (value) {
        is JSONObject -> {
            val keys = if (primary) PRIMARY_KEYS else SECONDARY_KEYS
            for (key in keys) {
                val raw = value.opt(key) ?: continue
                val text = raw.toString().trim()
                asDeviceCode(text, minLength = if (primary) 4 else 8)?.let { return it }
            }
            val names = value.keys()
            while (names.hasNext()) {
                findCodeInJson(value.opt(names.next()), primary)?.let { return it }
            }
        }
        is JSONArray -> {
            for (index in 0 until value.length()) {
                findCodeInJson(value.opt(index), primary)?.let { return it }
            }
        }
        is String -> {
            val trimmed = value.trim()
            if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
                return extractFromJson(trimmed)
            }
        }
    }
    return null
}

private fun extractFromUri(text: String): String? {
    if (!text.contains("://") && !text.contains("?") && !text.contains("#")) return null
    val uri = runCatching { Uri.parse(text) }.getOrNull() ?: return null
    readQuery(uri.query)?.let { return it }
    val fragment = uri.encodedFragment ?: uri.fragment.orEmpty()
    if (fragment.isNotEmpty()) {
        val query = when {
            fragment.contains("?") -> fragment.substringAfter("?")
            fragment.contains("=") -> fragment
            else -> null
        }
        readQuery(query)?.let { return it }
        fragment.substringAfterLast('/').trim().let { asDeviceCode(it, minLength = 8) }?.let { return it }
    }
    uri.lastPathSegment?.trim()?.let { asDeviceCode(it, minLength = 8) }?.let { return it }
    return null
}

private fun readQuery(query: String?): String? {
    if (query.isNullOrBlank()) return null
    val pairs = query.split('&').mapNotNull { part ->
        val index = part.indexOf('=')
        if (index <= 0) return@mapNotNull null
        val key = decode(part.substring(0, index))
        val value = decode(part.substring(index + 1))
        key to value
    }
    for (key in PRIMARY_KEYS) {
        pairs.firstOrNull { it.first.equals(key, ignoreCase = true) }
            ?.second
            ?.let { asDeviceCode(it) }
            ?.let { return it }
    }
    for (key in SECONDARY_KEYS) {
        pairs.firstOrNull { it.first.equals(key, ignoreCase = true) }
            ?.second
            ?.let { asDeviceCode(it, minLength = 8) }
            ?.let { return it }
    }
    return null
}

private fun extractFromPairs(text: String): String? {
    val pairs = text.lineSequence().mapNotNull { line ->
        val trimmed = line.trim()
        val index = trimmed.indexOfFirst { it == '=' || it == ':' }
        if (index <= 0) return@mapNotNull null
        trimmed.substring(0, index).trim() to trimmed.substring(index + 1).trim().trim('"', '\'')
    }.toList()
    if (pairs.isEmpty()) return null
    for (key in PRIMARY_KEYS) {
        pairs.firstOrNull { it.first.equals(key, ignoreCase = true) }
            ?.second
            ?.let { asDeviceCode(it) }
            ?.let { return it }
    }
    for (key in SECONDARY_KEYS) {
        pairs.firstOrNull { it.first.equals(key, ignoreCase = true) }
            ?.second
            ?.let { asDeviceCode(it, minLength = 8) }
            ?.let { return it }
    }
    return null
}

private fun stripDeviceQrPrefix(value: String): String {
    var text = value.trim()
    while (text.startsWith(DEVICE_QR_PREFIX, ignoreCase = true)) {
        text = text.substring(DEVICE_QR_PREFIX.length).trim()
    }
    return text
}

private fun asDeviceCode(value: String, minLength: Int = 4): String? {
    val code = stripDeviceQrPrefix(value)
    if (code.length !in minLength..256) return null
    if (code.any { it.isWhitespace() || it.isISOControl() }) return null
    if (code.contains("://")) return null
    if (code.startsWith(DEVICE_QR_PREFIX, ignoreCase = true)) return null
    return code
}

private fun decode(value: String): String = runCatching {
    URLDecoder.decode(value.replace("+", "%2B"), Charsets.UTF_8.name())
}.getOrDefault(value).trim()
