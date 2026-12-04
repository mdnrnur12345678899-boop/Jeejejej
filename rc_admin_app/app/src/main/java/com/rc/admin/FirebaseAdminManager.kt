package com.rc.admin

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

object AdminFirebaseConfig {
    const val API_KEY = "AIzaSyAQUP1fcmW-xWMWh72Bmed6dIxlL3QyLwg"
    const val RTDB_URL = "https://rctoolsv1-default-rtdb.firebaseio.com"

    const val ADMIN_EMAIL = "rciasinhub@gmail.com"
    const val ADMIN_PASS = "mdnur1234@Aa"

    const val DEFAULT_BASE_URL = "https://sidbuyermukter-rc-iasin.4h4.zero-bot.org/api/v1"
    const val DEFAULT_TELEGRAM_URL = "https://t.me/rciasin"
    const val DEFAULT_OFF_NOTICE = "অ্যাপটি সাময়িকভাবে বন্ধ আছে। সকল নতুন আপডেট ও নোটিশ পেতে আমাদের টেলিগ্রাম চ্যানেলে যোগ দিন: @rciasin"
}

data class AppControlStatus(
    val isEnabled: Boolean = true,
    val noticeMessage: String = AdminFirebaseConfig.DEFAULT_OFF_NOTICE,
    val telegramUrl: String = AdminFirebaseConfig.DEFAULT_TELEGRAM_URL
)

data class BaseUrlItem(
    val id: String = UUID.randomUUID().toString().take(8),
    val name: String = "Primary Server",
    val url: String = AdminFirebaseConfig.DEFAULT_BASE_URL,
    val isEnabled: Boolean = true
)

object FirebaseAdminManager {

    private const val TAG = "FirebaseAdminManager"
    private const val PREF_ADMIN = "RcAdminLocalCache"
    private const val KEY_APP_ENABLED = "admin_app_enabled"
    private const val KEY_NOTICE_MSG = "admin_notice_msg"
    private const val KEY_TG_URL = "admin_tg_url"
    private const val KEY_BASE_URLS = "admin_base_urls_json"
    private const val KEY_ID_TOKEN = "admin_cached_id_token"
    private const val KEY_TOKEN_EXPIRY = "admin_cached_token_expiry"

    @Volatile
    private var cachedIdToken: String? = null
    @Volatile
    private var tokenExpiryTimeMs: Long = 0L

    suspend fun getOrFetchAdminToken(context: Context): String? = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (!cachedIdToken.isNullOrEmpty() && now < tokenExpiryTimeMs - 60_000L) {
            return@withContext cachedIdToken
        }

        val sp = context.getSharedPreferences(PREF_ADMIN, Context.MODE_PRIVATE)
        val savedToken = sp.getString(KEY_ID_TOKEN, null)
        val savedExpiry = sp.getLong(KEY_TOKEN_EXPIRY, 0L)
        if (!savedToken.isNullOrEmpty() && now < savedExpiry - 60_000L) {
            cachedIdToken = savedToken
            tokenExpiryTimeMs = savedExpiry
            return@withContext savedToken
        }

        try {
            val endpoint = "https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=${AdminFirebaseConfig.API_KEY}"
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10_000
                readTimeout = 10_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }

            val requestJson = JSONObject().apply {
                put("email", AdminFirebaseConfig.ADMIN_EMAIL)
                put("password", AdminFirebaseConfig.ADMIN_PASS)
                put("returnSecureToken", true)
            }

            OutputStreamWriter(conn.outputStream).use { os ->
                os.write(requestJson.toString())
                os.flush()
            }

            val responseCode = conn.responseCode
            val stream = if (responseCode in 200..299) conn.inputStream else conn.errorStream
            val responseText = BufferedReader(InputStreamReader(stream)).use { it.readText() }

