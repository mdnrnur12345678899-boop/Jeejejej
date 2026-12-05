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

    enum class PhotoClaimStatus {
        CLAIMED,
        ALREADY_CLAIMED,
        ERROR_LOCAL_ONLY
    }

    /**
     * Fetches ALL claimed photo keys from Firebase RTDB (?shallow=true) in a SINGLE request
     * and returns indices grouped by category prefix ("male", "female", "nature").
     */
    suspend fun syncAllClaimedPhotoKeys(context: Context): Map<String, Set<Int>> = withContext(Dispatchers.IO) {
        val sp = context.getSharedPreferences(PREF_FIREBASE, Context.MODE_PRIVATE)
        val mergedKeys = HashSet(sp.getStringSet("used_photo_keys", emptySet()) ?: emptySet())

        try {
            val url = URL("${FirebaseConfig.RTDB_URL}/used_photos.json?shallow=true")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                useCaches = false
                setRequestProperty("Cache-Control", "no-cache")
                connectTimeout = 2_500
                readTimeout = 2_500
            }
            if (conn.responseCode in 200..299) {
                val body = BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
                if (body != "null" && body.trim().startsWith("{")) {
                    val json = JSONObject(body)
                    val keys = json.keys()
                    var changed = false
                    while (keys.hasNext()) {
                        val k = keys.next()
                        if (k.isNotBlank() && mergedKeys.add(k)) {
                            changed = true
                        }
                    }
                    if (changed) {
                        sp.edit().putStringSet("used_photo_keys", mergedKeys).commit()
                    }
                }
            }
        } catch (_: Exception) {}

        val grouped = HashMap<String, MutableSet<Int>>()
        for (k in mergedKeys) {
            val sep = k.indexOf('_')
            if (sep > 0) {
                val cat = k.substring(0, sep).lowercase()
                val idx = k.substring(sep + 1).toIntOrNull()
                if (idx != null) {
                    grouped.getOrPut(cat) { HashSet() }.add(idx)
                }
            }
        }
        grouped
    }

    /**
     * Releases a locally/remotely reserved photo key if the upload failed before completing.
     */
    suspend fun releaseUnclaimedPhotoKey(context: Context, photoKey: String) = withContext(Dispatchers.IO) {
        val sp = context.getSharedPreferences(PREF_FIREBASE, Context.MODE_PRIVATE)
        val updated = HashSet(sp.getStringSet("used_photo_keys", emptySet()) ?: emptySet())
        if (updated.remove(photoKey)) {
            sp.edit().putStringSet("used_photo_keys", updated).commit()
        }
        try {
            val url = URL("${FirebaseConfig.RTDB_URL}/used_photos/$photoKey.json")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "DELETE"
                connectTimeout = 2_500
                readTimeout = 2_500
            }
            conn.responseCode
        } catch (_: Exception) {}
    }

    /**
     * Fetches claimed photo keys from Firebase RTDB (?shallow=true) and merges them locally
     * so photos already used by any friend are immediately removed from this user's pool.
     */
    suspend fun syncClaimedPhotoIndices(context: Context, categoryPrefix: String): Set<Int> {
        val all = syncAllClaimedPhotoKeys(context)
        return all[categoryPrefix.lowercase()] ?: emptySet()
    }

    /**
     * Atomically claims a photo key using Firebase RTDB ETag (If-Match).
     * Guarantees mutual exclusion: if 2 users tap at the same time, only 1 succeeds
     * and the other receives ALREADY_CLAIMED and moves on to another unused pic.
     */
    suspend fun claimPhotoAtomically(context: Context, photoKey: String): PhotoClaimStatus = withContext(Dispatchers.IO) {
        val sp = context.getSharedPreferences(PREF_FIREBASE, Context.MODE_PRIVATE)
        val localUsed = HashSet(sp.getStringSet("used_photo_keys", emptySet()) ?: emptySet())
        if (localUsed.contains(photoKey)) {
            return@withContext PhotoClaimStatus.ALREADY_CLAIMED
        }

        val urlStr = "${FirebaseConfig.RTDB_URL}/used_photos/$photoKey.json"
        try {
            val getConn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                useCaches = false
                setRequestProperty("Cache-Control", "no-cache")
                setRequestProperty("X-Firebase-ETag", "true")
                connectTimeout = 2_500
                readTimeout = 2_500
            }
            val getCode = getConn.responseCode
            val etag = getConn.getHeaderField("ETag")
            val body = if (getCode in 200..299) {
                BufferedReader(InputStreamReader(getConn.inputStream)).use { it.readText().trim() }
            } else {
                ""
            }

            if (getCode in 200..299 && body != "null" && body.isNotBlank()) {
                localUsed.add(photoKey)
                sp.edit().putStringSet("used_photo_keys", localUsed).commit()
                return@withContext PhotoClaimStatus.ALREADY_CLAIMED
            }

            if (getCode in 200..299) {
                val putConn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    requestMethod = "PUT"
                    useCaches = false
                    connectTimeout = 2_500
                    readTimeout = 2_500
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                    if (!etag.isNullOrBlank()) {
                        setRequestProperty("If-Match", etag)
                    }
                }
                OutputStreamWriter(putConn.outputStream).use { os ->
                    os.write(JSONObject().apply {
                        put("usedAt", System.currentTimeMillis())
                        put("deviceHash", photoKey.hashCode())
                    }.toString())
                    os.flush()
                }
                val putCode = putConn.responseCode
                localUsed.add(photoKey)
                sp.edit().putStringSet("used_photo_keys", localUsed).commit()
                return@withContext when {
                    putCode in 200..299 -> PhotoClaimStatus.CLAIMED
                    putCode == 412 -> PhotoClaimStatus.ALREADY_CLAIMED
                    else -> PhotoClaimStatus.ERROR_LOCAL_ONLY
                }
            }
        } catch (_: Exception) {}

        localUsed.add(photoKey)
        sp.edit().putStringSet("used_photo_keys", localUsed).commit()
        PhotoClaimStatus.ERROR_LOCAL_ONLY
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
                useCaches = false
                setRequestProperty("Cache-Control", "no-cache")
                connectTimeout = 5_000
                readTimeout = 5_000
            }
            if (conn.responseCode in 200..299) {
                val body = BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText().trim() }
                if (body != "null" && body.isNotBlank()) {
                    val updated = HashSet(localUsed).apply { add(photoKey) }
                    sp.edit().putStringSet("used_photo_keys", updated).commit()
                    return@withContext true
                }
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
        sp.edit().putStringSet("used_photo_keys", currentSet).commit()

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
