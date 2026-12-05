package com.example.viewmodel

import android.app.Application
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.BalanceResult
import com.example.data.BaseUrlItem
import com.example.data.CustomPpFolderManager
import com.example.data.DeviceIdentityManager
import com.example.data.FacebookLanguages
import com.example.data.FbLanguageOption
import com.example.data.FirebaseConfig
import com.example.data.FirebaseManager
import com.example.data.IntegrityGuard
import com.example.data.NoticeItem
import com.example.data.NoticeManager
import com.example.data.NumberAllocResult
import com.example.data.OtpManager
import com.example.data.PpCategory
import com.example.data.ProfilePhotoBank
import com.example.data.RcApiClient
import com.example.data.TerminalRangeItem
import com.example.data.TotpHelper
import com.example.data.Z
import com.example.data.copyToClipboard
import com.example.service.BackgroundPollingEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Random
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.regex.Pattern

sealed interface ActiveDialog {
    data object None : ActiveDialog
    data object LoginCookie : ActiveDialog
    data object RangePicker : ActiveDialog
    data object RcApiKey : ActiveDialog
    data object SpeedSelector : ActiveDialog
    data object Notices : ActiveDialog
    data object PasswordManager : ActiveDialog
    data object NamesManager : ActiveDialog
    data object MailMod : ActiveDialog
    data object SheetPreview : ActiveDialog
    data object OtpHistory : ActiveDialog
    data object LanguagePicker : ActiveDialog
    data object AutoPpPicker : ActiveDialog
    data object UserAgentPicker : ActiveDialog
    data object ConfirmClearSheet : ActiveDialog
    data class TwoFaSavePrompt(
        val uid: String,
        val cookies: String,
        val mode: Int
    ) : ActiveDialog
}

sealed interface WebCommand {
    data class LoadMainUrl(val url: String) : WebCommand
    data object ReloadMain : WebCommand
    data object GoBackMain : WebCommand
    data class EvalMainJs(val script: String) : WebCommand
    data class SetUserAgent(val ua: String) : WebCommand
    data class ApplyFbLocale(val locale: String, val reloadCurrent: Boolean) : WebCommand
    data class ClearSession(val newUserAgent: String) : WebCommand
    data class ClearAndLoadBgCheck(val slotIndex: Int, val url: String) : WebCommand
    data class EvalBgJs(val slotIndex: Int, val script: String) : WebCommand
    data class StopBgCheck(val slotIndex: Int) : WebCommand
    data object StopAllBgChecks : WebCommand
    data class OpenTwoFaTab(val url: String) : WebCommand
    data class EvalTwoFaJs(val script: String) : WebCommand
    data object CloseTwoFaTab : WebCommand
    data class OpenAutoPpTab(val url: String) : WebCommand
    data class EvalAutoPpJs(val script: String) : WebCommand
    data class NativeTapAutoPp(val xRatio: Float, val yRatio: Float) : WebCommand
    data object CloseAutoPpTab : WebCommand
    data class OpenUidCheckTab(val url: String) : WebCommand
    data class EvalUidCheckJs(val script: String) : WebCommand
    data object CloseUidCheckTab : WebCommand
    data object SyncCookiesForUid : WebCommand
    data class ExportCsv(val csvData: String) : WebCommand
}

