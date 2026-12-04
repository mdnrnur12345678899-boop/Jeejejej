package com.example.data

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

data class AppControlStatus(
    val isEnabled: Boolean = true,
    val noticeMessage: String = FirebaseConfig.DEFAULT_OFF_NOTICE,
    val telegramUrl: String = FirebaseConfig.DEFAULT_TELEGRAM_URL
)

data class BaseUrlItem(
    val id: String = UUID.randomUUID().toString().take(8),
    val name: String = "Primary Server",
    val url: String = Z.RC_BASE_URL,
    val isEnabled: Boolean = true
)

object FirebaseManager {

    private const val TAG = "FirebaseManager"
    private const val PREF_FIREBASE = "RcFirebaseLocalCache"
    private const val KEY_APP_ENABLED = "firebase_app_enabled"
    private const val KEY_NOTICE_MSG = "firebase_notice_msg"
    private const val KEY_TG_URL = "firebase_tg_url"
    private const val KEY_BASE_URLS = "firebase_base_urls_json"

    fun getCachedAppControlStatus(context: Context): AppControlStatus {
        val sp = context.getSharedPreferences(PREF_FIREBASE, Context.MODE_PRIVATE)
        return AppControlStatus(
            isEnabled = sp.getBoolean(KEY_APP_ENABLED, true),
            noticeMessage = sp.getString(KEY_NOTICE_MSG, FirebaseConfig.DEFAULT_OFF_NOTICE) ?: FirebaseConfig.DEFAULT_OFF_NOTICE,
            telegramUrl = sp.getString(KEY_TG_URL, FirebaseConfig.DEFAULT_TELEGRAM_URL) ?: FirebaseConfig.DEFAULT_TELEGRAM_URL
        )
    }

    /**
     * Fetches current app status (ON/OFF, notice message, telegram channel URL) in read-only mode.
     */
    suspend fun fetchAppControlStatus(context: Context): AppControlStatus = withContext(Dispatchers.IO) {
        val sp = context.getSharedPreferences(PREF_FIREBASE, Context.MODE_PRIVATE)
        val localDefault = getCachedAppControlStatus(context)

        val urlStr = "${FirebaseConfig.RTDB_URL}/app_control.json"
        try {
            val url = URL(urlStr)
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                useCaches = false
                setRequestProperty("Cache-Control", "no-cache")
                connectTimeout = 8_000
                readTimeout = 8_000
            }

            val code = conn.responseCode
            if (code in 200..299) {
                val body = BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
                if (body != "null" && body.isNotBlank()) {
                    val json = JSONObject(body)
                    val isEnabled = json.optBoolean("isEnabled", true)
                    val notice = json.optString("noticeMessage", FirebaseConfig.DEFAULT_OFF_NOTICE)
                    val tg = json.optString("telegramUrl", FirebaseConfig.DEFAULT_TELEGRAM_URL)

                    sp.edit()
                        .putBoolean(KEY_APP_ENABLED, isEnabled)
                        .putString(KEY_NOTICE_MSG, notice)
                        .putString(KEY_TG_URL, tg)
                        .apply()

                    return@withContext AppControlStatus(isEnabled, notice, tg)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error fetching app control status: ${e.message}")
        }
        localDefault
    }

    /**
     * Fetches list of active Base URLs from Firebase RTDB in read-only mode.
     */
    suspend fun fetchBaseUrls(context: Context): List<BaseUrlItem> = withContext(Dispatchers.IO) {
        val sp = context.getSharedPreferences(PREF_FIREBASE, Context.MODE_PRIVATE)
        val defaultList = listOf(
            BaseUrlItem(
                id = "default_1",
                name = "Primary Host",
                url = Z.RC_BASE_URL,
                isEnabled = true
            )
        )

        val cachedJson = sp.getString(KEY_BASE_URLS, null)
        val fallbackList = if (!cachedJson.isNullOrEmpty()) {
            parseBaseUrlsJson(cachedJson)
        } else {
            defaultList
        }

        val urlStr = "${FirebaseConfig.RTDB_URL}/base_urls.json"
        try {
            val url = URL(urlStr)
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                useCaches = false
                setRequestProperty("Cache-Control", "no-cache")
                connectTimeout = 8_000
                readTimeout = 8_000
            }

            val code = conn.responseCode
            if (code in 200..299) {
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
            Log.w(TAG, "Error fetching base URLs from Firebase: ${e.message}")
        }
        fallbackList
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
        } catch (e: Exception) {
            Log.e(TAG, "Error parsing base URLs JSON: ${e.message}")
        }
        return list
    }

    /**
     * Checks if a specific photo key has been marked used in Firebase RTDB or locally.
     */
    suspend fun isPhotoClaimed(context: Context, photoKey: String): Boolean = withContext(Dispatchers.IO) {
        val sp = context.getSharedPreferences(PREF_FIREBASE, Context.MODE_PRIVATE)
        val localUsed = sp.getStringSet("used_photo_keys", emptySet()) ?: emptySet()
        if (localUsed.contains(photoKey)) return@withContext true

        val urlStr = "${FirebaseConfig.RTDB_URL}/used_photos/$photoKey.json"
        try {
            val url = URL(urlStr)
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5_000
                readTimeout = 5_000
            }
            if (conn.responseCode in 200..299) {
                val body = BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
                return@withContext body != "null" && body.isNotBlank()
            }
        } catch (_: Exception) {}
        false
    }

    /**
     * Marks a photo key as claimed/used globally and locally so it's never re-served.
     */
    suspend fun markPhotoClaimed(context: Context, photoKey: String) = withContext(Dispatchers.IO) {
        val sp = context.getSharedPreferences(PREF_FIREBASE, Context.MODE_PRIVATE)
        val currentSet = HashSet(sp.getStringSet("used_photo_keys", emptySet()) ?: emptySet())
        currentSet.add(photoKey)
        sp.edit().putStringSet("used_photo_keys", currentSet).apply()

        val urlStr = "${FirebaseConfig.RTDB_URL}/used_photos/$photoKey.json"
        try {
            val url = URL(urlStr)
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "PUT"
                connectTimeout = 5_000
                readTimeout = 5_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
            OutputStreamWriter(conn.outputStream).use { os ->
                os.write(JSONObject().apply {
                    put("usedAt", System.currentTimeMillis())
                    put("deviceHash", photoKey.hashCode())
                }.toString())
                os.flush()
            }
            conn.responseCode
        } catch (_: Exception) {}
    }
}
