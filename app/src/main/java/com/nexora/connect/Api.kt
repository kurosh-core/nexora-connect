package com.nexora.connect

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class LicenseStatus(
    val state: String,
    val label: String,
    val activatedAt: Long?,
    val expiresAt: Long?,
    val totalBytes: Long?,
    val usedBytes: Long,
    val devices: Int,
    val maxDevices: Int,
    val offsetMs: Long,
    val fetchedAt: Long
)

sealed class ApiResult {
    data class Ok(val status: LicenseStatus) : ApiResult()
    data class Err(val code: String) : ApiResult()
}

object SecureStore {
    private const val ALIAS = "nexora_aes_key"

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore")
        ks.load(null)
        val existing = ks.getKey(ALIAS, null)
        if (existing is SecretKey) return existing
        val kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        kg.init(
            KeyGenParameterSpec.Builder(
                ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return kg.generateKey()
    }

    fun save(ctx: Context, name: String, value: String) {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key())
        val iv = c.iv
        val enc = c.doFinal(value.toByteArray(Charsets.UTF_8))
        Prefs.putString(ctx, "sec_" + name, Base64.encodeToString(iv + enc, Base64.NO_WRAP))
    }

    fun load(ctx: Context, name: String): String? {
        val s = Prefs.getString(ctx, "sec_" + name, "")
        if (s.isEmpty()) return null
        return try {
            val raw = Base64.decode(s, Base64.NO_WRAP)
            val iv = raw.copyOfRange(0, 12)
            val data = raw.copyOfRange(12, raw.size)
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
            String(c.doFinal(data), Charsets.UTF_8)
        } catch (e: Exception) {
            null
        }
    }

    fun clear(ctx: Context, name: String) {
        Prefs.putString(ctx, "sec_" + name, "")
    }
}

object Api {
    const val DEFAULT_BASE = ""

    fun base(ctx: Context): String =
        Prefs.getString(ctx, "api_base", DEFAULT_BASE).trim().trimEnd('/')

    fun deviceId(ctx: Context): String {
        var id = Prefs.getString(ctx, "device_id", "")
        if (id.isEmpty()) {
            id = java.util.UUID.randomUUID().toString()
            Prefs.putString(ctx, "device_id", id)
        }
        return id
    }

    private fun baseError(b: String): String? = when {
        b.isEmpty() -> "not_configured"
        !b.startsWith("https://") -> "insecure_url"
        else -> null
    }

    private fun call(method: String, url: String, token: String?, body: JSONObject?): Pair<Int, JSONObject?> {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = method
            conn.connectTimeout = 10000
            conn.readTimeout = 15000
            conn.setRequestProperty("Accept", "application/json")
            if (token != null) conn.setRequestProperty("Authorization", "Bearer " + token)
            if (body != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")
                conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            val json = try { JSONObject(text) } catch (e: Exception) { null }
            return Pair(code, json)
        } finally {
            conn.disconnect()
        }
    }

    private fun errorCode(http: Int, json: JSONObject?): String {
        val e = if (json != null && !json.isNull("error")) json.getString("error") else ""
        if (e.isNotEmpty()) return e
        return when (http) {
            401 -> "unauthorized"
            429 -> "rate_limited"
            else -> "other"
        }
    }

    private fun parseStatus(j: JSONObject, localMs: Long): LicenseStatus {
        fun optL(k: String): Long? = if (j.isNull(k)) null else j.getLong(k)
        val dev = j.optJSONObject("devices")
        val now = optL("now") ?: (localMs / 1000)
        return LicenseStatus(
            state = if (j.isNull("state")) "active" else j.getString("state"),
            label = if (j.isNull("label")) "" else j.getString("label"),
            activatedAt = optL("activated_at"),
            expiresAt = optL("expires_at"),
            totalBytes = optL("total_bytes"),
            usedBytes = j.optLong("used_bytes", 0L),
            devices = dev?.optInt("count", 0) ?: 0,
            maxDevices = dev?.optInt("max", 5) ?: 5,
            offsetMs = now * 1000 - localMs,
            fetchedAt = localMs
        )
    }

    private fun saveStatus(ctx: Context, j: JSONObject, localMs: Long) {
        Prefs.putString(ctx, "last_status", j.toString())
        Prefs.putString(ctx, "last_status_at", localMs.toString())
    }

    fun cachedStatus(ctx: Context): LicenseStatus? {
        val s = Prefs.getString(ctx, "last_status", "")
        if (s.isEmpty()) return null
        return try {
            val at = Prefs.getString(ctx, "last_status_at", "0").toLong()
            parseStatus(JSONObject(s), at)
        } catch (e: Exception) {
            null
        }
    }

    private fun clearLocal(ctx: Context) {
        SecureStore.clear(ctx, "token")
        Prefs.putString(ctx, "last_status", "")
        Prefs.putString(ctx, "last_status_at", "")
    }

    suspend fun activate(ctx: Context, code: String): ApiResult = withContext(Dispatchers.IO) {
        val b = base(ctx)
        val be = baseError(b)
        if (be != null) return@withContext ApiResult.Err(be)
        try {
            val body = JSONObject()
                .put("code", code)
                .put("device_id", deviceId(ctx))
                .put("name", Build.MANUFACTURER + " " + Build.MODEL)
            val (http, json) = call("POST", b + "/v1/activate", null, body)
            if (http == 200 && json != null) {
                val token = json.getString("token")
                SecureStore.save(ctx, "token", token)
                val now = System.currentTimeMillis()
                val sj = json.getJSONObject("status")
                saveStatus(ctx, sj, now)
                ApiResult.Ok(parseStatus(sj, now))
            } else {
                ApiResult.Err(errorCode(http, json))
            }
        } catch (e: java.io.IOException) {
            ApiResult.Err("network")
        } catch (e: Exception) {
            ApiResult.Err("other")
        }
    }

    suspend fun fetchStatus(ctx: Context): ApiResult = withContext(Dispatchers.IO) {
        val token = SecureStore.load(ctx, "token") ?: return@withContext ApiResult.Err("no_token")
        val b = base(ctx)
        val be = baseError(b)
        if (be != null) return@withContext ApiResult.Err(be)
        try {
            val (http, json) = call("GET", b + "/v1/status", token, null)
            if (http == 200 && json != null) {
                val now = System.currentTimeMillis()
                saveStatus(ctx, json, now)
                ApiResult.Ok(parseStatus(json, now))
            } else if (http == 401) {
                clearLocal(ctx)
                ApiResult.Err("unauthorized")
            } else {
                ApiResult.Err(errorCode(http, json))
            }
        } catch (e: java.io.IOException) {
            ApiResult.Err("network")
        } catch (e: Exception) {
            ApiResult.Err("other")
        }
    }

    suspend fun release(ctx: Context): Boolean = withContext(Dispatchers.IO) {
        val token = SecureStore.load(ctx, "token")
        if (token == null) {
            clearLocal(ctx)
            return@withContext true
        }
        val b = base(ctx)
        if (baseError(b) != null) return@withContext false
        try {
            val (http, _) = call("POST", b + "/v1/release", token, JSONObject())
            if (http == 200 || http == 401) {
                clearLocal(ctx)
                true
            } else {
                false
            }
        } catch (e: Exception) {
            false
        }
    }
}
