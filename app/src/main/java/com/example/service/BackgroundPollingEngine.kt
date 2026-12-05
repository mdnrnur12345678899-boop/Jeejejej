package com.example.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.app.NotificationCompat
import com.example.CopyOtpReceiver
import com.example.MainActivity
import com.example.data.FirebaseManager
import com.example.data.NoticeItem
import com.example.data.NoticeManager
import com.example.data.NoticesFetchResult
import com.example.data.OtpManager
import com.example.data.OtpPollStep
import com.example.data.RcApiClient
import com.example.data.Z
import com.example.data.copyToClipboard
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.HttpURLConnection
import java.util.concurrent.atomic.AtomicLong

object BackgroundPollingEngine {

    private const val OTP_CHANNEL_ID = "otp_channel"
    private const val NOTICES_CHANNEL_ID = "notices_channel"
    const val EXTRA_OPEN_NOTICES = "extra_open_notices"

    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())

    private val otpPollingToken = AtomicLong(0L)
    private var otpPollingJob: Job? = null

    @Volatile
    private var activeOtpConn: HttpURLConnection? = null
    private val processedOtpIds = HashSet<String>()

    private val mailOtpToken = AtomicLong(0L)
    private var mailOtpJob: Job? = null

    @Volatile
    private var noticesPollingJob: Job? = null

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

            // OTP Channel
            val otpChannel = NotificationChannel(
                OTP_CHANNEL_ID,
                "OTP Notifications",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Auto-received Facebook OTP alerts"
                enableVibration(true)
                setShowBadge(true)
            }
            manager.createNotificationChannel(otpChannel)

            // Bot Notices Channel
            val noticeChannel = NotificationChannel(
                NOTICES_CHANNEL_ID,
                "Bot Notices",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Live updates and announcements from Bot"
                enableVibration(true)
                setShowBadge(true)
            }
            manager.createNotificationChannel(noticeChannel)
        }
    }

    fun ensureNoticesPolling(context: Context) {
        val appCtx = context.applicationContext
        ensureChannels(appCtx)
        if (noticesPollingJob?.isActive == true) return

        noticesPollingJob = engineScope.launch {
            // Immediate fetch on launch
            try {
                fetchAndProcessNotices(appCtx)
            } catch (_: Exception) {}

            while (isActive) {
                delay(3000L) // Poll every 3 seconds as requested
                try {
                    fetchAndProcessNotices(appCtx)
                } catch (_: Exception) {}
            }
        }
    }

    suspend fun fetchAndProcessNotices(context: Context) {
        val appCtx = context.applicationContext
        val sp = appCtx.getSharedPreferences("RC_SETTINGS", Context.MODE_PRIVATE)
        val apiKey = (sp.getString("KEY_RC_API_KEY", "") ?: "").trim().ifEmpty { Z.DEFAULT_RC_API_KEY }
        if (apiKey.isEmpty()) return

        val lastId = NoticeManager.getLastId(appCtx)
        val urls = try {
            FirebaseManager.fetchBaseUrls(appCtx).filter { it.isEnabled }.map { it.url.trim().trimEnd('/') }.ifEmpty { listOf(Z.RC_BASE_URL) }
        } catch (_: Exception) {
            listOf(Z.RC_BASE_URL)
        }

        var res = NoticesFetchResult(emptyList(), 0L, 0, "Connection error")
        for (url in urls) {
            val candidate = RcApiClient.fetchNotices(
                baseUrl = url,
                apiKey = apiKey,
                sinceId = lastId,
                limit = 50
            )
            res = candidate
            if (candidate.httpCode == 200) break
        }

        if (res.httpCode == 200) {
            if (res.notices.isNotEmpty()) {
                val (_, newlyArrived) = NoticeManager.mergeFetchedNotices(appCtx, res.notices, res.latestId)
                if (newlyArrived.isNotEmpty()) {
                    val latest = newlyArrived.last()
                    mainHandler.post {
                        showNoticeNotification(appCtx, latest)
                    }
                }
            }
        } else if (res.error.isNotEmpty() && res.httpCode != 200) {
            NoticeManager.setErrorStatus(res.error)
        }
    }

    fun showNoticeNotification(context: Context, notice: NoticeItem) {
        try {
            ensureChannels(context)
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(EXTRA_OPEN_NOTICES, true)
            }
            val openPending = PendingIntent.getActivity(
                context,
                (notice.id and 0xFFFF).toInt(),
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notification = NotificationCompat.Builder(context, NOTICES_CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_popup_reminder)
                .setContentTitle("📢 New Notice #${notice.id}")
                .setContentText(notice.text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(notice.text))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setDefaults(NotificationCompat.DEFAULT_ALL)
                .setAutoCancel(true)
                .setContentIntent(openPending)
                .build()

            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            manager?.notify(9000 + (notice.id and 0x7FF).toInt(), notification)
        } catch (_: Exception) {}
    }

    fun startOtpPolling(context: Context, basePath: String, apiKey: String, targetNumber: String) {
        val appCtx = context.applicationContext
        stopOtpPolling()
        val cleanTarget = targetNumber.replace(Regex("[^0-9]"), "")
        if (cleanTarget.isEmpty()) return
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            OtpManager.publishLiveStatus(cleanTarget, "OTP: Set API Key", isFinished = true)
            return
        }

        ensureChannels(appCtx)
        val myToken = otpPollingToken.incrementAndGet()
        OtpManager.publishLiveStatus(cleanTarget, "OTP: Waiting...")

        otpPollingJob = engineScope.launch {
            val orderedSet = LinkedHashSet<String>()
            val preferredClean = basePath.trim().trimEnd('/')
            if (preferredClean.isNotEmpty()) {
                orderedSet.add(preferredClean)
            }
            try {
                FirebaseManager.fetchBaseUrls(appCtx)
                    .filter { it.isEnabled }
                    .map { it.url.trim().trimEnd('/') }
                    .filter { it.isNotEmpty() }
                    .forEach { orderedSet.add(it) }
            } catch (_: Exception) {}
            if (orderedSet.isEmpty()) {
                orderedSet.add(Z.RC_BASE_URL)
            }

            val activeUrls = orderedSet.toMutableList()
            var urlIndex = 0

            while (isActive && otpPollingToken.get() == myToken && activeUrls.isNotEmpty()) {
                val targetUrl = activeUrls[urlIndex % activeUrls.size]
                val step = RcApiClient.pollOtpOnce(targetUrl, cleanKey, cleanTarget) { conn ->
                    activeOtpConn = conn
                }
                activeOtpConn = null

                if (otpPollingToken.get() != myToken) break

                when (step) {
                    is OtpPollStep.Received -> {
                        val otpId = "${cleanTarget}_${step.timeMs}"
                        val alreadyProcessed = synchronized(processedOtpIds) {
                            if (processedOtpIds.contains(otpId)) true
                            else {
                                processedOtpIds.add(otpId)
                                false
                            }
                        }
                        if (!alreadyProcessed) {
                            OtpManager.updateOtp(appCtx, cleanTarget, step.otp, step.message)
                            OtpManager.setPendingAutoCopyOtp(appCtx, step.otp)
                            OtpManager.publishLiveStatus(
                                number = cleanTarget,
                                statusText = "OTP: ${step.otp}",
                                otpCode = step.otp,
                                message = step.message,
                                isReceived = true,
                                isFinished = true
                            )
                            mainHandler.post {
                                copyToClipboard(appCtx, "OTP_CODE", step.otp, showToast = true)
                                showOtpNotification(appCtx, step.otp, step.message)
                            }
                            stopOtpPolling()
                            break
                        }
                    }
                    is OtpPollStep.FatalError -> {
                        if (activeUrls.size > 1) {
                            activeUrls.removeAt(urlIndex % activeUrls.size)
                            if (urlIndex >= activeUrls.size) urlIndex = 0
                            continue
                        }
                        OtpManager.publishLiveStatus(cleanTarget, "OTP: ${step.message}", isFinished = true)
                        break
                    }
                    is OtpPollStep.Expired -> {
                        if (activeUrls.size > 1) {
                            activeUrls.removeAt(urlIndex % activeUrls.size)
                            if (urlIndex >= activeUrls.size) urlIndex = 0
                            continue
                        }
                        OtpManager.publishLiveStatus(cleanTarget, "OTP: ${step.message}", isFinished = true)
                        break
                    }
                    is OtpPollStep.Waiting -> delay(250L)
                    is OtpPollStep.RetryDelay -> {
                        urlIndex++
                        delay(1500L)
                    }
                }
            }
        }
    }

    fun stopOtpPolling() {
        otpPollingToken.incrementAndGet()
        otpPollingJob?.cancel()
        otpPollingJob = null
        val connToClose = activeOtpConn
        activeOtpConn = null
        if (connToClose != null) {
            engineScope.launch {
                try { connToClose.disconnect() } catch (_: Exception) {}
            }
        }
    }

    fun startMailModOtpPolling(
        context: Context,
        email: String,
        pass: String,
        rToken: String,
        cId: String,
        dongVanApiKey: String
    ) {
        val appCtx = context.applicationContext
        stopMailModOtpPolling()
        val cleanEmail = email.trim()
        if (cleanEmail.isEmpty()) return

        ensureChannels(appCtx)
        val myToken = mailOtpToken.incrementAndGet()
        val dvApiKey = dongVanApiKey.ifEmpty { Z.DEFAULT_DONGVAN_API_KEY }
        OtpManager.publishLiveStatus(cleanEmail, "Mail: $cleanEmail")

        mailOtpJob = engineScope.launch {
            while (isActive && mailOtpToken.get() == myToken) {
                val code = try {
                    RcApiClient.fetchDongVanOtp(cleanEmail, pass, rToken, cId, dvApiKey)
                } catch (_: Exception) {
                    null
                }
                if (mailOtpToken.get() != myToken) break
                if (!code.isNullOrEmpty()) {
                    OtpManager.setPendingAutoCopyOtp(appCtx, code)
                    OtpManager.publishLiveStatus(
                        number = cleanEmail,
                        statusText = "Mail OTP: $code",
                        otpCode = code,
                        message = "Email: $cleanEmail",
                        isReceived = true,
                        isFinished = true
                    )
                    mainHandler.post {
                        copyToClipboard(appCtx, "MAIL_OTP", code, showToast = false)
                        showOtpNotification(appCtx, code, "Email: $cleanEmail")
                    }
                    stopMailModOtpPolling()
                    break
                }
                delay(4000L)
            }
        }
    }

    fun stopMailModOtpPolling() {
        mailOtpToken.incrementAndGet()
        mailOtpJob?.cancel()
        mailOtpJob = null
    }

    fun hasActivePolling(): Boolean {
        return otpPollingJob?.isActive == true || mailOtpJob?.isActive == true
    }

    fun showOtpNotification(context: Context, otpCode: String, message: String) {
        try {
            ensureChannels(context)
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val openPending = PendingIntent.getActivity(
                context,
                otpCode.hashCode(),
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val copyIntent = Intent(context, CopyOtpReceiver::class.java).apply {
                putExtra(CopyOtpReceiver.EXTRA_OTP_CODE, otpCode)
            }
            val copyPending = PendingIntent.getBroadcast(
                context,
                otpCode.hashCode() + 7,
                copyIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notification = NotificationCompat.Builder(context, OTP_CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("OTP Received: $otpCode")
                .setContentText(message.ifEmpty { "Auto-copied OTP: $otpCode" })
                .setStyle(NotificationCompat.BigTextStyle().bigText(message.ifEmpty { "Code: $otpCode" }))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setDefaults(NotificationCompat.DEFAULT_ALL)
                .setAutoCancel(true)
                .setContentIntent(openPending)
                .addAction(android.R.drawable.ic_menu_edit, "Copy OTP", copyPending)
                .build()

            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            manager?.notify(2000 + (otpCode.hashCode() and 0xFFFF), notification)
        } catch (_: Exception) {}
    }

    fun showAutoPpCompletedNotification(context: Context, message: String) {
        try {
            ensureChannels(context)
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val openPending = PendingIntent.getActivity(
                context,
                7701,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(context, NOTICES_CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_upload_done)
                .setContentTitle("✅ Auto PP Uploaded")
                .setContentText(message)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(openPending)
                .build()
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            manager?.notify(7701, notification)
        } catch (_: Exception) {}
    }
}