            if (responseCode in 200..299) {
                val json = JSONObject(responseText)
                val token = json.optString("idToken")
                val expiresInSec = json.optLong("expiresIn", 3600L)
                val expiryTime = now + (expiresInSec * 1000L)

                cachedIdToken = token
                tokenExpiryTimeMs = expiryTime

                sp.edit()
                    .putString(KEY_ID_TOKEN, token)
                    .putLong(KEY_TOKEN_EXPIRY, expiryTime)
                    .apply()

                return@withContext token
            } else {
                Log.e(TAG, "Auth failed ($responseCode): $responseText")
                null
            }
        } catch (e: Exception) {
            Log.e(TAG, "Auth exception: ${e.message}")
            null
        }
    }

    suspend fun fetchAppControlStatus(context: Context): AppControlStatus = withContext(Dispatchers.IO) {
        val sp = context.getSharedPreferences(PREF_ADMIN, Context.MODE_PRIVATE)
        val localDefault = AppControlStatus(
            isEnabled = sp.getBoolean(KEY_APP_ENABLED, true),
            noticeMessage = sp.getString(KEY_NOTICE_MSG, AdminFirebaseConfig.DEFAULT_OFF_NOTICE) ?: AdminFirebaseConfig.DEFAULT_OFF_NOTICE,
            telegramUrl = sp.getString(KEY_TG_URL, AdminFirebaseConfig.DEFAULT_TELEGRAM_URL) ?: AdminFirebaseConfig.DEFAULT_TELEGRAM_URL
        )

        val token = getOrFetchAdminToken(context)
        val queryAuth = if (!token.isNullOrEmpty()) "?auth=$token" else ""
        val urlStr = "${AdminFirebaseConfig.RTDB_URL}/app_control.json$queryAuth"

        try {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                useCaches = false
                setRequestProperty("Cache-Control", "no-cache")
                connectTimeout = 8_000
                readTimeout = 8_000
            }

            if (conn.responseCode in 200..299) {
                val body = BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
                if (body != "null" && body.isNotBlank()) {
                    val json = JSONObject(body)
                    val isEnabled = json.optBoolean("isEnabled", true)
                    val notice = json.optString("noticeMessage", AdminFirebaseConfig.DEFAULT_OFF_NOTICE)
                    val tg = json.optString("telegramUrl", AdminFirebaseConfig.DEFAULT_TELEGRAM_URL)

                    sp.edit()
                        .putBoolean(KEY_APP_ENABLED, isEnabled)
                        .putString(KEY_NOTICE_MSG, notice)
                        .putString(KEY_TG_URL, tg)
                        .apply()

                    return@withContext AppControlStatus(isEnabled, notice, tg)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "fetchAppControlStatus error: ${e.message}")
        }
        localDefault
    }

    suspend fun saveAppControlStatus(
        context: Context,
        isEnabled: Boolean,
        noticeMessage: String,
        telegramUrl: String
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val sp = context.getSharedPreferences(PREF_ADMIN, Context.MODE_PRIVATE)
        sp.edit()
            .putBoolean(KEY_APP_ENABLED, isEnabled)
            .putString(KEY_NOTICE_MSG, noticeMessage)
            .putString(KEY_TG_URL, telegramUrl)
            .apply()

        suspend fun putOnce(forceRefreshToken: Boolean): Pair<Int, String> {
            if (forceRefreshToken) {
                cachedIdToken = null
                tokenExpiryTimeMs = 0L
                sp.edit().remove(KEY_ID_TOKEN).remove(KEY_TOKEN_EXPIRY).apply()
            }
            val token = getOrFetchAdminToken(context)
            if (token.isNullOrEmpty()) {
                return -1 to "Admin Auth লগইন ব্যর্থ হয়েছে"
            }
            val urlStr = "${AdminFirebaseConfig.RTDB_URL}/app_control.json?auth=$token"
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "PUT"
                useCaches = false
                connectTimeout = 10_000
                readTimeout = 10_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }

            val payload = JSONObject().apply {
                put("isEnabled", isEnabled)
                put("noticeMessage", noticeMessage)
                put("telegramUrl", telegramUrl)
                put("updatedAt", System.currentTimeMillis())
            }

            OutputStreamWriter(conn.outputStream).use { os ->
                os.write(payload.toString())
                os.flush()
            }

            val code = conn.responseCode
            val err = if (code in 200..299) "" else {
                conn.errorStream?.let { BufferedReader(InputStreamReader(it)).use { r -> r.readText() } } ?: "HTTP $code"
            }
            return code to err
        }

        try {
            var (code, err) = putOnce(forceRefreshToken = false)
            if (code == 401) {
                val retry = putOnce(forceRefreshToken = true)
                code = retry.first
                err = retry.second
            }
            if (code in 200..299) {
                return@withContext true to "Firebase RTDB-এ সফলভাবে সেভ হয়েছে!"
            } else {
                return@withContext false to "Firebase Error ($code): $err"
            }
        } catch (e: Exception) {
            return@withContext false to "Network Error: ${e.message}"
        }
    }

    suspend fun fetchBaseUrls(context: Context): List<BaseUrlItem> = withContext(Dispatchers.IO) {
        val sp = context.getSharedPreferences(PREF_ADMIN, Context.MODE_PRIVATE)
        val defaultList = listOf(
            BaseUrlItem(
                id = "default_1",
                name = "Primary Host",
                url = AdminFirebaseConfig.DEFAULT_BASE_URL,
                isEnabled = true
            )
        )

        val cachedJson = sp.getString(KEY_BASE_URLS, null)
        val fallbackList = if (!cachedJson.isNullOrEmpty()) parseBaseUrlsJson(cachedJson) else defaultList

        val token = getOrFetchAdminToken(context)
        val queryAuth = if (!token.isNullOrEmpty()) "?auth=$token" else ""
        val urlStr = "${AdminFirebaseConfig.RTDB_URL}/base_urls.json$queryAuth"

        try {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8_000
                readTimeout = 8_000
            }

            if (conn.responseCode in 200..299) {
                val body = BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
                if (body != "null" && body.isNotBlank()) {
                    val remoteList = parseBaseUrlsJson(body)
                    if (remoteList.isNotEmpty()) {
                        sp.edit().putString(KEY_BASE_URLS, body).apply()
                        return@withContext remoteList
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "fetchBaseUrls error: ${e.message}")
        }
        fallbackList
    }

    suspend fun saveBaseUrls(context: Context, items: List<BaseUrlItem>): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val jsonArray = JSONArray()
        items.forEach { item ->
            jsonArray.put(JSONObject().apply {
                put("id", item.id)
                put("name", item.name)
                put("url", item.url)
                put("isEnabled", item.isEnabled)
            })
        }
        val jsonStr = jsonArray.toString()

        val sp = context.getSharedPreferences(PREF_ADMIN, Context.MODE_PRIVATE)
        sp.edit().putString(KEY_BASE_URLS, jsonStr).apply()

        val token = getOrFetchAdminToken(context)
        val queryAuth = if (!token.isNullOrEmpty()) "?auth=$token" else ""
        val urlStr = "${AdminFirebaseConfig.RTDB_URL}/base_urls.json$queryAuth"

        try {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "PUT"
                connectTimeout = 10_000
                readTimeout = 10_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }

            OutputStreamWriter(conn.outputStream).use { os ->
                os.write(jsonStr)
                os.flush()
            }

            val code = conn.responseCode
            if (code in 200..299) {
                return@withContext true to "Base URLs সেভ হয়েছে!"
            } else {
                val err = conn.errorStream?.let { BufferedReader(InputStreamReader(it)).use { r -> r.readText() } } ?: "HTTP $code"
                return@withContext false to "Firebase Error ($code): $err"
            }
        } catch (e: Exception) {
            return@withContext false to "Network Error: ${e.message}"
        }
    }

    private fun parseBaseUrlsJson(jsonStr: String): List<BaseUrlItem> {
        val list = mutableListOf<BaseUrlItem>()
        try {
            if (jsonStr.trim().startsWith("[")) {
                val array = JSONArray(jsonStr)
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val id = obj.optString("id", UUID.randomUUID().toString().take(8))
                    val name = obj.optString("name", "Server ${i + 1}")
                    val url = obj.optString("url", "")
                    val isEnabled = obj.optBoolean("isEnabled", true)
                    if (url.isNotBlank()) {
                        list.add(BaseUrlItem(id, name, url.trim(), isEnabled))
                    }
                }
            } else if (jsonStr.trim().startsWith("{")) {
                val root = JSONObject(jsonStr)
                val keys = root.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val obj = root.optJSONObject(k)
                    if (obj != null) {
                        val id = obj.optString("id", k)
                        val name = obj.optString("name", "Server")
                        val url = obj.optString("url", "")
                        val isEnabled = obj.optBoolean("isEnabled", true)
                        if (url.isNotBlank()) {
                            list.add(BaseUrlItem(id, name, url.trim(), isEnabled))
                        }
                    }
                }
            }
        } catch (_: Exception) {}
        return list
    }
}