data class MainUiState(
    val rangeInput: String = "22467",
    val selectedRid: String = "22467",
    val resultStatus: String = "Result: Ready",
    val otpStatus: String = "OTP: -",
    val isDarkTheme: Boolean = true,
    val isDesktopMode: Boolean = false,
    val isCheckEnabled: Boolean = true,
    val speedMultiplier: Float = 2.0f,
    val sheetModeType: Int = 1,
    val fbLocale: String = "en_US",
    val rcApiKey: String = Z.DEFAULT_RC_API_KEY,
    val rcBaseUrl: String = Z.RC_BASE_URL,
    val savedPassword: String = "",
    val customNamesList: String = "",
    val autoCreateGender: String = "male",
    val mailModList: String = "",
    val dongVanApiKey: String = "",
    val savedSheetData: String = "",
    val last2FaSecret: String = "",
    val isAllocatingNumber: Boolean = false,
    val isVerifyingNumber: Boolean = false,
    val isFbAutomationFlowActive: Boolean = false,
    val isTwoFaTabOpen: Boolean = false,
    val isAutoPpTabOpen: Boolean = false,
    val autoPpCategory: PpCategory? = null,
    val autoPpPhotoIndex: Int = 0,
    val autoPpCompletedSeq: Int = 0,
    val autoPpStatus: String = "Idle",
    val autoPpFilePath: String = "",
    val slot0Number: String = "",
    val slot0Status: String = "Idle",
    val slot1Number: String = "",
    val slot1Status: String = "Idle",
    val activeDialog: ActiveDialog = ActiveDialog.None,
    // Range Picker dialog state
    val rangeTabIndex: Int = 0,
    val rangeSearchQuery: String = "",
    val isRangesLoading: Boolean = false,
    val rangeStatusText: String = "Connecting to RC API...",
    val rangeBalanceText: String = "Checking...",
    val rangeItems: List<TerminalRangeItem> = emptyList(),
    // Startup notice popup (once per unseen notice ID until crossed out)
    val startupNoticePopup: NoticeItem? = null,
    // Firebase App Control & Multiple Base URLs
    val isAppEnabled: Boolean = true,
    val offNoticeMessage: String = FirebaseConfig.DEFAULT_OFF_NOTICE,
    val telegramChannelUrl: String = FirebaseConfig.DEFAULT_TELEGRAM_URL,
    val baseUrlsList: List<BaseUrlItem> = emptyList(),
    val currentUserAgent: String = "",
    val currentDeviceId: String = "",
    val currentDeviceLabel: String = "",
    // First-UID Cookie Lock & Cookie Login
    val capturedUid: String = "",
    val capturedCookie: String = "",
    val capturedHasXs: Boolean = false,
    // Custom PP Folder & Auto/Custom Switch
    val isCustomPpMode: Boolean = false,
    val customPpFolderUri: String = "",
    val customPpFolderName: String = "",
    val customPpCount: Int = 0,
    val customPpNextIndex: Int = 0,
    val customPpPreviewUri: String = "",
    // Live UID Check (View Sheet -> dongvanfb.net/check_live_uid/)
    val isUidCheckTabOpen: Boolean = false,
    val uidCheckStatusText: String = "Idle",
    val uidCheckSubmittedList: List<String> = emptyList(),
    val uidCheckLiveCount: Int = 0,
    val uidCheckDeadCount: Int = 0,
    val uidCheckStatuses: Map<String, String> = emptyMap()
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val sp = appContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    private val _uiState = MutableStateFlow(loadInitialState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private val _webCommands = MutableSharedFlow<WebCommand>(extraBufferCapacity = 48)
    val webCommands: SharedFlow<WebCommand> = _webCommands.asSharedFlow()

    // Dual concurrent check slots (0 and 1)
    private val allocSessionToken = AtomicLong(0L)
    private val sessionWinnerClaimed = AtomicBoolean(false)
    private val currentTestingNumbers = arrayOf("", "")
    private val currentTestingRids = arrayOf("", "")
    private val currentSlotBaseUrls = arrayOf("", "")
    private val slotErrorRetries = intArrayOf(0, 0)
    private val bgSlotJobs = arrayOf<Job?>(null, null)
    private val bgSlotTimeoutJobs = arrayOf<Job?>(null, null)

    private var autoPpTimeoutJob: Job? = null
    private var autoPpHeartbeatJob: Job? = null
    private var autoUidCheckCloseJob: Job? = null
    private var uidCookieWatcherJob: Job? = null
    private var pendingAutoPpCategory: PpCategory? = null
    private var pendingAutoPpIndex: Int? = null
    private var pendingCustomPrevIndex: Int? = null
    private var pendingCustomModeActive: Boolean = false

    private var fullRangesForTab: List<TerminalRangeItem> = emptyList()
    private var startupNoticeDismissedThisLaunch = false
    private var lastObservedOtpSeq = 0L

    var mobileUserAgent: String = ""

    private val defaultNameList = listOf(
        "David|Smith|male", "James|Johnson|male", "John|Williams|male", "Robert|Brown|male", "Michael|Jones|male",
        "William|Garcia|male", "Mary|Miller|female", "Patricia|Davis|female", "Jennifer|Rodriguez|female", "Linda|Martinez|female",
        "Elizabeth|Hernandez|female", "Barbara|Lopez|female", "Susan|Gonzalez|female", "Jessica|Wilson|female", "Sarah|Anderson|female"
    )

    init {
        OtpManager.loadFromPrefs(appContext)
        NoticeManager.ensureLoaded(appContext)
        BackgroundPollingEngine.ensureChannels(appContext)
        BackgroundPollingEngine.ensureNoticesPolling(appContext)

        val immediateUnseen = NoticeManager.getUnseenStartupNotice(appContext)
        if (immediateUnseen != null) {
            _uiState.update { it.copy(startupNoticePopup = immediateUnseen) }
        }

        viewModelScope.launch {
            try {
                BackgroundPollingEngine.fetchAndProcessNotices(appContext)
            } catch (_: Exception) {}
        }

        refreshCustomPpFolderSummary()

        viewModelScope.launch {
            OtpManager.liveStatus.collect { live ->
                if (live != null && live.eventSeq > lastObservedOtpSeq) {
                    lastObservedOtpSeq = live.eventSeq
                    _uiState.update { it.copy(otpStatus = live.statusText) }
                    if (live.isReceived && live.otpCode.isNotEmpty()) {
                        showToast("✅ OTP Auto-Copied: ${live.otpCode}")
                    }
                }
            }
        }

        viewModelScope.launch {
            NoticeManager.notices.collect {
                if (!startupNoticeDismissedThisLaunch) {
                    val unseen = NoticeManager.getUnseenStartupNotice(appContext)
                    if (unseen != null && _uiState.value.startupNoticePopup?.id != unseen.id) {
                        _uiState.update { it.copy(startupNoticePopup = unseen) }
                    }
                }
            }
        }

        // Firebase App Control & Base URLs polling
        viewModelScope.launch {
            try {
                refreshAppStatus()
            } catch (_: Exception) {}

            while (isActive) {
                delay(4000L)
                try {
                    val status = FirebaseManager.fetchAppControlStatus(appContext)
                    val urls = FirebaseManager.fetchBaseUrls(appContext)
                    _uiState.update {
                        it.copy(
                            isAppEnabled = status.isEnabled,
                            offNoticeMessage = status.noticeMessage,
                            telegramChannelUrl = status.telegramUrl,
                            baseUrlsList = urls
                        )
                    }
                } catch (_: Exception) {}
            }
        }
    }

    private fun loadInitialState(): MainUiState {
        val savedPersistentRange = sp.getString(KEY_PERSISTENT_RANGE, "") ?: ""
        val savedSelected = sp.getString(KEY_SELECTED_RANGE, "") ?: ""
        val initialRange = savedPersistentRange.ifEmpty { savedSelected.ifEmpty { "22467" } }
        if (savedPersistentRange.isEmpty()) {
            sp.edit().putString(KEY_PERSISTENT_RANGE, initialRange).apply()
        }
        val savedNumber = sp.getString(KEY_LAST_ALLOCATED_NUMBER, "") ?: ""
        val initialResult = if (savedNumber.isNotEmpty()) "Number: +$savedNumber" else "Result: Ready"

        val storedKey = (sp.getString(KEY_RC_API_KEY, "") ?: "").trim()
        val effectiveKey = storedKey.ifEmpty {
            sp.edit().putString(KEY_RC_API_KEY, Z.DEFAULT_RC_API_KEY).apply()
            Z.DEFAULT_RC_API_KEY
        }

        if (sp.contains(KEY_RC_BASE_URL)) {
            sp.edit().remove(KEY_RC_BASE_URL).apply()
        }

        val storedLocale = (sp.getString(KEY_FB_LOCALE, "en_US") ?: "en_US").trim().ifEmpty { "en_US" }
        val savedUa = sp.getString("custom_user_agent", "") ?: ""

        val cachedStatus = FirebaseManager.getCachedAppControlStatus(appContext)
        val initialDevice = DeviceIdentityManager.rotateIdentity(appContext)
        mobileUserAgent = initialDevice.userAgent

        return MainUiState(
            rangeInput = initialRange,
            selectedRid = savedSelected.ifEmpty { initialRange },
            resultStatus = initialResult,
            isDarkTheme = sp.getBoolean(KEY_IS_DARK_THEME, true),
            isCheckEnabled = sp.getBoolean(KEY_CHECK_VERIFICATION, true),
            speedMultiplier = sp.getFloat(KEY_SPEED_MULTIPLIER, 2.0f),
            sheetModeType = sp.getInt(KEY_SHEET_MODE, 1),
            fbLocale = storedLocale,
            rcApiKey = effectiveKey,
            rcBaseUrl = Z.RC_BASE_URL,
            savedPassword = sp.getString(KEY_PASSWORD, "") ?: "",
            customNamesList = sp.getString(KEY_CUSTOM_NAMES_LIST, "") ?: "",
            autoCreateGender = (sp.getString(KEY_AUTO_CREATE_GENDER, "male") ?: "male")
                .lowercase().let { if (it == "female") "female" else "male" },
            mailModList = sp.getString(KEY_SAVED_MAIL_MOD_LIST, "") ?: "",
            dongVanApiKey = sp.getString(KEY_DONGVAN_API_KEY, "") ?: "",
            savedSheetData = sp.getString(KEY_SAVED_SHEET, "") ?: "",
            last2FaSecret = sp.getString(KEY_LAST_2FA_SECRET, "") ?: "",
            currentUserAgent = savedUa,
            isAppEnabled = cachedStatus.isEnabled,
            offNoticeMessage = cachedStatus.noticeMessage,
            telegramChannelUrl = cachedStatus.telegramUrl,
            currentDeviceId = initialDevice.deviceId,
            currentDeviceLabel = initialDevice.label,
            isCustomPpMode = CustomPpFolderManager.isCustomModeEnabled(appContext),
            uidCheckStatuses = loadUidCheckStatuses()
        )
    }

    fun updateRangeInput(value: String) {
        _uiState.update { it.copy(rangeInput = value) }
        sp.edit().putString(KEY_PERSISTENT_RANGE, value).apply()
    }

    fun openDialog(dialog: ActiveDialog) {
        _uiState.update { it.copy(activeDialog = dialog) }
        if (dialog is ActiveDialog.RangePicker) {
            loadRangesForTab(_uiState.value.rangeTabIndex)
            refreshBalance()
        } else if (dialog is ActiveDialog.Notices) {
            NoticeManager.markAllRead(appContext)
            refreshNotices()
        } else if (dialog is ActiveDialog.SpeedSelector) {
            refreshNotices()
        }
    }

    fun dismissDialog() {
        _uiState.update { it.copy(activeDialog = ActiveDialog.None) }
    }

    fun openNoticesDialogFromNotification() {
        startupNoticeDismissedThisLaunch = true
        _uiState.value.startupNoticePopup?.let {
            NoticeManager.dismissStartupPopup(appContext, it.id)
        }
        NoticeManager.markAllRead(appContext)
        _uiState.update {
            it.copy(
                startupNoticePopup = null,
                activeDialog = ActiveDialog.Notices
            )
        }
        refreshNotices()
    }

    fun dismissStartupNoticePopup() {
        val current = _uiState.value.startupNoticePopup
        startupNoticeDismissedThisLaunch = true
        if (current != null) {
            NoticeManager.dismissStartupPopup(appContext, current.id)
        }
        _uiState.update { it.copy(startupNoticePopup = null) }
    }

    fun refreshNotices() {
        viewModelScope.launch {
            BackgroundPollingEngine.fetchAndProcessNotices(appContext)
        }
    }

    fun toggleTheme() {
        val next = !_uiState.value.isDarkTheme
        sp.edit().putBoolean(KEY_IS_DARK_THEME, next).apply()
        _uiState.update { it.copy(isDarkTheme = next) }
    }

    fun selectFacebookLanguage(option: FbLanguageOption) {
        sp.edit().putString(KEY_FB_LOCALE, option.locale).apply()
        _uiState.update {
            it.copy(
                fbLocale = option.locale,
                activeDialog = ActiveDialog.None
            )
        }
        _webCommands.tryEmit(WebCommand.ApplyFbLocale(option.locale, reloadCurrent = true))
        showToast("🌐 Language: ${option.nativeName} (${option.locale})")
    }

    fun toggleCheckVerification() {
        val next = !_uiState.value.isCheckEnabled
        sp.edit().putBoolean(KEY_CHECK_VERIFICATION, next).apply()
        _uiState.update { it.copy(isCheckEnabled = next) }
        showToast("Verification Check: ${if (next) "ON (2x Parallel)" else "OFF"}")
    }

    fun toggleDesktopMode() {
        val next = !_uiState.value.isDesktopMode
        _uiState.update { it.copy(isDesktopMode = next) }
        val effectiveUa = if (next) {
            DESKTOP_UA
        } else {
            val custom = _uiState.value.currentUserAgent
            if (custom.isNotEmpty()) custom else mobileUserAgent
        }
        _webCommands.tryEmit(WebCommand.SetUserAgent(effectiveUa))
        _webCommands.tryEmit(WebCommand.ReloadMain)
        showToast(if (next) "🖥️ Desktop Mode: ON" else "📱 Desktop Mode: OFF")
    }

    fun setCustomUserAgent(ua: String) {
        val clean = ua.trim()
        sp.edit().putString("custom_user_agent", clean).apply()
        _uiState.update { it.copy(currentUserAgent = clean, activeDialog = ActiveDialog.None) }
        val effectiveUa = if (_uiState.value.isDesktopMode) DESKTOP_UA else clean.ifEmpty { mobileUserAgent }
        _webCommands.tryEmit(WebCommand.SetUserAgent(effectiveUa))
        _webCommands.tryEmit(WebCommand.ReloadMain)
        showToast("🌐 User-Agent সেট করা হয়েছে")
    }

    fun openLoginCookieDialog() {
        openDialog(ActiveDialog.LoginCookie)
    }

    fun loginWithCookie(rawCookie: String) {
        var clean = rawCookie.trim()
        if (clean.startsWith("\"") && clean.endsWith("\"") && clean.length >= 2) {
            clean = clean.substring(1, clean.length - 1).trim()
        }
        if (clean.isEmpty()) {
            showToast("❌ দয়া করে কুকি দিন")
            return
        }

        // Support JSON array cookie export (e.g. Cookie-Editor) as well as semicolon/newline strings
        val normalizedCookie = if (clean.startsWith("[")) {
            try {
                val arr = org.json.JSONArray(clean)
                val pairs = mutableListOf<String>()
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val name = obj.optString("name").trim()
                    val value = obj.optString("value").trim()
                    if (name.isNotEmpty()) {
                        pairs.add("$name=$value")
                    }
                }
                pairs.joinToString("; ")
            } catch (_: Exception) {
                clean.replace("\r", "").replace("\n", "; ")
            }
        } else {
            clean.replace("\r", "").replace("\n", "; ")
        }

        val cookieParts = normalizedCookie.split(";")
            .map { it.trim() }
            .filter { part ->
                val eq = part.indexOf('=')
                eq > 0 && part.substring(0, eq).trim().isNotEmpty()
            }

        val cUserPart = cookieParts.firstOrNull {
            it.substringBefore('=').trim().equals("c_user", ignoreCase = true)
        }
        val uid = cUserPart?.substringAfter('=')?.trim()?.takeIf { it.all(Char::isDigit) }
            ?: run {
                val matcher = Pattern.compile("(?:^|;\\s*)c_user=(\\d+)").matcher(normalizedCookie)
                if (matcher.find()) matcher.group(1)?.trim().orEmpty() else ""
            }

        if (uid.isEmpty() || uid == "0") {
            showToast("❌ কুকিতে সঠিক c_user (UID) পাওয়া যায়নি")
            return
        }

        val optimized = getOptimizedCookieString(cookieParts.joinToString("; "))
        val hasXs = cookieParts.any {
            it.substringBefore('=').trim().equals("xs", ignoreCase = true) &&
                it.substringAfter('=').trim().isNotEmpty()
        }

        _uiState.update {
            it.copy(
                isFbAutomationFlowActive = false,
                capturedUid = uid,
                capturedCookie = optimized,
                capturedHasXs = hasXs,
                resultStatus = "Logged in: $uid",
                activeDialog = ActiveDialog.None
            )
        }

        val locale = _uiState.value.fbLocale
        val targetUrl = "${Z.FACEBOOK_MOBILE_URL}?locale=$locale"
        val cookieManager = android.webkit.CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        cookieManager.removeAllCookies {
            for (part in cookieParts) {
                val cookieAttr = "$part; Domain=${Z.FB_COOKIE_DOMAIN}; Path=/; Secure"
                cookieManager.setCookie(Z.FACEBOOK_ROOT_URL, cookieAttr)
                cookieManager.setCookie(Z.FACEBOOK_MOBILE_URL, cookieAttr)
                cookieManager.setCookie(Z.FACEBOOK_MBASIC_URL, cookieAttr)
                cookieManager.setCookie(Z.FACEBOOK_LIMITED_ROOT_URL, cookieAttr)
            }
            val localeCookie = "locale=$locale; Domain=${Z.FB_COOKIE_DOMAIN}; Path=/"
            cookieManager.setCookie(Z.FACEBOOK_ROOT_URL, localeCookie)
            cookieManager.setCookie(Z.FACEBOOK_MOBILE_URL, localeCookie)
            cookieManager.flush()
            _webCommands.tryEmit(WebCommand.LoadMainUrl(targetUrl))
        }
        showToast("✅ কুকি লগইন সফল • UID: $uid")
    }

    fun openUserAgentDialog() {
        openDialog(ActiveDialog.UserAgentPicker)
    }

    fun getCurrentDeviceSpoofScript(): String {
        val identity = DeviceIdentityManager.getCurrentIdentity(appContext)
        return DeviceIdentityManager.buildSpoofScript(identity, _uiState.value.isDesktopMode)
    }

    fun rotateDeviceIdentityManually() {
        onDeleteSessionClick()
    }

    private fun startUidCookieWatcher() {
        uidCookieWatcherJob?.cancel()
        uidCookieWatcherJob = viewModelScope.launch {
            while (isActive) {
                val s = _uiState.value
                val shouldPoll = s.isFbAutomationFlowActive ||
                    (!s.capturedHasXs && s.capturedUid.isNotEmpty())
                if (!shouldPoll) break
                _webCommands.tryEmit(WebCommand.SyncCookiesForUid)
                delay(700L)
            }
        }
    }

    fun checkCookiesForFirstUid(rawCookies: String?) {
        if (rawCookies.isNullOrBlank()) return
        val matcher = Pattern.compile("(?:^|;\\s*)c_user=(\\d+)").matcher(rawCookies)
        if (!matcher.find()) return
        val uid = matcher.group(1)?.trim() ?: ""
        if (uid.isEmpty() || uid == "0") return

        val optimized = getOptimizedCookieString(rawCookies)
        if (optimized.isEmpty()) return
        val hasXs = optimized.split(";").any { it.trim().startsWith("xs=", ignoreCase = true) }

        val current = _uiState.value
        if (current.capturedUid.isEmpty()) {
            _uiState.update {
                it.copy(
                    capturedUid = uid,
                    capturedCookie = optimized,
                    capturedHasXs = hasXs,
                    resultStatus = "UID Ready: $uid"
                )
            }
            showToast("🔒 UID Captured: $uid")
            if (hasXs) {
                uidCookieWatcherJob?.cancel()
                uidCookieWatcherJob = null
            }
        } else if (current.capturedUid == uid && !current.capturedHasXs && hasXs) {
            _uiState.update {
                it.copy(
                    capturedCookie = optimized,
                    capturedHasXs = true
                )
            }
            uidCookieWatcherJob?.cancel()
            uidCookieWatcherJob = null
        }
    }

    fun refreshAppStatus() {
        viewModelScope.launch {
            val status = FirebaseManager.fetchAppControlStatus(appContext)
            val urls = FirebaseManager.fetchBaseUrls(appContext)
            _uiState.update {
                it.copy(
                    isAppEnabled = status.isEnabled,
                    offNoticeMessage = status.noticeMessage,
                    telegramChannelUrl = status.telegramUrl,
                    baseUrlsList = urls
                )
            }
        }
    }

    fun getActiveBaseUrls(): List<String> {
        val list = _uiState.value.baseUrlsList.filter { it.isEnabled }.map { it.url.trim().trimEnd('/') }
        return if (list.isNotEmpty()) list else listOf(_uiState.value.rcBaseUrl.trim().trimEnd('/'))
    }

    fun setSheetMode(mode: Int) {
        sp.edit().putInt(KEY_SHEET_MODE, mode).apply()
        _uiState.update { it.copy(sheetModeType = mode) }
    }

    fun setSpeedMultiplier(speed: Float) {
        sp.edit().putFloat(KEY_SPEED_MULTIPLIER, speed).apply()
        _uiState.update { it.copy(speedMultiplier = speed, activeDialog = ActiveDialog.None) }
        showToast("Speed set to: ${speed}x")
    }

    fun saveRcApiConfig(apiKey: String): Boolean {
        val cleanKey = apiKey.trim()
        if (cleanKey.isNotEmpty() && (cleanKey.length != 15 || !cleanKey.startsWith(Z.KEY_PREFIX, ignoreCase = true))) {
            showToast("❌ Invalid API Key format (15 chars required)")
            return false
        }
        sp.edit()
            .putString(KEY_RC_API_KEY, cleanKey)
            .remove(KEY_RC_BASE_URL)
            .apply()
        _uiState.update { it.copy(rcApiKey = cleanKey, rcBaseUrl = Z.RC_BASE_URL, activeDialog = ActiveDialog.None) }
        refreshNotices()
        showToast("✅ RC API Key সফলভাবে সেভ করা হয়েছে।")
        return true
    }

    fun savePassword(pass: String) {
        val clean = pass.trim()
        sp.edit().putString(KEY_PASSWORD, clean).apply()
        _uiState.update { it.copy(savedPassword = clean, activeDialog = ActiveDialog.None) }
        showToast("Saved!")
    }

    fun saveCustomNames(namesText: String) {
        val clean = namesText.trim()
        sp.edit().putString(KEY_CUSTOM_NAMES_LIST, clean).putInt(KEY_NAME_INDEX, 0).apply()
        _uiState.update { it.copy(customNamesList = clean, activeDialog = ActiveDialog.None) }
        if (clean.isEmpty()) {
            showToast("✅ কাস্টম নাম ক্লিয়ার করা হয়েছে! ডিফল্ট নাম নেওয়া হবে।")
        } else {
            showToast("✅ কাস্টম নাম সেভ হয়েছে!")
        }
    }

    fun clearCustomNames() {
        sp.edit().remove(KEY_CUSTOM_NAMES_LIST).putInt(KEY_NAME_INDEX, 0).apply()
        _uiState.update { it.copy(customNamesList = "", activeDialog = ActiveDialog.None) }
        showToast("✅ ডিফল্ট নাম সক্রিয় করা হয়েছে!")
    }

    fun setAutoCreateGender(gender: String) {
        val normalized = if (gender.trim().equals("female", ignoreCase = true)) "female" else "male"
        sp.edit().putString(KEY_AUTO_CREATE_GENDER, normalized).apply()
        _uiState.update { it.copy(autoCreateGender = normalized) }
        val label = if (normalized == "female") "👩 Female" else "👨 Male"
        showToast("Auto Create Gender: $label")
    }

    fun saveMailMod(listText: String, apiKey: String) {
        val cleanList = listText.trim()
        val cleanApi = apiKey.trim()
        sp.edit()
            .putString(KEY_SAVED_MAIL_MOD_LIST, cleanList)
            .putString(KEY_DONGVAN_API_KEY, cleanApi)
            .putInt(KEY_MAIL_MOD_INDEX, 0)
            .apply()
        _uiState.update {
            it.copy(mailModList = cleanList, dongVanApiKey = cleanApi, activeDialog = ActiveDialog.None)
        }
        showToast("Saved!")
    }

    fun onFbButtonClick() {
        if (_uiState.value.savedPassword.trim().isEmpty()) {
            _uiState.update { it.copy(resultStatus = "⚠️ Pass Set করুন!") }
            showToast("⚠️ স্থায়ী পাসওয়ার্ড সেট করা নেই! দয়া করে পাসওয়ার্ড সেট করুন।")
            openDialog(ActiveDialog.PasswordManager)
            return
        }
        if (_uiState.value.isAllocatingNumber || _uiState.value.isVerifyingNumber) {
            showToast("Number operation in progress...")
            return
        }
        val locale = _uiState.value.fbLocale
        val langName = FacebookLanguages.findByLocale(locale).nativeName
        _uiState.update { it.copy(isFbAutomationFlowActive = true) }
        startUidCookieWatcher()
        _webCommands.tryEmit(WebCommand.ApplyFbLocale(locale, reloadCurrent = false))
        _webCommands.tryEmit(WebCommand.LoadMainUrl("${Z.FACEBOOK_REG_URL}locale=$locale"))
        showToast("🚀 FB Automation ($langName • ${_uiState.value.speedMultiplier}x)")
    }

    fun onMbasicClick() {
        _webCommands.tryEmit(WebCommand.LoadMainUrl(Z.FACEBOOK_MBASIC_URL))
    }

    fun onAutoPpClick() {
        refreshCustomPpFolderSummary()
        openDialog(ActiveDialog.AutoPpPicker)
    }

    fun refreshCustomPpFolderSummary() {
        viewModelScope.launch {
            val summary = withContext(Dispatchers.IO) {
                CustomPpFolderManager.getFolderSummary(appContext)
            }
            _uiState.update {
                it.copy(
                    isCustomPpMode = summary.isCustomMode,
                    customPpFolderUri = summary.folderUri,
                    customPpFolderName = summary.folderName,
                    customPpCount = summary.imageCount,
                    customPpNextIndex = summary.nextIndex,
                    customPpPreviewUri = summary.nextPreviewUri
                )
            }
        }
    }

    fun setCustomPpMode(enabled: Boolean) {
        CustomPpFolderManager.setCustomModeEnabled(appContext, enabled)
        _uiState.update { it.copy(isCustomPpMode = enabled) }
        if (enabled && _uiState.value.customPpFolderUri.isEmpty()) {
            showToast("Custom Mode ON • Upload PP থেকে ফোল্ডার সিলেক্ট করুন")
        } else {
            showToast(if (enabled) "✅ PP Mode: Custom Folder" else "✅ PP Mode: Auto (40,000)")
        }
    }

    fun onCustomPpFolderSelected(treeUriString: String) {
        if (treeUriString.isBlank()) return
        viewModelScope.launch {
            val summary = withContext(Dispatchers.IO) {
                CustomPpFolderManager.saveSelectedFolder(appContext, android.net.Uri.parse(treeUriString))
                CustomPpFolderManager.getFolderSummary(appContext)
            }
            _uiState.update {
                it.copy(
                    isCustomPpMode = summary.isCustomMode,
                    customPpFolderUri = summary.folderUri,
                    customPpFolderName = summary.folderName,
                    customPpCount = summary.imageCount,
                    customPpNextIndex = summary.nextIndex,
                    customPpPreviewUri = summary.nextPreviewUri
                )
            }
            if (summary.imageCount > 0) {
                showToast("✅ ফোল্ডার যুক্ত: ${summary.folderName} (${summary.imageCount} টি পিক)")
            } else {
                showToast("⚠️ ${summary.folderName} ফোল্ডারে কোনো পিক পাওয়া যায়নি!")
            }
        }
    }

    private fun clearPendingAutoPpReservation() {
        pendingAutoPpCategory = null
        pendingAutoPpIndex = null
        pendingCustomPrevIndex = null
        pendingCustomModeActive = false
    }

    private fun rollbackPendingAutoPpReservation() {
        val wasCustom = pendingCustomModeActive
        val prevCustomIdx = pendingCustomPrevIndex
        val cat = pendingAutoPpCategory
        val idx = pendingAutoPpIndex
        clearPendingAutoPpReservation()

        if (wasCustom && prevCustomIdx != null) {
            viewModelScope.launch {
                withContext(Dispatchers.IO) {
                    CustomPpFolderManager.restoreRotationIndex(appContext, prevCustomIdx)
                }
                refreshCustomPpFolderSummary()
            }
        } else if (cat != null && idx != null) {
            viewModelScope.launch {
                withContext(Dispatchers.IO) {
                    ProfilePhotoBank.unmarkLocallyUsed(appContext, cat, idx)
                    FirebaseManager.releaseUnclaimedPhotoKey(appContext, "${cat.name.lowercase()}_$idx")
                }
                _uiState.update { it.copy(autoPpCompletedSeq = it.autoPpCompletedSeq + 1) }
            }
        }
    }

    private fun startAutoPpBackgroundEngine(labelPrefix: String) {
        autoPpTimeoutJob?.cancel()
        autoPpHeartbeatJob?.cancel()

        // Ensure Foreground Service & WakeLock remain active while user switches apps
        try {
            val svcIntent = android.content.Intent(appContext, com.example.OtpForegroundService::class.java)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                appContext.startForegroundService(svcIntent)
            } else {
                appContext.startService(svcIntent)
            }
        } catch (_: Exception) {}

        // Background-proof coroutine heartbeat wakes Chromium JS loop even when minimized
        autoPpHeartbeatJob = viewModelScope.launch {
            delay(500L)
            while (isActive && _uiState.value.isAutoPpTabOpen) {
                _webCommands.tryEmit(WebCommand.EvalAutoPpJs("if(window.autoPpPulse){window.autoPpPulse();}"))
                delay(450L)
            }
        }

        autoPpTimeoutJob = viewModelScope.launch {
            delay(120_000L)
            if (_uiState.value.isAutoPpTabOpen) {
                autoPpHeartbeatJob?.cancel()
                autoPpHeartbeatJob = null
                rollbackPendingAutoPpReservation()
                _uiState.update {
                    it.copy(
                        isAutoPpTabOpen = false,
                        autoPpStatus = "Timeout",
                        autoPpFilePath = "",
                        resultStatus = "$labelPrefix: Failed (Timeout)"
                    )
                }
                _webCommands.tryEmit(WebCommand.CloseAutoPpTab)
                showToast("⚠️ Auto PP Timeout — আবার চেষ্টা করুন")
            }
        }
    }

    fun startAutoPpCustomUpload() {
        dismissDialog()
        autoPpTimeoutJob?.cancel()
        autoPpHeartbeatJob?.cancel()
        rollbackPendingAutoPpReservation()
        viewModelScope.launch {
            val picked = withContext(Dispatchers.IO) {
                CustomPpFolderManager.nextRotatedUploadFile(appContext)
            }
            if (picked == null) {
                _uiState.update {
                    it.copy(
                        isAutoPpTabOpen = false,
                        autoPpStatus = "No Custom Photos",
                        autoPpFilePath = "",
                        resultStatus = "Auto PP: Pick Folder ⚠️"
                    )
                }
                showToast("⚠️ কাস্টম ফোল্ডারে কোনো পিক নেই! Upload PP থেকে ফোল্ডার দিন।")
                return@launch
            }

            pendingCustomModeActive = true
            pendingCustomPrevIndex = picked.chosenIndex

            _uiState.update {
                it.copy(
                    isAutoPpTabOpen = true,
                    autoPpFilePath = picked.file.absolutePath,
                    customPpCount = picked.totalCount,
                    customPpNextIndex = picked.nextIndex,
                    customPpPreviewUri = picked.nextPreviewUri,
                    autoPpStatus = "Processing...",
                    resultStatus = "Custom PP (${picked.chosenNumber}/${picked.totalCount})..."
                )
            }
            _webCommands.tryEmit(WebCommand.OpenAutoPpTab(Z.FACEBOOK_PROFILE_DESKTOP_URL))
            startAutoPpBackgroundEngine("Auto PP")
            showToast("⏳ Custom PP (${picked.chosenNumber}/${picked.totalCount}): Uploading...")
        }
    }

    fun startAutoPpUpload(category: PpCategory) {
        dismissDialog()
        autoPpTimeoutJob?.cancel()
        autoPpHeartbeatJob?.cancel()
        rollbackPendingAutoPpReservation()

        pendingCustomModeActive = false
        pendingAutoPpCategory = category
        pendingAutoPpIndex = null

        // Start loading Facebook profile & keeping background engine alive immediately
        _uiState.update {
            it.copy(
                isAutoPpTabOpen = true,
                autoPpCategory = category,
                autoPpFilePath = "",
                autoPpStatus = "Processing...",
                resultStatus = "Auto PP: Uploading..."
            )
        }
        _webCommands.tryEmit(WebCommand.OpenAutoPpTab(Z.FACEBOOK_PROFILE_DESKTOP_URL))
        startAutoPpBackgroundEngine("Auto PP")
        showToast("⏳ Auto PP: Uploading...")

        viewModelScope.launch {
            val claimedIdx = withContext(Dispatchers.IO) {
                ProfilePhotoBank.claimUniqueIndex(appContext, category)
            }
            if (!_uiState.value.isAutoPpTabOpen) {
                if (claimedIdx >= 0) {
                    withContext(Dispatchers.IO) {
                        ProfilePhotoBank.unmarkLocallyUsed(appContext, category, claimedIdx)
                        FirebaseManager.releaseUnclaimedPhotoKey(appContext, "${category.name.lowercase()}_$claimedIdx")
                    }
                }
                return@launch
            }
            if (claimedIdx < 0) {
                clearPendingAutoPpReservation()
                closeAutoPpTab()
                _uiState.update {
                    it.copy(
                        autoPpStatus = "Pool Exhausted (40,000)",
                        resultStatus = "Auto PP: Pool Empty ⚠️"
                    )
                }
                showToast("⚠️ এই ক্যাটাগরির সব 40,000 পিক ব্যবহার হয়ে গেছে!")
                return@launch
            }
            pendingAutoPpIndex = claimedIdx
            val file = withContext(Dispatchers.IO) {
                ProfilePhotoBank.generateUploadFile(appContext, category, claimedIdx)
            }
            if (!_uiState.value.isAutoPpTabOpen) {
                rollbackPendingAutoPpReservation()
                return@launch
            }
            _uiState.update {
                it.copy(
                    autoPpPhotoIndex = claimedIdx,
                    autoPpFilePath = file.absolutePath
                )
            }
            _webCommands.tryEmit(
                WebCommand.EvalAutoPpJs("window.autoPpFileReady = true; if(window.autoPpPulse){window.autoPpPulse();}")
            )
        }
    }

    fun getCurrentAutoPpFilePath(): String = _uiState.value.autoPpFilePath

    fun closeAutoPpTab() {
        autoPpTimeoutJob?.cancel()
        autoPpTimeoutJob = null
        autoPpHeartbeatJob?.cancel()
        autoPpHeartbeatJob = null
        rollbackPendingAutoPpReservation()
        _uiState.update {
            it.copy(
                isAutoPpTabOpen = false,
                autoPpStatus = "Idle",
                autoPpFilePath = ""
            )
        }
        _webCommands.tryEmit(WebCommand.CloseAutoPpTab)
    }

    fun onAutoPpPageFinished(url: String?) {
        if (!_uiState.value.isAutoPpTabOpen) return
        if (url != null && url.contains(Z.FB_DOMAIN)) {
            val isFileReady = _uiState.value.autoPpFilePath.isNotEmpty()
            _webCommands.tryEmit(WebCommand.EvalAutoPpJs(buildAutoPpAutomationScript(isFileReady)))
        }
    }

    fun onAutoPpStatusUpdate(status: String) {
        if (_uiState.value.isAutoPpTabOpen && status.isNotBlank()) {
            if (status.contains("Log in to Facebook", ignoreCase = true) ||
                status.equals("LOGIN_REQUIRED", ignoreCase = true)
            ) {
                autoPpTimeoutJob?.cancel()
                autoPpTimeoutJob = null
                autoPpHeartbeatJob?.cancel()
                autoPpHeartbeatJob = null
                rollbackPendingAutoPpReservation()
                _uiState.update {
                    it.copy(
                        isAutoPpTabOpen = false,
                        autoPpStatus = "Login Required",
                        autoPpFilePath = "",
                        resultStatus = "Auto PP: Login First ⚠️"
                    )
                }
                _webCommands.tryEmit(WebCommand.CloseAutoPpTab)
                showToast("⚠️ আগে Main Web-এ Facebook লগইন করুন!")
                return
            }
            // Hide click-by-click steps: always display generic Processing...
            _uiState.update {
                it.copy(
                    autoPpStatus = "Processing...",
                    resultStatus = "Auto PP: Uploading..."
                )
            }
        }
    }

    fun onAutoPpFailed(reason: String) {
        if (!_uiState.value.isAutoPpTabOpen) return
        autoPpTimeoutJob?.cancel()
        autoPpTimeoutJob = null
        autoPpHeartbeatJob?.cancel()
        autoPpHeartbeatJob = null
        rollbackPendingAutoPpReservation()
        _uiState.update {
            it.copy(
                isAutoPpTabOpen = false,
                autoPpStatus = "❌ Upload Failed",
                autoPpFilePath = "",
                resultStatus = "Auto PP: Failed ❌ (Retry)"
            )
        }
        _webCommands.tryEmit(WebCommand.CloseAutoPpTab)
        showToast("⚠️ PP আপলোড ব্যর্থ হয়েছে ($reason) — আবার চেষ্টা করুন")
    }

    fun onAutoPpCompleted() {
        if (!_uiState.value.isAutoPpTabOpen) return
        autoPpTimeoutJob?.cancel()
        autoPpTimeoutJob = null
        autoPpHeartbeatJob?.cancel()
        autoPpHeartbeatJob = null
        clearPendingAutoPpReservation()
        _uiState.update {
            it.copy(
                isAutoPpTabOpen = false,
                autoPpCompletedSeq = it.autoPpCompletedSeq + 1,
                autoPpStatus = "✅ Profile Photo Uploaded & Saved!",
                autoPpFilePath = "",
                resultStatus = "Auto PP: Uploaded ✅"
            )
        }
        refreshCustomPpFolderSummary()
        _webCommands.tryEmit(WebCommand.CloseAutoPpTab)
        _webCommands.tryEmit(WebCommand.ReloadMain)
        BackgroundPollingEngine.showAutoPpCompletedNotification(
            appContext,
            "Profile Picture Uploaded & Saved ✅"
        )
        showToast("🎉 Profile Picture Uploaded! ✅")
    }

    fun requestAutoPpNativeTap(xRatio: Float, yRatio: Float) {
        _webCommands.tryEmit(WebCommand.NativeTapAutoPp(xRatio, yRatio))
    }

    fun onBackOrReloadWeb() {
        _webCommands.tryEmit(WebCommand.GoBackMain)
    }

    fun onUidClick(cookies: String?) {
        checkCookiesForFirstUid(cookies)
        val lockedUid = _uiState.value.capturedUid
        val effectiveCookies = _uiState.value.capturedCookie.ifEmpty { getOptimizedCookieString(cookies ?: "") }
        var uid = lockedUid
        if (uid.isEmpty() && effectiveCookies.isNotEmpty()) {
            val matcher = Pattern.compile("c_user=(\\d+)").matcher(effectiveCookies)
            if (matcher.find()) uid = matcher.group(1) ?: ""
        }
        if (uid.isNotEmpty()) {
            copyToClipboard(appContext, "UID", uid, showToast = false)
            showToast("UID Copied: $uid")
        } else if (effectiveCookies.isEmpty()) {
            showToast("কোনো কুকিজ নেই")
        } else {
            showToast("UID পাওয়া যায়নি")
        }
    }

    fun onCookiesClick(cookies: String?) {
        checkCookiesForFirstUid(cookies)
        val effectiveCookies = _uiState.value.capturedCookie.ifEmpty { getOptimizedCookieString(cookies ?: "") }
        if (effectiveCookies.isNotEmpty()) {
            copyToClipboard(appContext, "Cookies", effectiveCookies, showToast = false)
            showToast("Cookies Copied!")
        } else {
            showToast("কোনো কুকিজ নেই!")
        }
    }

    fun onPassTap() {
        val pass = _uiState.value.savedPassword
        if (pass.isNotEmpty()) {
            copyToClipboard(appContext, "Password", pass, showToast = false)
            showToast("Password Copied!")
        } else {
            _uiState.update { it.copy(resultStatus = "⚠️ Pass Set করুন!") }
            showToast("⚠️ স্থায়ী পাসওয়ার্ড সেট করা নেই! দয়া করে পাসওয়ার্ড সেট করুন।")
            openDialog(ActiveDialog.PasswordManager)
        }
    }

    fun on2FaTabClick() {
        _uiState.update { it.copy(isTwoFaTabOpen = true) }
        _webCommands.tryEmit(WebCommand.OpenTwoFaTab(Z.FACEBOOK_2FA_URL))
        showToast("Opening 2FA Setup Tab...")
    }

    fun closeTwoFaTab() {
        _uiState.update { it.copy(isTwoFaTabOpen = false) }
        _webCommands.tryEmit(WebCommand.CloseTwoFaTab)
    }

    fun on2FaGenFromClipboard(clipText: String) {
        val cleanSecret = clipText.replace(Regex("[\\s\\-]"), "").trim().uppercase()
        if (cleanSecret.length >= 16) {
            try {
                val otpCode = TotpHelper.generateTOTP(cleanSecret)
                copyToClipboard(appContext, "2FA_CODE", otpCode, showToast = false)
                _uiState.update { it.copy(otpStatus = "2FA: $otpCode") }
                showToast("2FA: $otpCode")
            } catch (_: Exception) {
                showToast("Invalid 2FA Secret Key in clipboard")
            }
        } else {
            showToast("Copy a valid 2FA secret key first")
        }
    }

    fun onDeleteSessionClick() {
        cancelAllBgChecks()
        stopOtpPolling()
        stopMailModOtpPolling()
        uidCookieWatcherJob?.cancel()
        uidCookieWatcherJob = null
        autoPpTimeoutJob?.cancel()
        autoPpTimeoutJob = null
        autoPpHeartbeatJob?.cancel()
        autoPpHeartbeatJob = null
        val nextIdentity = DeviceIdentityManager.rotateIdentity(appContext)
        mobileUserAgent = nextIdentity.userAgent
        val state = _uiState.value
        val effectiveUa = when {
            state.isDesktopMode -> DESKTOP_UA
            state.currentUserAgent.isNotEmpty() -> state.currentUserAgent
            else -> nextIdentity.userAgent
        }
        _uiState.update {
            it.copy(
                isVerifyingNumber = false,
                isAllocatingNumber = false,
                isFbAutomationFlowActive = false,
                isTwoFaTabOpen = false,
                isAutoPpTabOpen = false,
                autoPpStatus = "Idle",
                autoPpFilePath = "",
                capturedUid = "",
                capturedCookie = "",
                capturedHasXs = false,
                resultStatus = "Device: ${nextIdentity.label} (${nextIdentity.deviceId.take(6)})",
                otpStatus = "OTP: -",
                currentDeviceId = nextIdentity.deviceId,
                currentDeviceLabel = nextIdentity.label
            )
        }
        _webCommands.tryEmit(WebCommand.ClearSession(effectiveUa))
        _webCommands.tryEmit(WebCommand.ApplyFbLocale(_uiState.value.fbLocale, reloadCurrent = false))
        showToast("🆔 New Device ID: ${nextIdentity.label} [${nextIdentity.deviceId.take(8)}]")
    }

    fun onGetManualClick() {
        val inputVal = _uiState.value.rangeInput.trim()
        if (inputVal.isEmpty()) {
            showToast("❌ অনুগ্রহ করে রেঞ্জ কোড লিখুন!")
            return
        }
        sp.edit().putString(KEY_PERSISTENT_RANGE, inputVal).apply()
        executeNumberAllocation(inputVal)
    }

    fun onRangeSelected(item: TerminalRangeItem) {
        sp.edit()
            .putString(KEY_PERSISTENT_RANGE, item.rid)
            .putString(KEY_SELECTED_RANGE, item.rid)
            .apply()
        _uiState.update {
            it.copy(
                rangeInput = item.rid,
                selectedRid = item.rid,
                activeDialog = ActiveDialog.None
            )
        }
        showToast("✅ Selected: ${item.rangeRaw}")
    }

    fun onRangeSearchQueryChange(query: String) {
        _uiState.update { it.copy(rangeSearchQuery = query) }
        applyRangeFilter()
    }

    fun loadRangesForTab(tabIndex: Int) {
        _uiState.update {
            it.copy(
                rangeTabIndex = tabIndex,
                isRangesLoading = true,
                rangeStatusText = "Fetching live data from API..."
            )
        }
        val apiKey = _uiState.value.rcApiKey.trim()
        val baseUrl = _uiState.value.rcBaseUrl.trim()

        if (apiKey.isEmpty()) {
            val fallback = listOf("22467", "26134", "22809", "23480", "6281", "1202", "44740", "88017").map {
                TerminalRangeItem("${it}XXX", it, tag = "Preset")
            }
            fullRangesForTab = fallback
            _uiState.update {
                it.copy(
                    isRangesLoading = false,
                    rangeBalanceText = "⚠️ API Key Not Set",
                    rangeStatusText = "⚠️ Set RC API Key from Menu for live traffic"
                )
            }
            applyRangeFilter()
            return
        }

        viewModelScope.launch {
            val candidates = getActiveBaseUrls()
            var res = com.example.data.RangeFetchResult(emptyList(), "No connection")
            for (url in candidates) {
                val candidateRes = RcApiClient.fetchRanges(url, apiKey, tabIndex)
                if (candidateRes.items.isNotEmpty()) {
                    res = candidateRes
                    _uiState.update { it.copy(rcBaseUrl = url) }
                    break
                } else {
                    res = candidateRes
                }
            }
            fullRangesForTab = res.items
            _uiState.update { it.copy(isRangesLoading = false) }
            if (res.items.isEmpty() && res.error.isNotEmpty()) {
                _uiState.update {
                    it.copy(
                        rangeItems = emptyList(),
                        rangeStatusText = "❌ ${res.error}"
                    )
                }
            } else {
                applyRangeFilter()
            }
        }
    }

    private fun refreshBalance() {
        val apiKey = _uiState.value.rcApiKey.trim()
        if (apiKey.isEmpty()) {
            _uiState.update { it.copy(rangeBalanceText = "⚠️ API Key Not Set") }
            return
        }
        viewModelScope.launch {
            val candidates = getActiveBaseUrls()
            for (url in candidates) {
                val bal: BalanceResult = RcApiClient.fetchBalance(url, apiKey)
                if (bal.success) {
                    _uiState.update {
                        it.copy(
                            rcBaseUrl = url,
                            rangeBalanceText = "💰 ${bal.balance} ${bal.currency} • ${bal.totalOtps} OTPs"
                        )
                    }
                    break
                }
            }
        }
    }

    private fun applyRangeFilter() {
        val q = _uiState.value.rangeSearchQuery.trim().lowercase()
        val filtered = if (q.isEmpty()) {
            fullRangesForTab
        } else {
            fullRangesForTab.filter {
                it.rangeRaw.lowercase().contains(q) ||
                    it.rid.lowercase().contains(q) ||
                    it.tag.lowercase().contains(q)
            }
        }
        val tabLabel = when (_uiState.value.rangeTabIndex) {
            0 -> "Hot FB"
            1 -> "Live Access"
            else -> "All FB"
        }
        val status = if (filtered.isEmpty()) {
            "No ranges found in $tabLabel"
        } else {
            "Showing ${filtered.size} $tabLabel ranges • Tap to select"
        }
        _uiState.update { it.copy(rangeItems = filtered, rangeStatusText = status) }
    }

    fun requestAutoNumberFromJs() {
        val state = _uiState.value
        if (state.isFbAutomationFlowActive && !state.isAllocatingNumber && !state.isVerifyingNumber) {
            val rangeStr = state.rangeInput.trim().ifEmpty { state.selectedRid.ifEmpty { "22467" } }
            executeNumberAllocation(rangeStr)
        }
    }

    private suspend fun allocateNumberWithFailover(apiKey: String, targetRid: String): Pair<NumberAllocResult, String> {
        val candidates = getActiveBaseUrls()
        var lastRes: NumberAllocResult = NumberAllocResult.Error("Connection error")
        var lastUrl = candidates.firstOrNull() ?: _uiState.value.rcBaseUrl
        for (url in candidates) {
            val res = RcApiClient.allocateNumber(url, apiKey, targetRid)
            if (res is NumberAllocResult.Success) {
                _uiState.update { it.copy(rcBaseUrl = url) }
                return res to url
            }
            lastRes = res
            lastUrl = url
        }
        return lastRes to lastUrl
    }

    private fun executeNumberAllocation(rangeStr: String) {
        val state = _uiState.value
        if (state.isAllocatingNumber || state.isVerifyingNumber) return

        val apiKey = state.rcApiKey.trim()
        if (apiKey.isEmpty()) {
            _uiState.update { it.copy(resultStatus = "Result: Set API Key!") }
            showToast("⚠️ অনুগ্রহ করে Menu থেকে RC API Key সেট করুন!")
            return
        }

        val targetRid = rangeStr.replace(Regex("X+$"), "").trim()
        if (targetRid.isEmpty()) {
            _uiState.update { it.copy(resultStatus = "Result: Invalid Range") }
            return
        }

        if (!state.isCheckEnabled) {
            // Single allocation without background verification
            _uiState.update {
                it.copy(isAllocatingNumber = true, resultStatus = "Result: Allocating...")
            }
            viewModelScope.launch {
                val (res, allocatedUrl) = allocateNumberWithFailover(apiKey, targetRid)
                when (res) {
                    is NumberAllocResult.Success -> handleDirectAssignedNumber(res.number, targetRid, allocatedUrl)
                    is NumberAllocResult.OutOfStock -> _uiState.update {
                        it.copy(isAllocatingNumber = false, resultStatus = "Result: ${res.message}")
                    }
                    is NumberAllocResult.Error -> _uiState.update {
                        it.copy(isAllocatingNumber = false, resultStatus = "Result: ${res.message}")
                    }
                }
            }
            return
        }

        // Concurrent 2x parallel number allocation & isolated browser verification
        cancelAllBgChecks()
        val mySession = allocSessionToken.incrementAndGet()
        sessionWinnerClaimed.set(false)
        _uiState.update {
            it.copy(
                isAllocatingNumber = true,
                isVerifyingNumber = true,
                slot0Number = "",
                slot0Status = "Allocating...",
                slot1Number = "",
                slot1Status = "Allocating...",
                resultStatus = "Checking (2x): Allocating..."
            )
        }

        startBgSlotAllocation(slotIndex = 0, session = mySession, baseUrl = state.rcBaseUrl, apiKey = apiKey, targetRid = targetRid)
        startBgSlotAllocation(slotIndex = 1, session = mySession, baseUrl = state.rcBaseUrl, apiKey = apiKey, targetRid = targetRid)
    }

    private fun startBgSlotAllocation(
        slotIndex: Int,
        session: Long,
        baseUrl: String,
        apiKey: String,
        targetRid: String
    ) {
        bgSlotJobs[slotIndex]?.cancel()
        bgSlotJobs[slotIndex] = viewModelScope.launch {
            if (allocSessionToken.get() != session || sessionWinnerClaimed.get()) return@launch
            updateSlotUi(slotIndex, "", "Allocating...")

            val (res, allocatedUrl) = allocateNumberWithFailover(apiKey, targetRid)
            when (res) {
                is NumberAllocResult.Success -> {
                    if (allocSessionToken.get() != session || sessionWinnerClaimed.get()) return@launch
                    val phoneNumber = res.number
                    currentTestingNumbers[slotIndex] = phoneNumber
                    currentTestingRids[slotIndex] = targetRid
                    currentSlotBaseUrls[slotIndex] = allocatedUrl
                    slotErrorRetries[slotIndex] = 0
                    updateSlotUi(slotIndex, phoneNumber, "Clearing & Loading...")
                    updateDualCheckingStatus()

                    bgSlotTimeoutJobs[slotIndex]?.cancel()
                    bgSlotTimeoutJobs[slotIndex] = viewModelScope.launch {
                        delay(15000L)
                        if (allocSessionToken.get() == session && !sessionWinnerClaimed.get() && currentTestingNumbers[slotIndex] == phoneNumber) {
                            handleBgVerificationResult(slotIndex, isFresh = false, number = phoneNumber)
                        }
                    }

                    _webCommands.tryEmit(WebCommand.ClearAndLoadBgCheck(slotIndex, Z.FACEBOOK_IDENTIFY_URL))
                }
                is NumberAllocResult.OutOfStock -> {
                    if (allocSessionToken.get() != session || sessionWinnerClaimed.get()) return@launch
                    currentTestingNumbers[slotIndex] = ""
                    updateSlotUi(slotIndex, "", res.message)
                    if (currentTestingNumbers[1 - slotIndex].isEmpty()) {
                        _uiState.update {
                            it.copy(
                                isAllocatingNumber = false,
                                isVerifyingNumber = false,
                                resultStatus = "Result: ${res.message}"
                            )
                        }
                    }
                }
                is NumberAllocResult.Error -> {
                    if (allocSessionToken.get() != session || sessionWinnerClaimed.get()) return@launch
                    currentTestingNumbers[slotIndex] = ""
                    updateSlotUi(slotIndex, "", res.message)
                    if (currentTestingNumbers[1 - slotIndex].isEmpty()) {
                        _uiState.update {
                            it.copy(
                                isAllocatingNumber = false,
                                isVerifyingNumber = false,
                                resultStatus = "Result: ${res.message}"
                            )
                        }
                    }
                }
            }
        }
    }

    private fun updateSlotUi(slotIndex: Int, number: String, status: String) {
        _uiState.update {
            if (slotIndex == 0) it.copy(slot0Number = number, slot0Status = status)
            else it.copy(slot1Number = number, slot1Status = status)
        }
    }

    private fun updateDualCheckingStatus() {
        val n0 = currentTestingNumbers[0]
        val n1 = currentTestingNumbers[1]
        val label = when {
            n0.isNotEmpty() && n1.isNotEmpty() -> "Checking 2x: +$n0 | +$n1"
            n0.isNotEmpty() -> "Checking [1]: +$n0..."
            n1.isNotEmpty() -> "Checking [2]: +$n1..."
            else -> "Checking (2x): Allocating..."
        }
        _uiState.update { it.copy(resultStatus = label) }
    }

    private fun handleDirectAssignedNumber(phoneNumber: String, rid: String, allocatedBaseUrl: String) {
        _uiState.update {
            it.copy(
                isAllocatingNumber = false,
                isVerifyingNumber = false,
                capturedUid = "",
                capturedCookie = "",
                capturedHasXs = false,
                resultStatus = "Number: +$phoneNumber (No Check)"
            )
        }
        showToast("✅ Number: +$phoneNumber")
        sp.edit().putString(KEY_LAST_ALLOCATED_NUMBER, phoneNumber).apply()
        OtpManager.addNumber(appContext, phoneNumber, rid)
        copyToClipboard(appContext, "FB_NUMBER", phoneNumber, showToast = false)
        viewModelScope.launch {
            injectNumberToWebView(phoneNumber)
            startOtpPolling(_uiState.value.rcApiKey, allocatedBaseUrl.ifEmpty { _uiState.value.rcBaseUrl }, phoneNumber)
        }
    }

    fun onBgPageFinished(slotIndex: Int) {
        if (slotIndex !in 0..1) return
        val num = currentTestingNumbers[slotIndex]
        if (_uiState.value.isVerifyingNumber && !sessionWinnerClaimed.get() && num.isNotEmpty()) {
            _webCommands.tryEmit(WebCommand.EvalBgJs(slotIndex, buildBgIdentifyScript(slotIndex, num)))
        }
    }

    fun onBgSubmitted(slotIndex: Int, phoneNumber: String) {
        if (slotIndex !in 0..1) return
        if (_uiState.value.isVerifyingNumber && !sessionWinnerClaimed.get() && currentTestingNumbers[slotIndex] == phoneNumber) {
            updateSlotUi(slotIndex, phoneNumber, "Checking FB...")
        }
    }

    fun handleBgSomethingWrong(slotIndex: Int, phoneNumber: String) {
        if (slotIndex !in 0..1) return
        if (!_uiState.value.isVerifyingNumber || sessionWinnerClaimed.get() || currentTestingNumbers[slotIndex] != phoneNumber) return

        val retries = slotErrorRetries[slotIndex]
        if (retries < 2) {
            slotErrorRetries[slotIndex] = retries + 1
            updateSlotUi(slotIndex, phoneNumber, "Resetting (${retries + 1})...")
            val session = allocSessionToken.get()
            bgSlotTimeoutJobs[slotIndex]?.cancel()
            bgSlotTimeoutJobs[slotIndex] = viewModelScope.launch {
                delay(15000L)
                if (allocSessionToken.get() == session && !sessionWinnerClaimed.get() && currentTestingNumbers[slotIndex] == phoneNumber) {
                    handleBgVerificationResult(slotIndex, isFresh = false, number = phoneNumber)
                }
            }
            _webCommands.tryEmit(WebCommand.ClearAndLoadBgCheck(slotIndex, Z.FACEBOOK_IDENTIFY_URL))
        } else {
            handleBgVerificationResult(slotIndex, isFresh = false, number = phoneNumber)
        }
    }

    fun handleBgVerificationResult(slotIndex: Int, isFresh: Boolean, number: String) {
        if (slotIndex !in 0..1) return
        if (!_uiState.value.isVerifyingNumber || number != currentTestingNumbers[slotIndex]) return

        bgSlotTimeoutJobs[slotIndex]?.cancel()

        if (isFresh) {
            if (!sessionWinnerClaimed.compareAndSet(false, true)) {
                return
            }
            val rid = currentTestingRids[slotIndex]
            val winningBaseUrl = currentSlotBaseUrls[slotIndex].ifEmpty { _uiState.value.rcBaseUrl }
            updateSlotUi(slotIndex, number, "Fresh ✅")
            cancelAllBgChecks()

            _uiState.update {
                it.copy(
                    isVerifyingNumber = false,
                    isAllocatingNumber = false,
                    capturedUid = "",
                    capturedCookie = "",
                    capturedHasXs = false,
                    resultStatus = "Number: +$number (Fresh)"
                )
            }
            showToast("✅ Browser ${slotIndex + 1} Fresh: +$number")
            sp.edit().putString(KEY_LAST_ALLOCATED_NUMBER, number).apply()
            OtpManager.addNumber(appContext, number, rid)
            copyToClipboard(appContext, "FB_NUMBER", number, showToast = false)
            viewModelScope.launch {
                injectNumberToWebView(number)
                startOtpPolling(_uiState.value.rcApiKey, winningBaseUrl, number)
            }
        } else {
            if (sessionWinnerClaimed.get()) return
            val session = allocSessionToken.get()
            val rid = currentTestingRids[slotIndex].ifEmpty {
                _uiState.value.rangeInput.trim().ifEmpty { "22467" }
            }
            currentTestingNumbers[slotIndex] = ""
            updateSlotUi(slotIndex, number, "Used ❌")
            _webCommands.tryEmit(WebCommand.StopBgCheck(slotIndex))
            _uiState.update { it.copy(resultStatus = "Used: +$number (Retrying Browser ${slotIndex + 1})...") }

            val state = _uiState.value
            bgSlotJobs[slotIndex]?.cancel()
            bgSlotJobs[slotIndex] = viewModelScope.launch {
                delay(250L)
                if (allocSessionToken.get() == session && !sessionWinnerClaimed.get()) {
                    startBgSlotAllocation(
                        slotIndex = slotIndex,
                        session = session,
                        baseUrl = state.rcBaseUrl,
                        apiKey = state.rcApiKey.trim(),
                        targetRid = rid
                    )
                }
            }
        }
    }

    private fun cancelAllBgChecks() {
        allocSessionToken.incrementAndGet()
        for (i in 0..1) {
            bgSlotJobs[i]?.cancel()
            bgSlotJobs[i] = null
            bgSlotTimeoutJobs[i]?.cancel()
            bgSlotTimeoutJobs[i] = null
            currentTestingNumbers[i] = ""
            currentTestingRids[i] = ""
            slotErrorRetries[i] = 0
        }
        _webCommands.tryEmit(WebCommand.StopAllBgChecks)
    }

    private fun injectNumberToWebView(finalNumber: String) {
        val injectScript = """
            (function() {
                var pInput = document.querySelector('input[name="reg_email__"]') || document.querySelector('input[type="tel"]');
                if (pInput) {
                    var setter = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, "value").set;
                    setter.call(pInput, "$finalNumber");
                    pInput.dispatchEvent(new Event('input', { bubbles: true }));
                    pInput.dispatchEvent(new Event('change', { bubbles: true }));
                    setTimeout(function() {
                        var subBtn = document.querySelector('button[type="submit"], input[type="submit"]');
                        if (subBtn) subBtn.click();
                    }, 200);
                }
            })();
        """.trimIndent()
        _webCommands.tryEmit(WebCommand.EvalMainJs(injectScript))
    }

    private fun startOtpPolling(apiKey: String, basePath: String, targetNumber: String) {
        BackgroundPollingEngine.startOtpPolling(appContext, basePath, apiKey, targetNumber)
    }

    private fun stopOtpPolling() {
        BackgroundPollingEngine.stopOtpPolling()
    }

    fun onMailRClick() {
        val mailsText = _uiState.value.mailModList
        if (mailsText.isEmpty()) {
            showToast("⚠️ Mail Mod সেট করা নেই! Menu থেকে Mail Mod যোগ করুন।")
            openDialog(ActiveDialog.MailMod)
            return
        }
        val lines = mailsText.trim().split("\n").map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return

        var currentIndex = sp.getInt(KEY_MAIL_MOD_INDEX, 0)
        if (currentIndex >= lines.size) currentIndex = 0
        val currentLine = lines[currentIndex]
        sp.edit()
            .putInt(KEY_MAIL_MOD_INDEX, currentIndex + 1)
            .putString(KEY_LAST_USED_MAIL_DETAILS, currentLine)
            .apply()

        val parts = currentLine.split("|")
        val email = parts.getOrNull(0)?.trim() ?: ""
        val password = parts.getOrNull(1)?.trim() ?: ""
        val refreshToken = parts.getOrNull(2)?.trim() ?: ""
        val clientId = parts.getOrNull(3)?.trim() ?: ""
        if (email.isEmpty()) return

        copyToClipboard(appContext, "Mail", email, showToast = false)
        _uiState.update { it.copy(otpStatus = "Mail: $email") }
        showToast("Mail Copied: $email")
        startMailModOtpPolling(email, password, refreshToken, clientId)
    }

    private fun startMailModOtpPolling(email: String, pass: String, rToken: String, cId: String) {
        val dvApiKey = _uiState.value.dongVanApiKey.ifEmpty { Z.DEFAULT_DONGVAN_API_KEY }
        BackgroundPollingEngine.startMailModOtpPolling(appContext, email, pass, rToken, cId, dvApiKey)
    }

    private fun stopMailModOtpPolling() {
        BackgroundPollingEngine.stopMailModOtpPolling()
    }

    fun handleTwoFaKeyExtracted(secretKey: String) {
        try {
            val cleanKey = secretKey.trim().uppercase()
            val rawForTotp = cleanKey.replace(Regex("[\\s\\-]"), "")
            val otpCode = TotpHelper.generateTOTP(rawForTotp)

            sp.edit().putString(KEY_LAST_2FA_SECRET, cleanKey).apply()
            _uiState.update { it.copy(last2FaSecret = cleanKey) }

            copyToClipboard(appContext, "2FA_SECRET", cleanKey, showToast = false)
            showToast("Key: $cleanKey\nCode: $otpCode")
            _webCommands.tryEmit(WebCommand.EvalTwoFaJs("window.generatedTotpCode = '$otpCode';"))
        } catch (_: Exception) {}
    }

    fun handleAuto2FaGeneration(secret: String) {
        try {
            val cleanSecret = secret.replace(Regex("[\\s\\-]"), "").trim().uppercase()
            val otpCode = TotpHelper.generateTOTP(cleanSecret)
            showToast("2FA Code: $otpCode")
            val script = """
                (function() {
                    var codeInputs = document.querySelectorAll('input[name="code"], input[id*="code"], input[type="text"], input[inputmode="numeric"]');
                    for(var i=0; i<codeInputs.length; i++) {
                        var inp = codeInputs[i];
                        if(inp.offsetWidth > 0 && inp.offsetHeight > 0) {
                            var setter = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, "value").set;
                            setter.call(inp, "$otpCode");
                            inp.dispatchEvent(new Event('input', { bubbles: true }));
                            inp.dispatchEvent(new Event('change', { bubbles: true }));
                            break;
                        }
                    }
                })();
            """.trimIndent()
            _webCommands.tryEmit(WebCommand.EvalMainJs(script))
        } catch (_: Exception) {}
    }

    fun onSaveSheetClick(rawCookies: String?) {
        checkCookiesForFirstUid(rawCookies)
        val cookies = _uiState.value.capturedCookie.ifEmpty { getOptimizedCookieString(rawCookies ?: "") }
        var uid = _uiState.value.capturedUid
        if (uid.isEmpty() && cookies.isNotEmpty()) {
            val matcher = Pattern.compile("c_user=(\\d+)").matcher(cookies)
            if (matcher.find()) uid = matcher.group(1) ?: ""
        }
        if (uid.isEmpty()) {
            showToast("UID পাওয়া যায়নি!")
            return
        }

        val existingData = _uiState.value.savedSheetData
        val rows = existingData.trim().split("\n").filter { it.isNotEmpty() }
        for (row in rows) {
            val parts = row.split(",")
            if (parts.isNotEmpty() && extractCleanUid(parts[0]) == uid) {
                showToast("⚠️ UID $uid ইতিমধ্যে সেভ করা আছে!")
                return
            }
        }

        val mode = _uiState.value.sheetModeType
        if (mode == 2 || mode == 4 || mode == 5 || mode == 6) {
            openDialog(ActiveDialog.TwoFaSavePrompt(uid = uid, cookies = cookies, mode = mode))
            return
        }

        val password = _uiState.value.savedPassword
        val safeCookie = "\"$cookies\""
        val lastMail = sp.getString(KEY_LAST_USED_MAIL_DETAILS, "") ?: ""
        val newRow = when (mode) {
            1 -> "$uid,$password,$safeCookie\n"
            3 -> "$uid,$password,$safeCookie,\"$lastMail\"\n"
            else -> "$uid,$password,$safeCookie\n"
        }
        appendSheetRow(newRow)
    }

    fun saveTwoFaPromptRow(uid: String, cookies: String, mode: Int, secretKey: String) {
        val cleanSecret = secretKey.trim()
        if (cleanSecret.isEmpty()) {
            showToast("2FA Secret Key দিন!")
            return
        }
        val password = _uiState.value.savedPassword
        val lastMail = sp.getString(KEY_LAST_USED_MAIL_DETAILS, "") ?: ""
        val newRow = when (mode) {
            2 -> "$uid,$password,$cleanSecret\n"
            4 -> "$uid,$password,\"$cookies\",$cleanSecret\n"
            5 -> "$uid,$password,$cleanSecret,\"$cookies\"\n"
            6 -> "$uid,$password,$cleanSecret,\"$lastMail\"\n"
            else -> "$uid,$password,\"$cookies\"\n"
        }
        appendSheetRow(newRow)
        dismissDialog()
    }

    private fun appendSheetRow(newRow: String) {
        val updated = _uiState.value.savedSheetData + newRow
        sp.edit().putString(KEY_SAVED_SHEET, updated).apply()
        _uiState.update { it.copy(savedSheetData = updated) }
        showToast("✅ শিটে সেভ হয়েছে! (View Sheet থেকে ডাউনলোড করতে পারবেন)")
    }

    fun clearSheetData() {
        sp.edit()
            .remove(KEY_SAVED_SHEET)
            .remove(KEY_UID_CHECK_STATUSES)
            .apply()
        _uiState.update { it.copy(savedSheetData = "", uidCheckStatuses = emptyMap()) }
        showToast("Cleared!")
    }

    fun extractCleanUid(rawCol: String): String {
        val stripped = rawCol.trim().replace("\"", "")
        return Regex("\\d{4,25}").find(stripped)?.value ?: stripped
    }

    private fun loadUidCheckStatuses(): Map<String, String> {
        val raw = sp.getString(KEY_UID_CHECK_STATUSES, "") ?: ""
        if (raw.isBlank()) return emptyMap()
        return try {
            val obj = org.json.JSONObject(raw)
            val map = LinkedHashMap<String, String>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = obj.optString(k)
                if (k.isNotBlank() && (v == "LIVE" || v == "DEAD")) {
                    map[k] = v
                }
            }
            map
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun saveUidCheckStatuses(map: Map<String, String>) {
        try {
            val obj = org.json.JSONObject()
            map.forEach { (k, v) -> obj.put(k, v) }
            sp.edit().putString(KEY_UID_CHECK_STATUSES, obj.toString()).apply()
        } catch (_: Exception) {}
    }

    fun startSheetUidCheck() {
        val rows = _uiState.value.savedSheetData.trim().split("\n").filter { it.isNotBlank() }
        val uids = rows.mapNotNull { row ->
            val col0 = row.split(",").firstOrNull().orEmpty()
            extractCleanUid(col0).takeIf { it.isNotBlank() && it.any(Char::isDigit) }
        }.distinct()

        if (uids.isEmpty()) {
            showToast("⚠️ শিটে কোনো UID নেই!")
            return
        }

        autoUidCheckCloseJob?.cancel()
        autoUidCheckCloseJob = viewModelScope.launch {
            delay(45_000L)
            if (_uiState.value.isUidCheckTabOpen) {
                _uiState.update {
                    it.copy(
                        isUidCheckTabOpen = false,
                        uidCheckStatusText = "Check timed out"
                    )
                }
                _webCommands.tryEmit(WebCommand.CloseUidCheckTab)
                showToast("⚠️ Live Check Timeout — আবার চেষ্টা করুন")
            }
        }
        val alreadyOpen = _uiState.value.isUidCheckTabOpen
        _uiState.update {
            it.copy(
                isUidCheckTabOpen = true,
                uidCheckSubmittedList = uids,
                uidCheckLiveCount = 0,
                uidCheckDeadCount = 0,
                uidCheckStatusText = "Checking ${uids.size} UIDs..."
            )
        }
        if (alreadyOpen) {
            _webCommands.tryEmit(WebCommand.OpenUidCheckTab(Z.DONGVAN_CHECK_UID_URL))
        }
        showToast("🔍 ${uids.size} টি UID ব্যাকগ্রাউন্ডে চেক হচ্ছে...")
    }

    fun closeUidCheckTab(reopenSheet: Boolean = false) {
        autoUidCheckCloseJob?.cancel()
        autoUidCheckCloseJob = null
        _uiState.update {
            it.copy(
                isUidCheckTabOpen = false,
                activeDialog = if (reopenSheet) ActiveDialog.SheetPreview else it.activeDialog
            )
        }
        _webCommands.tryEmit(WebCommand.CloseUidCheckTab)
    }

    fun onUidCheckPageFinished(url: String?) {
        if (!_uiState.value.isUidCheckTabOpen) return
        if (!url.isNullOrBlank() && url != "about:blank") {
            val uids = _uiState.value.uidCheckSubmittedList
            if (uids.isNotEmpty()) {
                _webCommands.tryEmit(WebCommand.EvalUidCheckJs(buildUidCheckAutomationScript(uids)))
            }
        }
    }

    fun onUidCheckProgress(statusText: String) {
        if (_uiState.value.isUidCheckTabOpen && statusText.isNotBlank()) {
            _uiState.update { it.copy(uidCheckStatusText = statusText) }
        }
    }

    fun onUidCheckResultsUpdated(liveRaw: String, deadRaw: String, isFinished: Boolean) {
        if (!_uiState.value.isUidCheckTabOpen) return
        val uidMatcher = Pattern.compile("\\b(\\d{4,25})\\b")

        fun parseUidSet(raw: String): Set<String> {
            val out = LinkedHashSet<String>()
            val m = uidMatcher.matcher(raw)
            while (m.find()) {
                m.group(1)?.let { out.add(it) }
            }
            return out
        }

        val liveSet = parseUidSet(liveRaw)
        val deadSet = parseUidSet(deadRaw)

        if (liveSet.isNotEmpty() || deadSet.isNotEmpty()) {
            val merged = LinkedHashMap(_uiState.value.uidCheckStatuses)
            liveSet.forEach { merged[it] = "LIVE" }
            deadSet.forEach { merged[it] = "DEAD" }
            saveUidCheckStatuses(merged)
            _uiState.update {
                it.copy(
                    uidCheckStatuses = merged,
                    uidCheckLiveCount = liveSet.size,
                    uidCheckDeadCount = deadSet.size,
                    uidCheckStatusText = if (isFinished) {
                        "✅ Done: ${liveSet.size} Live ✅ • ${deadSet.size} Dead ❌"
                    } else {
                        "Checking... ✅ ${liveSet.size} | ❌ ${deadSet.size}"
                    }
                )
            }
        } else if (isFinished) {
            _uiState.update { it.copy(uidCheckStatusText = "Completed (0 matched)") }
        }

        if (isFinished && (liveSet.isNotEmpty() || deadSet.isNotEmpty())) {
            autoUidCheckCloseJob?.cancel()
            autoUidCheckCloseJob = viewModelScope.launch {
                delay(500L)
                if (_uiState.value.isUidCheckTabOpen) {
                    closeUidCheckTab(reopenSheet = false)
                    showToast("✅ Check Done: ${liveSet.size} Live ✅ | ${deadSet.size} Dead ❌")
                }
            }
        }
    }

    private fun buildUidCheckAutomationScript(uids: List<String>): String {
        val joinedUids = org.json.JSONObject.quote(uids.joinToString("\n"))
        val totalUids = uids.size
        return """
            (function() {
                try {
                    Object.defineProperty(document, 'hidden', { get: function() { return false; }, configurable: true });
                    Object.defineProperty(document, 'visibilityState', { get: function() { return 'visible'; }, configurable: true });
                    document.hasFocus = function() { return true; };
                } catch (e) {}

                if (window.rcUidCheckerRunning) return;
                window.rcUidCheckerRunning = true;

                var uidPayload = $joinedUids;
                var totalExpected = $totalUids;
                var submitted = false;
                var clickedCheck = false;
                var checkClickTime = 0;
                var lastSig = '';
                var stableTicks = 0;
                var finishedReported = false;

                function reportStatus(msg) {
                    if (window.UidCheckBridge && typeof window.UidCheckBridge.onStatus === 'function') {
                        window.UidCheckBridge.onStatus(msg);
                    }
                }

                function reportResults(liveStr, deadStr, isDone) {
                    if (window.UidCheckBridge && typeof window.UidCheckBridge.onResults === 'function') {
                        window.UidCheckBridge.onResults(liveStr, deadStr, !!isDone);
                    }
                }

                function setNativeVal(el, val) {
                    var proto = el.tagName === 'TEXTAREA' ? window.HTMLTextAreaElement.prototype : window.HTMLInputElement.prototype;
                    var setter = Object.getOwnPropertyDescriptor(proto, 'value')?.set || Object.getOwnPropertyDescriptor(Object.getPrototypeOf(el), 'value')?.set;
                    if (setter) setter.call(el, val); else el.value = val;
                    el.dispatchEvent(new Event('input', { bubbles: true }));
                    el.dispatchEvent(new Event('change', { bubbles: true }));
                    el.dispatchEvent(new KeyboardEvent('keyup', { bubbles: true }));
                }

                function getVisibleTextareas() {
                    var list = Array.prototype.slice.call(document.querySelectorAll('textarea'));
                    var vis = list.filter(function(el) {
                        var r = el.getBoundingClientRect();
                        return r.width > 40 && r.height > 20;
                    });
                    vis.sort(function(a, b) {
                        return a.getBoundingClientRect().top - b.getBoundingClientRect().top;
                    });
                    return vis;
                }

                function findCloneTextarea(vis) {
                    for (var i = 0; i < vis.length; i++) {
                        var id = (vis[i].id || '').toLowerCase();
                        var name = (vis[i].name || '').toLowerCase();
                        var ph = (vis[i].placeholder || '').toLowerCase();
                        if ((id.indexOf('clone') !== -1 || name.indexOf('clone') !== -1 || id.indexOf('input') !== -1 || id.indexOf('list') !== -1 || ph.indexOf('uid') !== -1) && !vis[i].readOnly) {
                            return vis[i];
                        }
                    }
                    for (var j = 0; j < vis.length; j++) {
                        if (!vis[j].readOnly && !vis[j].disabled) return vis[j];
                    }
                    return vis[0] || null;
                }

                function findResultBoxes(vis) {
                    var liveBox = null;
                    var dieBox = null;
                    var all = document.querySelectorAll('textarea, pre, div[id*="live"], div[id*="die"], div[id*="dead"], #list_live, #list_die');
                    for (var i = 0; i < all.length; i++) {
                        var el = all[i];
                        var tag = (el.tagName || '').toLowerCase();
                        var key = ((el.id || '') + ' ' + (el.name || '') + ' ' + (el.className || '')).toLowerCase();
                        if (!liveBox && (key.indexOf('live') !== -1) && (tag === 'textarea' || tag === 'pre' || el.innerText !== undefined)) {
                            if (el.getBoundingClientRect().height >= 35) liveBox = el;
                        }
                        if (!dieBox && (key.indexOf('die') !== -1 || key.indexOf('dead') !== -1) && (tag === 'textarea' || tag === 'pre' || el.innerText !== undefined)) {
                            if (el.getBoundingClientRect().height >= 20) dieBox = el;
                        }
                    }
                    if (!liveBox && vis.length >= 2) liveBox = vis[1];
                    if (!dieBox && vis.length >= 3) dieBox = vis[2];
                    return { liveBox: liveBox, dieBox: dieBox };
                }

                function extractBoxText(el) {
                    if (!el) return '';
                    return (el.value !== undefined && el.value !== null) ? String(el.value) : String(el.innerText || el.textContent || '');
                }

                function countUniqueUids(txt) {
                    var matches = txt.match(/\b\d{4,25}\b/g);
                    if (!matches) return [];
                    var seen = {};
                    var out = [];
                    for (var i = 0; i < matches.length; i++) {
                        if (!seen[matches[i]]) {
                            seen[matches[i]] = true;
                            out.push(matches[i]);
                        }
                    }
                    return out;
                }

                function findCheckButton() {
                    var btns = document.querySelectorAll('button, input[type="button"], input[type="submit"], a.btn, div[role="button"]');
                    for (var i = 0; i < btns.length; i++) {
                        var b = btns[i];
                        var r = b.getBoundingClientRect();
                        if (r.width <= 0 || r.height <= 0) continue;
                        var txt = (b.innerText || b.value || b.textContent || '').trim();
                        if (/check\s*live/i.test(txt)) return b;
                    }
                    for (var j = 0; j < btns.length; j++) {
                        var b2 = btns[j];
                        var r2 = b2.getBoundingClientRect();
                        if (r2.width <= 0 || r2.height <= 0) continue;
                        var txt2 = (b2.innerText || b2.value || b2.textContent || '').trim();
                        if (/^check$/i.test(txt2)) return b2;
                    }
                    return null;
                }

                var loopTimer = setInterval(function() {
                    if (finishedReported) {
                        clearInterval(loopTimer);
                        return;
                    }
                    var vis = getVisibleTextareas();
                    if (!submitted) {
                        var cloneBox = findCloneTextarea(vis);
                        if (cloneBox) {
                            submitted = true;
                            setNativeVal(cloneBox, uidPayload);
                            reportStatus('Pasted ' + totalExpected + ' UIDs • Starting Check...');
                            setTimeout(function() {
                                var btn = findCheckButton();
                                if (btn) {
                                    clickedCheck = true;
                                    checkClickTime = Date.now();
                                    btn.click();
                                    reportStatus('Checking ' + totalExpected + ' UIDs on DongVan...');
                                }
                            }, 450);
                        }
                        return;
                    }

                    if (!clickedCheck) {
                        var btnRetry = findCheckButton();
                        if (btnRetry && !btnRetry.disabled) {
                            clickedCheck = true;
                            checkClickTime = Date.now();
                            btnRetry.click();
                            reportStatus('Checking ' + totalExpected + ' UIDs on DongVan...');
                        }
                        return;
                    }

                    var boxes = findResultBoxes(vis);
                    var liveUids = countUniqueUids(extractBoxText(boxes.liveBox));
                    var deadUids = countUniqueUids(extractBoxText(boxes.dieBox));
                    var totalFound = liveUids.length + deadUids.length;
                    var sig = liveUids.join(',') + '|' + deadUids.join(',');

                    if (sig !== lastSig) {
                        lastSig = sig;
                        stableTicks = 0;
                        reportResults(liveUids.join(','), deadUids.join(','), false);
                    } else if (totalFound > 0) {
                        stableTicks++;
                    }

                    var activeBtn = findCheckButton();
                    var btnBusy = activeBtn && (activeBtn.disabled || /loading|checking|waiting|\.\.\./i.test((activeBtn.innerText || activeBtn.textContent || '')));

                    if ((totalFound >= totalExpected && totalExpected > 0) ||
                        (totalFound > 0 && !btnBusy && stableTicks >= 7 && (Date.now() - checkClickTime) > 2500)) {
                        finishedReported = true;
                        reportResults(liveUids.join(','), deadUids.join(','), true);
                        clearInterval(loopTimer);
                    }
                }, 350);
            })();
        """.trimIndent()
    }

    fun exportSheetCsv() {
        val data = _uiState.value.savedSheetData
        if (data.trim().isEmpty()) {
            showToast("⚠️ শিটে কোনো ডাটা নেই!")
            return
        }
        _webCommands.tryEmit(WebCommand.ExportCsv(data))
    }

    fun copyAllSheetExcelFormat() {
        val sheetData = _uiState.value.savedSheetData
        if (sheetData.trim().isEmpty()) {
            showToast("কোনো ডাটা নেই!")
            return
        }
        val rows = sheetData.trim().split("\n").filter { it.isNotEmpty() }
        val formattedSheetData = rows.joinToString("\n") { row ->
            val parts = mutableListOf<String>()
            var inQuotes = false
            val currentField = StringBuilder()
            for (i in row.indices) {
                val c = row[i]
                if (c == '"') {
                    inQuotes = !inQuotes
                    currentField.append(c)
                } else if (c == ',' && !inQuotes) {
                    parts.add(currentField.toString().trim())
                    currentField.clear()
                } else {
                    currentField.append(c)
                }
            }
            parts.add(currentField.toString().trim())
            parts.joinToString("\t")
        }
        copyToClipboard(appContext, "ALL_ACCOUNTS_EXCEL", formattedSheetData, showToast = false)
        showToast("✅ Copied for Excel/Google Sheets!")
    }

    fun onMainWebPageFinished(url: String?) {
        val isRegPage = url != null && (
            url.contains(Z.FB_LIMITED_REG_PATH) ||
                url.contains(Z.FB_REG_PATH) ||
                url.contains("mreg") ||
                url.contains("r.php") ||
                url.contains("/registration")
            )
        if (isRegPage || (_uiState.value.isFbAutomationFlowActive && url != null && url.contains(Z.FB_DOMAIN))) {
            _webCommands.tryEmit(WebCommand.EvalMainJs(buildFbAutomationScript()))
        }
    }

    fun onTwoFaPageFinished() {
        _webCommands.tryEmit(WebCommand.EvalTwoFaJs(buildTwoFaAutomationScript()))
    }

    private fun buildAutoPpAutomationScript(isFileReady: Boolean = true): String {
        val initialReady = if (isFileReady) "true" else "false"
        return """
            (function() {
                // Keep page visibility spoofed active so React / timers never freeze when app is backgrounded
                try {
                    Object.defineProperty(document, 'hidden', { get: function() { return false; }, configurable: true });
                    Object.defineProperty(document, 'visibilityState', { get: function() { return 'visible'; }, configurable: true });
                    document.hasFocus = function() { return true; };
                } catch (e) {}

                window.autoPpFileReady = $initialReady || !!window.autoPpFileReady;

                if (window.autoPpRunnerActive) {
                    if (typeof window.autoPpPulse === 'function') window.autoPpPulse();
                    return;
                }
                window.autoPpRunnerActive = true;

                var startMs = Date.now();
                var step = {
                    clickedAvatar: false,
                    avatarTryAt: 0,
                    avatarRetries: 0,
                    clickedChoose: false,
                    chooseTryAt: 0,
                    chooseRetries: 0,
                    triggeredUpload: false,
                    uploadTryAt: 0,
                    uploadRetries: 0,
                    fileChosenAt: 0,
                    saveSeenAt: 0,
                    clickedSave: false,
                    saveWaitAt: 0,
                    saveRetries: 0,
                    dialogClosedCount: 0,
                    done: false
                };

                function report(msg) {
                    if (window.AutoPpBridge && typeof window.AutoPpBridge.onStatus === 'function') {
                        window.AutoPpBridge.onStatus(msg);
                    }
                }

                function failUpload(reason) {
                    if (step.done) return;
                    step.done = true;
                    if (window.AutoPpBridge && typeof window.AutoPpBridge.onFailed === 'function') {
                        window.AutoPpBridge.onFailed(reason || 'Upload failed');
                    }
                }

                function getBtnText(el) {
                    if (!el) return '';
                    var direct = (el.innerText || el.textContent || el.value || el.getAttribute('aria-label') || '').trim();
                    if (direct) return direct;
                    var childAria = el.querySelector ? el.querySelector('[aria-label]') : null;
                    return childAria ? (childAria.getAttribute('aria-label') || '').trim() : '';
                }

                function getElAria(el) {
                    if (!el) return '';
                    var own = (el.getAttribute('aria-label') || '').trim();
                    var child = el.querySelector ? el.querySelector('[aria-label]') : null;
                    var childTxt = child ? (child.getAttribute('aria-label') || '').trim() : '';
                    return (own + ' ' + childTxt).trim();
                }

                function isVisible(el) {
                    if (!el) return false;
                    try {
                        var cs = window.getComputedStyle ? window.getComputedStyle(el) : null;
                        if (cs && (cs.display === 'none' || cs.visibility === 'hidden' || cs.opacity === '0')) return false;
                    } catch (e) {}
                    var rect = el.getBoundingClientRect ? el.getBoundingClientRect() : null;
                    return !!(rect && rect.width > 0 && rect.height > 0);
                }

                function isEnabled(el) {
                    return el && !el.disabled && el.getAttribute('aria-disabled') !== 'true';
                }

                function dispatchDomClick(el) {
                    if (!el) return;
                    try {
                        var rect = el.getBoundingClientRect();
                        var cx = rect.left + rect.width / 2;
                        var cy = rect.top + rect.height / 2;
                        var opts = { bubbles: true, cancelable: true, view: window, clientX: cx, clientY: cy };
                        if (typeof PointerEvent === 'function') {
                            el.dispatchEvent(new PointerEvent('pointerdown', opts));
                        }
                        el.dispatchEvent(new MouseEvent('mousedown', opts));
                        if (typeof PointerEvent === 'function') {
                            el.dispatchEvent(new PointerEvent('pointerup', opts));
                        }
                        el.dispatchEvent(new MouseEvent('mouseup', opts));
                    } catch (e) {}
                    try { el.click(); } catch (e) {}
                }

                function tapElement(el, preferNativeTap) {
                    if (!el) return;
                    try {
                        var preRect = el.getBoundingClientRect();
                        var preVh = window.innerHeight || document.documentElement.clientHeight || 800;
                        if (preRect.top < 10 || preRect.bottom > preVh - 10) {
                            el.scrollIntoView({ behavior: 'instant', block: 'center', inline: 'center' });
                        }
                    } catch (e) {}
                    if (preferNativeTap && window.AutoPpBridge && typeof window.AutoPpBridge.tapAtRatio === 'function') {
                        var rect = el.getBoundingClientRect();
                        var vv = window.visualViewport;
                        var vLeft = vv ? vv.pageLeft : window.scrollX;
                        var vTop = vv ? vv.pageTop : window.scrollY;
                        var vw = vv ? vv.width : (window.innerWidth || document.documentElement.clientWidth || 1);
                        var vh = vv ? vv.height : (window.innerHeight || document.documentElement.clientHeight || 1);
                        var docX = rect.left + window.scrollX + rect.width / 2;
                        var docY = rect.top + window.scrollY + rect.height / 2;
                        var xRatio = (docX - vLeft) / vw;
                        var yRatio = (docY - vTop) / vh;
                        if (xRatio > 0.01 && xRatio < 0.99 && yRatio > 0.01 && yRatio < 0.99) {
                            window.AutoPpBridge.tapAtRatio(xRatio, yRatio);
                            return;
                        }
                    }
                    dispatchDomClick(el);
                }

                // Multilingual Save patterns (all 54 Facebook locales)
                var SAVE_RE = /^(Save|Save photo|Save picture|Save changes|Done|সেভ করুন|সংরক্ষণ করুন|সেভ|পরিবর্তন সেভ করুন|সম্পন্ন|सहेजें|सेव करें|बदलाव सहेजें|Simpan|Simpan foto|Selesai|حفظ|حفظ الصورة|حفظ التغييرات|Guardar|Guardar foto|Listo|Enregistrer|Enregistrer la photo|Terminé|Salvar|Salvar foto|Concluir|Speichern|Foto speichern|Fertig|Salva|Salva foto|Fine|Kaydet|Fotoğrafı kaydet|Bitti|Lưu|Lưu ảnh|Xong|บันทึก|บันทึกรูปภาพ|เสร็จสิ้น|Simpan gambar|I-save|I-save ang larawan|Tapos na|Сохранить|Сохранить фото|Готово|Зберегти|Зберегти світлину|মহفوظ|محفوظ کریں|تصویر محفوظ کریں|ذخیره|ذخیره عکس|बचत गर्नुहोस्|फोटो बचत गर्नुहोस्|सुरक्षित करा|சேமி|படத்தைச் சேமி|సేవ్ చేయి|ફોટો સાચવો|સાચવો|ਰੱਖਿਅਤ ਕਰੋ|ಫೋಟೋ ಉಳಿಸಿ|ಉಳಿಸಿ|സംരക്ഷിക്കുക|සුරකින්න|သိမ်းဆည်းရန်|រក្សាទុក|保存|儲存|儲存相片|完成|保存する|저장|사진 저장|Zapisz|Zapisz zdjęcie|Opslaan|Foto opslaan|Spara|Lagre|Gem|Tallenna|Uložit|Mentés|Salvează|Αποθήκευση|שמור|Hifadhi|Ajiye|አስቀምጥ|Stoor)$/i;

                // Multilingual Upload Photo patterns (matches optional '+' prefix & all 54 locales)
                var UPLOAD_RE = /(upload(\s+a)?\s*(photo|picture)|upload from device|^\+?\s*upload$|ছবি আপলোড|ফটো আপলোড|ডিভাইস থেকে আপলোড|फ़ोटो अपलोड|तस्वीर अपलोड|unggah foto|muat naik foto|تحميل صورة|تحميل الصورة|subir foto|cargar foto|importer une photo|ajouter une photo|télécharger une photo|carregar foto|enviar foto|foto hochladen|bild hochladen|carica foto|fotoğraf yükle|tải ảnh lên|อัปโหลดรูป|อัปโหลดภาพ|mag-upload ng larawan|загрузить фото|завантажити світлину|завантажити фото|تصویر اپ لوڈ|بارگذاری عکس|آپلود عکس|फोटो अपलोड|புகைப்படத்தைப் பதிவேற்றவும்|புகைப்படம் பதிவேற்று|ఫోటోను అప్‌లోడ్|ફોટો અપલોડ|ਫੋਟੋ ਅੱਪਲੋਡ|ಫೋಟೋ ಅಪ್‌ಲೋಡ್|ഫോട്ടോ അപ്‌ലോಡ್|ඡායාරූපය උඩුගත|ဓာတ်ပုံတင်|ផ្ទុករូបភាពឡើង|上传照片|上傳相片|上載相片|写真をアップロード|사진 업로드|prześlij zdjęcie|dodaj zdjęcie|foto uploaden|ladda upp foto|last opp bilde|upload billede|overfør billede|lataa kuva|nahrát fotku|nahrát fotografii|fénykép feltöltése|încarcă o fotografie|μεταφόρτωση φωτογραφίας|העלאת תמונה|pakia picha|loda hoto|ፎቶ ስቀል|laai foto op)/i;

                // Multilingual Choose Profile Picture patterns (all 54 Facebook locales)
                var CHOOSE_PP_RE = /(Choose profile picture|Select profile picture|Update profile picture|Add profile picture|Add a profile picture|Change profile picture|Edit profile picture|Choose from photos|Select photo|প্রোফাইল ছবি বাছাই করুন|প্রোফাইল ছবি বেছে নিন|প্রোফাইল ছবি পরিবর্তন করুন|প্রোফাইল ছবি আপডেট করুন|প্রোফাইল ছবি যোগ করুন|প্রোফাইল পিকচার পরিবর্তন করুন|प्रोफ़ाइल फ़ोटो चुनें|प्रोफ़ाइल फ़ोटो अपडेट करें|प्रोफ़ाइल चित्र बदलें|Pilih foto profil|Pilih gambar profil|Kemas kini gambar profil|اختيار صورة الملف الشخصي|اختر صورة الملف الشخصي|تحديث صورة الملف الشخصي|Elegir foto de perfil|Cambiar foto de perfil|Actualizar foto de perfil|Choisir une photo de profil|Mettre à jour la photo de profil|Selecionar foto do perfil|Escolher foto do perfil|Atualizar foto do perfil|Profilbild auswählen|Profilbild ändern|Profilbild aktualisieren|Scegli immagine del profilo|Seleziona immagine del profilo|Profil fotoğrafı seç|Profil fotoğrafını güncelle|Chọn ảnh đại diện|Cập nhật ảnh đại diện|เลือกรูปโปรไฟล์|อัปเดตรูปโปรไฟล์|Pumili ng larawan sa profile|Выбрать фото профиля|Обновить фото профиля|Вибрати світлину профілю|Оновити світлину профілю|پروفائل تصویر منتخب کریں|پروفائل تصویر تبدیل کریں|انتخاب تصویر پروفایل|به‌روزرسانی تصویر پروفایل|प्रोफाइल तस्बिर छान्नुहोस्|प्रोफाइल फोटो निवडा|சுயவிவரப் படத்தைத் தேர்ந்தெடு|ప్రొఫైల్ చిత్రాన్ని ఎంచుకోండి|પ્રોફાઇલ ચિત્ર પસંદ કરો|ਪ੍ਰੋફਾਈਲ ਤਸਵੀਰ ਚੁਣੋ|ಪ್ರೊಫೈల్ ಚಿತ್ರ ಆಯ್ಕೆಮಾಡಿ|പ്രൊఫൈൽ ചിത്രം തിരഞ്ഞെടുക്കുക|පැතිකඩ පින්තූරය තෝරන්න|ပရိုဖိုင်ပုံ ရွေးချယ်ရန်|ជ្រើសរើសរូបភាពប្រវត្តិរូប|选择头像|更換大頭貼照|選擇大頭貼照|プロフィール写真を選択|프로필 사진 선택|Wybierz zdjęcie profilowe|Profielfoto kiezen|Välj profilbild|Velg profilbilde|Vælg profilbillede|Valitse profiilikuva|Vybrat profilový obrázek|Profilkép kiválasztása|Alege poza de profil|Επιλογή φωτογραφίας προφίλ|בחר תמונת פרופיל|Chagua picha ya wasifu|Zaɓi hoton bayanan martaba|የመገለጫ ፎቶ ይምረጡ|Kies profielfoto)/i;

                var VIEW_SKIP_RE = /(see profile|view profile|প্রোফাইল ছবি দেখুন|देखें|lihat foto|عرض صورة|ver foto|voir la photo|ansehen|visualizar|vedi|gör|xem|ดู|tingnan|посмотреть|переглянути|دیکھیں|مشاهده|हेर्नुहोस्|पहा|பார்|చూడు|જુઓ|ਵੇਖੋ|ನೋಡಿ|കാണുക|බලන්න|ကြည့်|មើល|查看|檢視|見る|보기|zobacz|bekijk|visa|se profilbilde|se profilbillede|näytä|zobrazit|megtekintés|vezi|προβολή|הצג|tazama|duba|ተመልከት|bekyk)/i;

                var CLOSE_OR_CANCEL_RE = /^(close|cancel|skip|back|not now|বাতিল|বন্ধ করুন|রদ|रद्द|batal|tutup|إلغاء|إغلاق|cancelar|cerrar|annuler|fermer|abbrechen|schließen|annulla|chiudi|iptal|kapat|hủy|đóng|ยกเลิก|ปิด|kanselahin|отмена|закрыть|скасувати|منسوخ|لغو|रद्द गर्नुहोस्|ரத்து|రద్దు|રદ કરો|ਰੱਦ ਕਰੋ|ರದ್ದು|റദ്ദാക്കുക|අවලංගු|ပယ်ဖျက်|បោះបង់|取消|關閉|关闭|キャンセル|閉じる|취소|닫기|anuluj|annuleren|avbryt|lukk|annuller|peruuta|zrušit|mégse|anulare|άκυρο|ביטול|ghairi|soke|ሰርዝ|kanselleer)$/i;

                var COVER_SKIP_RE = /(cover photo|cover picture|add cover|edit cover|কভার ছবি|কভার ফটো|कवर फ़ोटो)/i;
                var UPLOAD_SKIP_RE = /(use avatar|create avatar|add frame|suggested photos|take photo|অ্যাভাটার|ফ্রেম)/i;

                var AVATAR_ARIA_RE = /(profile picture|profile photo|update profile|add a profile|add profile|change profile|edit profile|profile avatar|profile image|প্রোফাইল ছবি|প্রোফাইল পিকচার|प्रोफ़ाइल फ़ोटो|प्रोफ़ाइल चित्र|foto profil|gambar profil|صورة الملف الشخصي|foto del perfil|foto de perfil|photo de profil|profilbild|immagine del profilo|profil fotoğrafı|ảnh đại diện|รูปโปรไฟล์|larawan sa profile|фото профиля|світлина профілю|پروفائل تصویر|تصویر پروفایل|प्रोफाइल तस्बिर|प्रोफाइल फोटो|சுயவிவரப் படம்|ప్రొఫైల్ చిత్రం|પ્રોફાઇલ ચિત્ર|ਪ੍ਰੋਫਾਈਲ ਤਸਵੀਰ|ಪ್ರೊફೈಲ್ ಚಿತ್ರ|പ്രൊഫൈൽ ചിത്രം|පැතිකඩ පින්තූරය|ပရိုဖိုင်ပုံ|រូបភាពប្រវត្តិរូប|头像|大頭貼|プロフィール写真|프로필 사진|zdjęcie profilowe|profielfoto|profilbilde|profilbillede|profiilikuva|profilový obrázek|profilkép|poză de profil|φωτογραφία προφίλ|תמונת פרופיל|picha ya wasifu|hoton bayanan martaba|የመገለጫ ፎቶ)/i;

                var UPLOAD_ERROR_RE = /(something went wrong|couldn't upload|could not upload|unable to upload|error uploading|try again|invalid photo|আপলোড করা যায়নি|সমস্যা হয়েছে|ব্যর্থ|त्रुटि)/i;

                function isPrimaryAccentBtn(el) {
                    try {
                        var cs = window.getComputedStyle(el);
                        var bg = cs ? cs.backgroundColor : '';
                        var m = bg.match(/rgba?\((\d+),\s*(\d+),\s*(\d+)/i);
                        if (m) {
                            var r = parseInt(m[1], 10), g = parseInt(m[2], 10), b = parseInt(m[3], 10);
                            if (b > 170 && b > r + 40) return true;
                        }
                    } catch (e) {}
                    return false;
                }

                function dialogHasPreviewImage(dialog) {
                    if (!dialog) return false;
                    if (dialog.querySelector('img[src^="blob:"], img[src^="data:"], canvas, [role="slider"], input[type="range"]')) return true;
                    var imgs = dialog.querySelectorAll('img');
                    for (var i = 0; i < imgs.length; i++) {
                        var r = imgs[i].getBoundingClientRect();
                        if (r.width >= 120 && r.height >= 120) return true;
                    }
                    return false;
                }

                function getVisibleDialogs() {
                    var all = document.querySelectorAll('div[role="dialog"], [role="alertdialog"], [aria-modal="true"]');
                    var out = [];
                    for (var i = 0; i < all.length; i++) {
                        var d = all[i];
                        if (!isVisible(d)) continue;
                        var r = d.getBoundingClientRect();
                        if (r.width >= 180 && r.height >= 100) {
                            out.push(d);
                        }
                    }
                    return out;
                }

                function isPpDialog(d) {
                    if (!d) return false;
                    if (d.querySelector('input[type="file"]')) return true;
                    if (dialogHasPreviewImage(d)) return true;
                    var btns = d.querySelectorAll('div[role="button"], button, label, h1, h2, [role="heading"]');
                    for (var i = 0; i < btns.length; i++) {
                        var t = getBtnText(btns[i]);
                        if (!t) continue;
                        if (UPLOAD_RE.test(t) || SAVE_RE.test(t) || CHOOSE_PP_RE.test(t)) return true;
                    }
                    return false;
                }

                function findPpDialog(dialogs) {
                    for (var i = dialogs.length - 1; i >= 0; i--) {
                        if (isPpDialog(dialogs[i])) return dialogs[i];
                    }
                    return null;
                }

                function findSaveButtonStructural(dialog) {
                    if (!dialog) return null;
                    var dRect = dialog.getBoundingClientRect();
                    var btns = dialog.querySelectorAll('div[role="button"], button');
                    var bestPrimary = null;
                    var bestBottom = null;
                    var bestScore = -1;
                    for (var i = 0; i < btns.length; i++) {
                        var b = btns[i];
                        if (!isVisible(b) || !isEnabled(b)) continue;
                        var txt = getBtnText(b);
                        if (CLOSE_OR_CANCEL_RE.test(txt)) continue;
                        if (SAVE_RE.test(txt)) return b;
                        var r = b.getBoundingClientRect();
                        if (r.width < 56 || r.height < 28) continue;
                        if (r.top >= dRect.top + dRect.height * 0.62) {
                            var score = (isPrimaryAccentBtn(b) ? 1000 : 0) + r.top + r.left;
                            if (isPrimaryAccentBtn(b)) {
                                if (score > bestScore) { bestScore = score; bestPrimary = b; }
                            } else if (!bestBottom || r.left > bestBottom.getBoundingClientRect().left) {
                                bestBottom = b;
                            }
                        }
                    }
                    return bestPrimary || bestBottom;
                }

                function findUploadButtonStructural(dialog) {
                    if (!dialog) return null;
                    var dRect = dialog.getBoundingClientRect();
                    var btns = dialog.querySelectorAll('div[role="button"], button, label, a[role="button"]');
                    var candidates = [];
                    for (var i = 0; i < btns.length; i++) {
                        var b = btns[i];
                        if (!isVisible(b) || !isEnabled(b)) continue;
                        var txt = getBtnText(b);
                        if (CLOSE_OR_CANCEL_RE.test(txt) || UPLOAD_SKIP_RE.test(txt)) continue;
                        var r = b.getBoundingClientRect();
                        if (r.width <= 48 && r.height <= 48 && r.top < dRect.top + 80) continue;
                        if (r.width >= 80 && r.height >= 28 && r.top < dRect.bottom - 20) {
                            if (UPLOAD_RE.test(txt)) return b;
                            if (isPrimaryAccentBtn(b) || b.querySelector('i, svg')) {
                                candidates.push({ el: b, primary: isPrimaryAccentBtn(b), top: r.top });
                            }
                        }
                    }
                    if (candidates.length > 0) {
                        candidates.sort(function(a, b) {
                            if (a.primary !== b.primary) return a.primary ? -1 : 1;
                            return a.top - b.top;
                        });
                        return candidates[0].el;
                    }
                    return null;
                }

                function findAvatarStructural() {
                    var btns = document.querySelectorAll('[role="main"] [role="button"], [role="main"] button, [role="main"] a[href*="profile"], [role="main"] [aria-label]');
                    if (!btns || btns.length === 0) {
                        btns = document.querySelectorAll('[role="button"], button, a[href*="profile"], [aria-label]');
                    }
                    var best = null;
                    var bestScore = -9999;
                    var vw = window.innerWidth || document.documentElement.clientWidth || 1000;
                    for (var i = 0; i < btns.length; i++) {
                        var el = btns[i];
                        if (!isVisible(el)) continue;
                        var aria = getElAria(el);
                        if (COVER_SKIP_RE.test(aria)) continue;
                        var r = el.getBoundingClientRect();
                        if (r.top < 45 || r.top > 1050) continue;
                        if (AVATAR_ARIA_RE.test(aria)) {
                            if (r.width >= 28 && r.width <= 250 && r.height >= 28 && r.height <= 250) {
                                var ariaScore = 1000 + (r.width >= 90 ? 200 : 0) - r.top;
                                if (ariaScore > bestScore) {
                                    bestScore = ariaScore;
                                    best = el;
                                }
                                continue;
                            }
                        }
                        if (r.width >= 96 && r.width <= 230 && r.height >= 96 && r.height <= 230) {
                            if (el.querySelector('svg, image, img')) {
                                var bigScore = 600 - r.top;
                                if (bigScore > bestScore) {
                                    bestScore = bigScore;
                                    best = el;
                                }
                            }
                        } else if (r.width >= 30 && r.width <= 60 && r.height >= 30 && r.height <= 60 && r.top >= 120 && r.top <= 620 && r.left < vw * 0.65) {
                            if (el.querySelector('i, svg')) {
                                var camScore = 300 - r.top;
                                if (camScore > bestScore) {
                                    bestScore = camScore;
                                    best = el;
                                }
                            }
                        }
                    }
                    return best;
                }

                var isRunningStep = false;
                function autoPpLoop() {
                    if (step.done || isRunningStep) return;
                    isRunningStep = true;
                    try {
                        var now = Date.now();

                        if (window.autoPpFileChosen && step.fileChosenAt === 0) {
                            step.fileChosenAt = now;
                        }

                        // Check login gate
                        var loginPass = document.querySelector('input[name="pass"], input#pass');
                        var loginEmail = document.querySelector('input[name="email"], input#email');
                        if ((loginPass && loginEmail && isVisible(loginPass)) ||
                            window.location.href.indexOf('/login') !== -1) {
                            report("LOGIN_REQUIRED");
                            return;
                        }

                        var visibleDialogs = getVisibleDialogs();
                        var ppDialog = findPpDialog(visibleDialogs);

                        // Dismiss cookie consent or non-PP blocking modals if present
                        if (!ppDialog && visibleDialogs.length > 0) {
                            for (var dIdx = 0; dIdx < visibleDialogs.length; dIdx++) {
                                var modalBtns = visibleDialogs[dIdx].querySelectorAll('button, div[role="button"]');
                                for (var c = 0; c < modalBtns.length; c++) {
                                    var cTxt = getBtnText(modalBtns[c]);
                                    if (isVisible(modalBtns[c]) && isEnabled(modalBtns[c]) &&
                                        /(allow all cookies|accept all|allow essential|accept cookies|সব কুকি অনুমোদন|सभी कुकीज़|izinkan semua cookie|السماح بملفات|permitir todas|autoriser tous|alle cookies|accetta tutti|aceitar todos|not now|এখন না)/i.test(cTxt)) {
                                        dispatchDomClick(modalBtns[c]);
                                        return;
                                    }
                                }
                            }
                        }

                        // Step 5: Verify REAL Save completion (never fake success on timeout!)
                        if (step.clickedSave) {
                            if (ppDialog) {
                                step.dialogClosedCount = 0;
                                var dAlert = ppDialog.querySelector('[role="alert"]');
                                var dAlertTxt = dAlert ? getBtnText(dAlert) : '';
                                if (dAlertTxt && UPLOAD_ERROR_RE.test(dAlertTxt)) {
                                    failUpload('Facebook rejected photo');
                                    return;
                                }
                                var stillSpinning = !!ppDialog.querySelector('[role="progressbar"], [aria-busy="true"]');
                                var waitElapsed = now - step.saveWaitAt;
                                if (!stillSpinning && waitElapsed >= 2500 * (step.saveRetries + 1) && step.saveRetries < 3) {
                                    var retrySave = findSaveButtonStructural(ppDialog);
                                    if (retrySave) {
                                        step.saveRetries++;
                                        dispatchDomClick(retrySave);
                                        if (step.saveRetries > 1) tapElement(retrySave, true);
                                    }
                                }
                                if (waitElapsed > 35000) {
                                    failUpload('Save did not finish');
                                }
                                return;
                            }

                            var pageAlert = document.querySelector('[role="alert"]');
                            var pageAlertTxt = pageAlert ? getBtnText(pageAlert) : '';
                            if (pageAlertTxt && UPLOAD_ERROR_RE.test(pageAlertTxt) && isVisible(pageAlert)) {
                                failUpload('Upload error on page');
                                return;
                            }

                            step.dialogClosedCount++;
                            if (step.dialogClosedCount >= 3 && window.autoPpFileChosen) {
                                step.done = true;
                                report("Profile Picture Upload Completed!");
                                if (window.AutoPpBridge && typeof window.AutoPpBridge.onCompleted === 'function') {
                                    window.AutoPpBridge.onCompleted();
                                }
                            }
                            return;
                        }

                        // Step 4: Look for Save button ONLY after file chooser actually supplied the photo
                        if (window.autoPpFileChosen) {
                            if (ppDialog) {
                                var isUploading = !!ppDialog.querySelector('[role="progressbar"], [aria-busy="true"]');
                                if (isUploading) {
                                    return;
                                }
                                var saveBtn = null;
                                var saveCandidates = ppDialog.querySelectorAll('div[role="button"], button');
                                for (var i = 0; i < saveCandidates.length; i++) {
                                    var sBtn = saveCandidates[i];
                                    var sTxt = getBtnText(sBtn);
                                    if (isVisible(sBtn) && isEnabled(sBtn) && SAVE_RE.test(sTxt)) {
                                        saveBtn = sBtn;
                                        break;
                                    }
                                }
                                if (!saveBtn && (now - step.fileChosenAt) >= 1800 && dialogHasPreviewImage(ppDialog)) {
                                    saveBtn = findSaveButtonStructural(ppDialog);
                                }
                                if (saveBtn) {
                                    if (step.saveSeenAt === 0) {
                                        step.saveSeenAt = now;
                                        report("Saving Profile Picture...");
                                        return;
                                    }
                                    if (now - step.saveSeenAt >= 200) {
                                        step.clickedSave = true;
                                        step.saveWaitAt = now;
                                        report("Saving Profile Picture...");
                                        dispatchDomClick(saveBtn);
                                    }
                                    return;
                                }
                            }
                            if ((now - step.fileChosenAt) > 30000) {
                                failUpload('Save button not found');
                                return;
                            }
                        }

                        // Retry upload trigger if file chooser wasn't called yet
                        if (step.triggeredUpload && !window.autoPpFileChosen && (now - step.uploadTryAt) >= 2000 && step.uploadRetries < 8) {
                            step.triggeredUpload = false;
                            step.uploadRetries++;
                        }

                        // Step 3: Inside Profile Picture dialog ONLY, native-tap Upload photo
                        if (ppDialog && !step.triggeredUpload && !window.autoPpFileChosen) {
                            if (!window.autoPpFileReady) {
                                return;
                            }
                            var uploadBtns = ppDialog.querySelectorAll('div[role="button"], button, label, a[role="button"]');
                            for (var u = 0; u < uploadBtns.length; u++) {
                                var ub = uploadBtns[u];
                                if (!isVisible(ub) || !isEnabled(ub)) continue;
                                var uTxt = getBtnText(ub);
                                if (uTxt.length > 0 && uTxt.length < 64 && !CLOSE_OR_CANCEL_RE.test(uTxt) && !UPLOAD_SKIP_RE.test(uTxt) && UPLOAD_RE.test(uTxt)) {
                                    step.triggeredUpload = true;
                                    step.uploadTryAt = now;
                                    report("Auto Uploading Photo...");
                                    tapElement(ub, true);
                                    return;
                                }
                            }

                            var structUpload = findUploadButtonStructural(ppDialog);
                            if (structUpload) {
                                step.triggeredUpload = true;
                                step.uploadTryAt = now;
                                report("Auto Uploading Photo...");
                                tapElement(structUpload, true);
                                return;
                            }
                        }

                        // Retry Choose menu item if dialog didn't appear
                        if (step.clickedChoose && !ppDialog && !window.autoPpFileChosen && (now - step.chooseTryAt) >= 1800 && step.chooseRetries < 6) {
                            step.clickedChoose = false;
                            step.chooseRetries++;
                        }

                        // Step 2: Click "Choose profile picture" / "Update profile picture" from the open menu
                        var openMenu = document.querySelector('[role="menu"]');
                        if (openMenu && isVisible(openMenu) && !step.clickedChoose && !ppDialog) {
                            var menuItems = openMenu.querySelectorAll('div[role="menuitem"], a[role="menuitem"], div[role="button"], a');
                            for (var m = 0; m < menuItems.length; m++) {
                                var mi = menuItems[m];
                                var mTxt = getBtnText(mi);
                                if (isVisible(mi) && isEnabled(mi) && mTxt.length > 0 && mTxt.length < 70 &&
                                    !VIEW_SKIP_RE.test(mTxt) && !COVER_SKIP_RE.test(mTxt) &&
                                    (CHOOSE_PP_RE.test(mTxt) || UPLOAD_RE.test(mTxt))) {
                                    step.clickedChoose = true;
                                    step.chooseTryAt = now;
                                    report("Selecting Choose Profile Picture...");
                                    var isDirectUpload = UPLOAD_RE.test(mTxt);
                                    if (isDirectUpload || step.chooseRetries > 0) {
                                        tapElement(mi, true);
                                    } else {
                                        dispatchDomClick(mi);
                                    }
                                    return;
                                }
                            }

                            var popupItems = openMenu.querySelectorAll('[role="menuitem"], [role="button"], a');
                            for (var p = 0; p < popupItems.length; p++) {
                                var pi = popupItems[p];
                                if (!isVisible(pi) || !isEnabled(pi)) continue;
                                var pTxt = getBtnText(pi);
                                if (VIEW_SKIP_RE.test(pTxt) || CLOSE_OR_CANCEL_RE.test(pTxt) || COVER_SKIP_RE.test(pTxt)) continue;
                                step.clickedChoose = true;
                                step.chooseTryAt = now;
                                report("Selecting Choose Profile Picture...");
                                if (step.chooseRetries > 0) {
                                    tapElement(pi, true);
                                } else {
                                    dispatchDomClick(pi);
                                }
                                return;
                            }
                        }

                        // Retry Avatar click ONLY if neither menu nor dialog opened yet
                        if (step.clickedAvatar && (!openMenu || !isVisible(openMenu)) && !step.clickedChoose && !ppDialog && (now - step.avatarTryAt) >= 2200 && step.avatarRetries < 6) {
                            step.clickedAvatar = false;
                            step.avatarRetries++;
                        }

                        // Step 1: On Profile page, click profile avatar / camera icon
                        if (!step.clickedAvatar && (!openMenu || !isVisible(openMenu)) && !ppDialog) {
                            var avatarTarget = findAvatarStructural();
                            if (isVisible(avatarTarget)) {
                                step.clickedAvatar = true;
                                step.avatarTryAt = now;
                                report("Opening Profile Picture Picker...");
                                if (step.avatarRetries > 0) {
                                    tapElement(avatarTarget, true);
                                } else {
                                    dispatchDomClick(avatarTarget);
                                }
                                return;
                            }
                        }

                        if ((now - startMs) > 75000 && !step.clickedSave) {
                            if (!step.clickedAvatar) {
                                failUpload('Avatar not found');
                            } else if (!ppDialog && !step.clickedChoose) {
                                failUpload('Picker menu not found');
                            } else if (!window.autoPpFileChosen) {
                                failUpload('Upload button timeout');
                            } else {
                                failUpload('Profile picker timeout');
                            }
                        }
                    } finally {
                        isRunningStep = false;
                    }
                }

                window.autoPpPulse = autoPpLoop;

                if (window.MutationObserver && document.body) {
                    var obsScheduled = false;
                    var obs = new MutationObserver(function() {
                        if (step.done || obsScheduled) return;
                        obsScheduled = true;
                        setTimeout(function() {
                            obsScheduled = false;
                            autoPpLoop();
                        }, 90);
                    });
                    obs.observe(document.body, { childList: true, subtree: true });
                }

                setInterval(autoPpLoop, 220);
                setTimeout(autoPpLoop, 150);
            })();
        """.trimIndent()
    }

    private fun getNextNameFromStore(preferredGender: String): Triple<String, String, String> {
        val targetGender = if (preferredGender.equals("female", ignoreCase = true)) "female" else "male"
        val customNamesStr = _uiState.value.customNamesList
        if (customNamesStr.trim().isNotEmpty()) {
            val allLines = customNamesStr.trim().split("\n").map { it.trim() }.filter { it.isNotEmpty() }
            if (allLines.isNotEmpty()) {
                val matchingLines = allLines.filter { line ->
                    val parts = if (line.contains("|")) line.split("|") else line.split(" ")
                    val g = parts.getOrNull(2)?.trim()?.lowercase().orEmpty()
                    if (targetGender == "female") g.startsWith("f") else g.startsWith("m")
                }
                val pool = if (matchingLines.isNotEmpty()) matchingLines else allLines
                var currentIndex = sp.getInt(KEY_NAME_INDEX, 0)
                if (currentIndex >= pool.size) currentIndex = 0
                val line = pool[currentIndex]
                sp.edit().putInt(KEY_NAME_INDEX, currentIndex + 1).apply()

                val parts = if (line.contains("|")) line.split("|") else line.split(" ")
                val fName = parts.getOrNull(0)?.trim() ?: if (targetGender == "female") "Mary" else "David"
                val lName = parts.getOrNull(1)?.trim() ?: if (targetGender == "female") "Miller" else "Smith"
                return Triple(fName, lName, targetGender)
            }
        }

        val filteredDefaults = defaultNameList.filter { line ->
            val g = line.split("|").getOrNull(2)?.trim()?.lowercase().orEmpty()
            if (targetGender == "female") g.startsWith("f") else g.startsWith("m")
        }.ifEmpty { defaultNameList }

        var currentIndex = sp.getInt(KEY_NAME_INDEX, 0)
        if (currentIndex >= filteredDefaults.size) currentIndex = 0
        val line = filteredDefaults[currentIndex]
        sp.edit().putInt(KEY_NAME_INDEX, currentIndex + 1).apply()

        val parts = if (line.contains("|")) line.split("|") else line.split(" ")
        val fName = parts.getOrNull(0)?.trim() ?: if (targetGender == "female") "Mary" else "David"
        val lName = parts.getOrNull(1)?.trim() ?: if (targetGender == "female") "Miller" else "Smith"
        return Triple(fName, lName, targetGender)
    }

    private fun getOptimizedCookieString(rawCookies: String): String {
        if (rawCookies.isEmpty()) return ""
        val cookiesList = rawCookies.split(";").map { it.trim() }.filter { it.isNotEmpty() }
        val sortedCookies = cookiesList.sortedWith { c1, c2 ->
            getCookiePriority(c1).compareTo(getCookiePriority(c2))
        }
        return sortedCookies.joinToString("; ")
    }

    private fun getCookiePriority(cookie: String): Int {
        val name = cookie.substringBefore("=").trim().lowercase()
        return when {
            name.contains("datr") -> 1
            name.contains("c_user") -> 2
            name.contains("xs") -> 3
            name.contains("sb") -> 4
            name.contains("fr") -> 5
            else -> 10
        }
    }

    internal fun buildFbAutomationScript(): String {
        val random = Random()
        val selectedGender = if (_uiState.value.autoCreateGender.equals("female", ignoreCase = true)) "female" else "male"
        val (fName, lName, genderType) = getNextNameFromStore(selectedGender)
        val genderValue = if (genderType == "female") "1" else "2"
        val birthYear = 1996 + random.nextInt(8)
        val birthMonth = 1 + random.nextInt(12)
        val birthDay = 1 + random.nextInt(28)
        val savedPass = _uiState.value.savedPassword
        val speed = _uiState.value.speedMultiplier.toDouble()

        val dynamicSpeedInterval = (120.0 / speed).toInt().coerceIn(30, 2000)
        val stepClickDelay = (60.0 / speed).toInt().coerceIn(10, 1500)

        return """
            (function() {
                if (window.fbAutoRunnerStarted) return;
                window.fbAutoRunnerStarted = true;

                function setVal(element, value) {
                    var valueSetter = Object.getOwnPropertyDescriptor(element, 'value')?.set || Object.getOwnPropertyDescriptor(Object.getPrototypeOf(element), 'value')?.set;
                    if (valueSetter) valueSetter.call(element, value); else element.value = value;
                    element.dispatchEvent(new Event('input', { bubbles: true }));
                    element.dispatchEvent(new Event('change', { bubbles: true }));
                }

                // Multilingual Next / Sign Up / Continue keywords covering all Facebook supported languages
                var positiveWords = [
                    'next', 'sign up', 'continue', 'get started', 'create',
                    'পরবর্তী', 'সাইন আপ', 'চালিয়ে যান', 'এগিয়ে যান',
                    'आगे', 'साइन अप', 'जारी रखें',
                    'lanjut', 'lanjutkan', 'daftar', 'berikutnya',
                    'siguiente', 'registrarte', 'continuar',
                    'suivant', 's’inscrire', 's\'inscrire', 'continuer',
                    'avançar', 'avancar', 'cadastre-se', 'cadastrar', 'continuar',
                    'weiter', 'registrieren', 'fortfahren',
                    'avanti', 'iscriviti', 'continua',
                    'ileri', 'kaydol', 'devam',
                    'tiếp', 'đăng ký', 'tiếp tục',
                    'ถัดไป', 'สมัคร', 'ดำเนินการต่อ',
                    'التالي', 'تسجيل', 'متابعة', 'إنشاء',
                    'далее', 'регистрация', 'продолжить',
                    'далі', 'реєстрація',
                    'seterusnya', 'daftar',
                    'susunod', 'mag-sign up', 'magpatuloy',
                    '次へ', '登録', '次へ進む',
                    '다음', '가입', '계속',
                    '下一步', '註冊', '注册', '继续', '繼續',
                    'آگے', 'سائن اپ', 'جاری رکھیں',
                    'بعدی', 'ثبت نام', 'ادامه',
                    'अर्को', 'साइन अप',
                    'पुढे', 'नोंदणी',
                    'அடுத்து', 'பதிவு',
                    'తదుపరి', 'సైన్ అప్',
                    'આગળ', 'સાઇન અપ',
                    'ਅੱਗੇ', 'ਸਾਈਨ ਅੱਪ',
                    'ಮುಂದೆ', 'ಸೈನ್ ಅಪ್',
                    'അടുത്തത്', 'സൈൻ അപ്പ്',
                    'ඉදිරියට', 'ලියාපදිංਚි',
                    'ရှေ့သို့', 'बनाएं',
                    'dalej', 'zarejestruj', 'volgende', 'nästa', 'neste', 'næste', 'seuraava', 'další', 'tovább', 'înainte', 'επόμενο'
                ];

                var negativeWords = ['log in', 'login', 'already have', 'back', 'cancel', 'লগ ইন', 'ফিরে যান', 'বাতিল', 'masuk', 'kembali', 'iniciar sesión', 'volver', 'se connecter', 'retour', 'entrar', 'voltar', 'anmelden', 'zurück', 'accedi', 'giriş', 'geri', 'đăng nhập', 'เข้าสู่ระบบ', 'تسجيل الدخول', 'войти', 'назад'];

                function triggerNext() {
                    var selectors = [
                        'button[type="submit"]',
                        'input[type="submit"]',
                        'button[name="submit"]',
                        'button[name="websubmit"]',
                        'button[data-sigil*="submit"]',
                        'button[data-sigil*="next"]',
                        'div[role="button"][data-sigil*="next"]',
                        'button[class*="submit"]',
                        'button[class*="next"]',
                        'div[role="button"]'
                    ];
                    var fallbackSubmit = null;
                    for (var s = 0; s < selectors.length; s++) {
                        var buttons = document.querySelectorAll(selectors[s]);
                        for (var i = 0; i < buttons.length; i++) {
                            var b = buttons[i];
                            if (b.offsetWidth > 0 && b.offsetHeight > 0 && !b.disabled) {
                                var text = (b.innerText || b.value || b.getAttribute('aria-label') || '').trim().toLowerCase();
                                var isNeg = negativeWords.some(function(w) { return text.includes(w); });
                                if (isNeg) continue;
                                var isPos = positiveWords.some(function(w) { return text.includes(w); });
                                if (isPos) {
                                    b.click();
                                    return true;
                                }
                                if (!fallbackSubmit && (b.type === 'submit' || b.tagName === 'BUTTON' || b.getAttribute('data-sigil'))) {
                                    fallbackSubmit = b;
                                }
                            }
                        }
                    }
                    if (fallbackSubmit) {
                        fallbackSubmit.click();
                        return true;
                    }
                    return false;
                }

                var done = { name: false, birthday: false, phoneReq: false, phoneNext: false, gender: false, pass: false };

                function stepRunner() {
                    var phoneInputTarget = document.querySelector('input[name="reg_email__"]') || document.querySelector('input[type="tel"]');
                    if (phoneInputTarget && !document.getElementById('rc_phone_secure_overlay')) {
                        var parentDiv = phoneInputTarget.closest('div[role="group"]') || phoneInputTarget.parentElement;
                        if (parentDiv) {
                            parentDiv.style.position = 'relative';
                            var overlay = document.createElement('div');
                            overlay.id = 'rc_phone_secure_overlay';
                            overlay.style.position = 'absolute';
                            overlay.style.top = '0';
                            overlay.style.left = '0';
                            overlay.style.width = '100%';
                            overlay.style.height = '100%';
                            overlay.style.backgroundColor = '#111827';
                            overlay.style.color = '#38BDF8';
                            overlay.style.zIndex = '99999';
                            overlay.style.display = 'flex';
                            overlay.style.flexDirection = 'column';
                            overlay.style.alignItems = 'center';
                            overlay.style.justifyContent = 'center';
                            overlay.style.borderRadius = '8px';
                            overlay.style.fontWeight = 'bold';
                            overlay.style.fontSize = '13px';
                            overlay.innerHTML = '⚡ Auto Securing Phone Number...<br><span style="font-size:11px; color:#94A3B8; font-weight:normal;">🔒 Manual input is disabled</span>';
                            parentDiv.appendChild(overlay);
                        }
                    }

                    var fNameInput = document.querySelector('input[name="firstname"]') || document.querySelector('input[name="first_name"]');
                    var lNameInput = document.querySelector('input[name="lastname"]') || document.querySelector('input[name="last_name"]');
                    if (fNameInput && lNameInput && fNameInput.offsetWidth > 0 && !done.name) {
                        done.name = true;
                        setVal(fNameInput, "$fName"); setVal(lNameInput, "$lName");
                        setTimeout(function() { triggerNext(); }, $stepClickDelay);
                        return;
                    }

                    var year = document.querySelector('select[name="birthday_year"]') || document.querySelector('#year');
                    var month = document.querySelector('select[name="birthday_month"]') || document.querySelector('#month');
                    var day = document.querySelector('select[name="birthday_day"]') || document.querySelector('#day');
                    if (year && year.offsetWidth > 0 && !done.birthday) {
                        done.birthday = true;
                        year.value = '$birthYear'; month.value = '$birthMonth'; day.value = '$birthDay';
                        year.dispatchEvent(new Event('change', { bubbles: true }));
                        month.dispatchEvent(new Event('change', { bubbles: true }));
                        day.dispatchEvent(new Event('change', { bubbles: true }));
                        setTimeout(function() { triggerNext(); }, $stepClickDelay);
                        return;
                    }

                    var phoneInput = document.querySelector('input[name="reg_email__"]') || document.querySelector('input[type="tel"]');
                    if (phoneInput && phoneInput.offsetWidth > 0) {
                        if (phoneInput.value.length < 5 && !done.phoneReq) {
                            done.phoneReq = true;
                            if (window.AndroidBridge) window.AndroidBridge.requestAutoNumber();
                        } else if (phoneInput.value.length >= 6 && !done.phoneNext) {
                            done.phoneNext = true;
                            setTimeout(function() { triggerNext(); }, $stepClickDelay);
                        }
                        return;
                    }

                    if (!done.gender) {
                        var genderRadio = document.querySelector('input[name="sex"][value="$genderValue"]');
                        var genderLabel = genderRadio ? (genderRadio.closest('label') || genderRadio.parentElement) : null;
                        var isRadioAreaVisible = genderRadio && (
                            (genderRadio.offsetWidth > 0 && genderRadio.offsetHeight > 0) ||
                            (genderLabel && genderLabel.offsetWidth > 0 && genderLabel.offsetHeight > 0)
                        );
                        if (isRadioAreaVisible) {
                            done.gender = true;
                            if (genderLabel && genderLabel !== genderRadio) {
                                try { genderLabel.click(); } catch (e) {}
                            }
                            try { genderRadio.click(); } catch (e) {}
                            genderRadio.checked = true;
                            genderRadio.dispatchEvent(new Event('input', { bubbles: true }));
                            genderRadio.dispatchEvent(new Event('change', { bubbles: true }));
                            setTimeout(function() { triggerNext(); }, $stepClickDelay);
                            return;
                        }
                        var roleRadios = document.querySelectorAll('div[role="radio"], [role="radiogroup"] [role="button"]');
                        if (roleRadios && roleRadios.length >= 2) {
                            var femaleRe = /^(female|woman|নারী|মহিলা|স্ত্রী|महिला|स्त्री|perempuan|wanita|أنثى|mujer|femme|feminino|weiblich|donna|kadın|nữ|ผู้หญิง|babae|женский|жіноча|خاتون|زن|महिला|பெண்|మహిళ|સ્ત્રી|ਔਰਤ|ಮಹಿಳೆ|സ്ത്രീ|ස්ත්‍රී|အမျိုးသမီး|ស្រី|女|女性|여|여성|kobieta|vrouw|kvinna|kvinne|kvinde|nainen|žena|nő|femeie|γυναίκα|נקבה|mwanamke|mace|ሴት|vroulik)$/i;
                            var maleRe = /^(male|man|পুরুষ|ছেলে|पुरुष|laki-laki|pria|lelaki|ذكر|hombre|homme|masculino|männlich|uomo|erkek|nam|ผู้ชาย|lalaki|мужской|чоловіча|مرد|पुरुष|ஆண்|పురుషుడు|પુરુષ|ਪੁਰਸ਼|ಪುರುಷ|പുരുഷൻ|පුරුෂ|အမျိုးသား|ប្រុស|男|男性|남|남성|mężczyzna|man|mand|mies|muž|férfi|bărbat|άνδρας|זכר|mwanamume|namiji|ወንድ|manlik)$/i;
                            var targetRe = ("$genderType" === "female") ? femaleRe : maleRe;
                            var hasFemale = false, hasMale = false, matchedRoleEl = null;
                            for (var rIdx = 0; rIdx < roleRadios.length; rIdx++) {
                                var rr = roleRadios[rIdx];
                                if (rr.offsetWidth <= 0 && rr.offsetHeight <= 0) continue;
                                var rTxt = (rr.innerText || rr.getAttribute('aria-label') || '').trim();
                                if (femaleRe.test(rTxt)) hasFemale = true;
                                if (maleRe.test(rTxt)) hasMale = true;
                                if (targetRe.test(rTxt)) matchedRoleEl = rr;
                            }
                            if (hasFemale && hasMale && matchedRoleEl) {
                                done.gender = true;
                                try { matchedRoleEl.click(); } catch (e) {}
                                matchedRoleEl.dispatchEvent(new Event('change', { bubbles: true }));
                                setTimeout(function() { triggerNext(); }, $stepClickDelay);
                                return;
                            }
                        }
                    }

                    var passInput = document.querySelector('input[type="password"]') || document.querySelector('input[name="reg_passwd__"]');
                    if (passInput && passInput.offsetWidth > 0 && !done.pass) {
                        var p = "$savedPass";
                        if (!p || p.trim() === "") {
                            if (window.AndroidBridge && !window.passAlertTriggered) {
                                window.passAlertTriggered = true;
                                window.AndroidBridge.notifyMissingPassword();
                            }
                            return;
                        }
                        if (passInput.value.length === 0) {
                            done.pass = true;
                            setVal(passInput, p);
                            setTimeout(function() { triggerNext(); }, $stepClickDelay);
                        }
                        return;
                    }
                }

                setInterval(stepRunner, $dynamicSpeedInterval);
                stepRunner();
            })();
        """.trimIndent()
    }

    private fun buildBgIdentifyScript(slotIndex: Int, phoneNumber: String): String {
        return """
            (function() {
                var exactNotFound = "the phone number or email address that you've entered doesn't match an account.";
                var partialNotFound = "doesn't match an account";
                var otherNotFound = "no search results";

                function setVal(el, val) {
                    var setter = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value')?.set ||
                        Object.getOwnPropertyDescriptor(Object.getPrototypeOf(el), 'value')?.set;
                    if (setter) setter.call(el, val); else el.value = val;
                    el.dispatchEvent(new Event('input', { bubbles: true }));
                    el.dispatchEvent(new Event('change', { bubbles: true }));
                }

                function checkStatus() {
                    var bodyText = document.body ? (document.body.innerText || '').toLowerCase() : '';
                    if (bodyText.indexOf("something went wrong") !== -1 ||
                        bodyText.indexOf("sorry, something went wrong") !== -1 ||
                        bodyText.indexOf("please try again later") !== -1) {
                        if (window.BgCheckBridge && !window.bgReported) {
                            window.bgReported = true;
                            window.BgCheckBridge.onSomethingWrong($slotIndex, "$phoneNumber");
                        }
                        return true;
                    }

                    var errBox = document.querySelector('#login_identify_search_error_msg, div[role="alert"]');
                    var errText = errBox ? (errBox.innerText || '').toLowerCase() : '';
                    if (bodyText.indexOf(exactNotFound) !== -1 ||
                        bodyText.indexOf(partialNotFound) !== -1 ||
                        bodyText.indexOf(otherNotFound) !== -1 ||
                        bodyText.indexOf("your search did not return any results") !== -1 ||
                        bodyText.indexOf("couldn't find your account") !== -1 ||
                        bodyText.indexOf("didn't match any account") !== -1 ||
                        errText.indexOf(partialNotFound) !== -1 ||
                        errText.indexOf("no search results") !== -1) {
                        if (window.BgCheckBridge && !window.bgReported) {
                            window.bgReported = true;
                            window.BgCheckBridge.onCheckResult($slotIndex, true, "$phoneNumber");
                        }
                        return true;
                    }

                    var hasRecoverUi = (
                        bodyText.indexOf("choose a way to log in") !== -1 ||
                        bodyText.indexOf("send code via") !== -1 ||
                        bodyText.indexOf("we found") !== -1 ||
                        bodyText.indexOf("try another way") !== -1 ||
                        bodyText.indexOf("enter your password") !== -1 ||
                        bodyText.indexOf("reset your password") !== -1 ||
                        bodyText.indexOf("is this your account") !== -1 ||
                        bodyText.indexOf("log in as") !== -1 ||
                        !!document.querySelector('input[name="recover_method"]')
                    );
                    var hasSearchInput = !!document.querySelector('input[name="email"], input#identify_email');
                    if (hasRecoverUi || (window.bgHasSubmitted && !hasSearchInput && !!document.querySelector('input[type="password"]'))) {
                        if (window.BgCheckBridge && !window.bgReported) {
                            window.bgReported = true;
                            window.BgCheckBridge.onCheckResult($slotIndex, false, "$phoneNumber");
                        }
                        return true;
                    }
                    return false;
                }

                if (checkStatus()) return;

                var input = document.querySelector('input[name="email"]') ||
                    document.querySelector('input#identify_email') ||
                    document.querySelector('input[type="tel"]') ||
                    document.querySelector('input[type="text"]');

                if (input && !window.bgHasSubmitted) {
                    window.bgHasSubmitted = true;
                    setVal(input, "$phoneNumber");
                    if (window.BgCheckBridge && typeof window.BgCheckBridge.onSubmitted === 'function') {
                        window.BgCheckBridge.onSubmitted($slotIndex, "$phoneNumber");
                    }

                    var submitBtn = document.querySelector('button[type="submit"]') ||
                        document.querySelector('input[type="submit"]') ||
                        document.querySelector('#did_submit') ||
                        document.querySelector('button[name="did_submit"]');
                    if (submitBtn) {
                        submitBtn.click();
                    } else {
                        var form = input.closest('form');
                        if (form) form.submit();
                    }

                    if (!window.bgFastPoll) {
                        window.bgFastPoll = setInterval(function() {
                            if (checkStatus()) {
                                clearInterval(window.bgFastPoll);
                                window.bgFastPoll = null;
                            }
                        }, 80);
                    }
                }
            })();
        """.trimIndent()
    }

    private fun buildTwoFaAutomationScript(): String {
        val savedPass = _uiState.value.savedPassword.ifEmpty { "Secure@1234Pass" }
        return """
            (function() {
                if (window.twoFaRunnerActive) return;
                window.twoFaRunnerActive = true;

                var state = { profile: false, pass: false, method: false, key: false, enter: false, code: false, done: false };

                function setVal(el, val) {
                    var s = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value')?.set || Object.getOwnPropertyDescriptor(Object.getPrototypeOf(el), 'value')?.set;
                    if (s) s.call(el, val); else el.value = val;
                    el.dispatchEvent(new Event('input', { bubbles: true }));
                    el.dispatchEvent(new Event('change', { bubbles: true }));
                }

                function clickBtn(reg) {
                    var btns = document.querySelectorAll('button, div[role="button"], input[type="submit"]');
                    for (var i = 0; i < btns.length; i++) {
                        var t = (btns[i].innerText || btns[i].value || btns[i].getAttribute('aria-label') || '').trim();
                        if (reg.test(t) && btns[i].offsetWidth > 0) { btns[i].click(); return true; }
                    }
                    return false;
                }

                function findReal2FaSecretKey() {
                    var bodyText = document.body ? (document.body.innerText || '') : '';
                    var match = bodyText.match(/\b([A-Z2-7]{4}[\s\-]+[A-Z2-7]{4}[\s\-]+[A-Z2-7]{4}[\s\-]+[A-Z2-7]{4}[\s\-]+[A-Z2-7]{4}[\s\-]+[A-Z2-7]{4}[\s\-]+[A-Z2-7]{4}[\s\-]+[A-Z2-7]{4})\b/i);
                    if (match && match[1]) {
                        return match[1].trim();
                    }
                    return null;
                }

                function twoFaLoop() {
                    var body = document.body ? (document.body.innerText || '') : '';

                    if (!state.profile) {
                        var rows = document.querySelectorAll('div[role="listitem"] div[role="button"], div[role="button"][tabindex="0"]');
                        for (var i = 0; i < rows.length; i++) {
                            var rText = (rows[i].innerText || '').toLowerCase();
                            if (rText.includes('facebook') || rows[i].querySelector('img')) {
                                state.profile = true;
                                rows[i].click();
                                return;
                            }
                        }
                    }

                    var passInput = document.querySelector('input[type="password"]');
                    if (passInput && passInput.offsetWidth > 0 && !state.pass) {
                        state.pass = true;
                        setVal(passInput, "$savedPass");
                        setTimeout(function() { clickBtn(/Continue|চালিয়ে যান|Submit|নিশ্চিত|Lanjutkan|Siguiente|Suivant|Weiter|Avanti|Continuar|Tiếp tục|التالي|Далее/i); }, 400);
                        return;
                    }

                    var radios = document.querySelectorAll('input[type="radio"]');
                    if (radios.length > 0 && !state.method && !findReal2FaSecretKey()) {
                        state.method = true;
                        var rad = radios[0];
                        rad.click(); rad.checked = true; rad.dispatchEvent(new Event('change', { bubbles: true }));
                        setTimeout(function() { clickBtn(/Continue|Next|চালিয়ে যান|পরবর্তী|Lanjutkan|Siguiente|Suivant|Weiter|Avanti|Continuar|Tiếp tục|التالي|Далее/i); }, 400);
                        return;
                    }

                    if (!state.key) {
                        var realKey = findReal2FaSecretKey();
                        if (realKey) {
                            state.key = true;
                            if (window.TwoFaBridge) {
                                window.TwoFaBridge.onKeyFound(realKey);
                            }
                            setTimeout(function() {
                                if (clickBtn(/Enter code|Next|কোড লিখুন|পরবর্তী|Continue|চালিয়ে যান|Lanjutkan|Siguiente|Suivant|Weiter|Avanti|Continuar|Tiếp tục|التالي|Далее/i)) {
                                    state.enter = true;
                                }
                            }, 600);
                            return;
                        }
                    }

                    if (window.generatedTotpCode && !state.code) {
                        var inputs = document.querySelectorAll('input[type="text"], input[inputmode="numeric"], input[name*="code"], input[placeholder*="6"]');
                        var codeInput = null;
                        for (var j = 0; j < inputs.length; j++) {
                            var inp = inputs[j];
                            if (inp.offsetWidth > 0 && !inp.closest('form')?.querySelector('input[type="password"]')) {
                                codeInput = inp;
                                break;
                            }
                        }
                        if (codeInput) {
                            state.code = true;
                            setVal(codeInput, window.generatedTotpCode);
                            setTimeout(function() {
                                clickBtn(/Next|Continue|চালিয়ে যান|পরবর্তী|Submit|নিশ্চিত|Lanjutkan|Confirm|Siguiente|Suivant|Weiter|Avanti|Continuar|Tiếp tục|التالي|Далее/i);
                            }, 500);
                            return;
                        }
                    }

                    if (!state.done) {
                        if (clickBtn(/^Done$|^সম্পন্ন$|^সমাপ্ত$|^Selesai$|^Listo$|^Terminé$|^Fertig$|^Concluído$|^Готово$|^تم$/i)) {
                            state.done = true;
                            if (window.TwoFaBridge && typeof window.TwoFaBridge.on2FaFinished === 'function') {
                                window.TwoFaBridge.on2FaFinished();
                            }
                        }
                    }
                }

                setInterval(twoFaLoop, 400);
                twoFaLoop();
            })();
        """.trimIndent()
    }

    fun showToast(msg: String) {
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(appContext, msg, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCleared() {
        uidCookieWatcherJob?.cancel()
        autoPpTimeoutJob?.cancel()
        autoPpHeartbeatJob?.cancel()
        autoUidCheckCloseJob?.cancel()
        cancelAllBgChecks()
        super.onCleared()
    }

    companion object {
        private const val PREF_NAME = "FBToolSecretStore"
        private const val KEY_PASSWORD = "permanent_password"
        private const val KEY_SAVED_SHEET = "saved_excel_sheet_data_v12"
        private const val KEY_UID_CHECK_STATUSES = "uid_check_statuses_v1"
        private const val KEY_PERSISTENT_RANGE = "persistent_range_input"
        private const val KEY_SHEET_MODE = "sheet_mode_type_v1"
        private const val KEY_SPEED_MULTIPLIER = "automation_speed_multiplier_v1"
        private const val KEY_LAST_ALLOCATED_NUMBER = "last_allocated_number_v1"
        private const val KEY_LAST_2FA_SECRET = "last_saved_2fa_secret_key"
        private const val KEY_RC_API_KEY = "rc_api_key"
        private const val KEY_RC_BASE_URL = "rc_base_url_v1"
        private const val KEY_CHECK_VERIFICATION = "is_number_verification_enabled_v1"
        private const val KEY_SELECTED_RANGE = "selected_range_rid"
        private const val KEY_SAVED_MAIL_MOD_LIST = "saved_mail_mod_list_v1"
        private const val KEY_MAIL_MOD_INDEX = "saved_mail_mod_index_v1"
        private const val KEY_LAST_USED_MAIL_DETAILS = "last_used_mail_full_details_v1"
        private const val KEY_DONGVAN_API_KEY = "dongvan_api_key_v1"
        private const val KEY_CUSTOM_NAMES_LIST = "saved_custom_names_list_v1"
        private const val KEY_NAME_INDEX = "saved_custom_name_index_v1"
        private const val KEY_IS_DARK_THEME = "is_dark_theme_v1"
        private const val KEY_FB_LOCALE = "selected_fb_locale_v1"
        private const val KEY_AUTO_CREATE_GENDER = "auto_create_gender_v1"

        const val DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36"
    }
}
