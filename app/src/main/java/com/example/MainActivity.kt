package com.example

import android.Manifest
import android.annotation.SuppressLint
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.SystemClock
import android.provider.MediaStore
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.annotation.Keep
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.CheckerProfileManager
import com.example.data.IntegrityGuard
import com.example.data.LinkGuard
import com.example.data.NoticeItem
import com.example.data.NoticeManager
import com.example.data.OtpManager
import com.example.data.Z
import com.example.data.copyToClipboard
import com.example.service.BackgroundPollingEngine
import com.example.ui.components.ControlPanel
import com.example.ui.components.RcDialogsHost
import com.example.ui.components.RcDrawerContent
import com.example.ui.theme.LocalRcPalette
import com.example.ui.theme.MyApplicationTheme
import com.example.viewmodel.ActiveDialog
import com.example.viewmodel.MainViewModel
import com.example.viewmodel.WebCommand
import kotlinx.coroutines.launch
import java.io.File

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()
    private var fileUploadCallback: ValueCallback<Array<Uri>>? = null
    private var pendingCsvExportData: String? = null

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { _ -> }

    private val photoPickerLauncher =
        registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            val results = if (uri != null) arrayOf(uri) else null
            fileUploadCallback?.onReceiveValue(results)
            fileUploadCallback = null
        }

    private val customPpFolderPickerLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { treeUri ->
            if (treeUri != null) {
                try {
                    contentResolver.takePersistableUriPermission(
                        treeUri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (_: SecurityException) {}
                viewModel.onCustomPpFolderSelected(treeUri.toString())
            }
        }

    private val createCsvLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
            val data = pendingCsvExportData
            pendingCsvExportData = null
            if (uri != null && data != null) {
                try {
                    contentResolver.openOutputStream(uri)?.use { os ->
                        os.write(data.toByteArray())
                    }
                    Toast.makeText(this, "🎉 CSV ডাউনলোড সফল!", Toast.LENGTH_LONG).show()
                } catch (e: Exception) {
                    Toast.makeText(this, "❌ ডাউনলোড ব্যর্থ: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestPostNotificationsIfNeeded()
        startOtpBackgroundService()
        handleIntentAction(intent)

        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle(minActiveState = Lifecycle.State.CREATED)
            val otpHistory by OtpManager.records.collectAsStateWithLifecycle()
            val notices by NoticeManager.notices.collectAsStateWithLifecycle()
            val unreadNoticeCount by NoticeManager.unreadCount.collectAsStateWithLifecycle()
            val noticeError by NoticeManager.errorStatus.collectAsStateWithLifecycle()

            MyApplicationTheme(darkTheme = state.isDarkTheme) {
                RcCreateFbApp(
                    viewModel = viewModel,
                    state = state,
                    otpHistory = otpHistory,
                    notices = notices,
                    unreadNoticeCount = unreadNoticeCount,
                    noticeError = noticeError,
                    onRequestFileChooser = { callback ->
                        fileUploadCallback?.onReceiveValue(null)
                        fileUploadCallback = callback
                        try {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                            true
                        } catch (_: Exception) {
                            false
                        }
                    },
                    onExportCsv = { csvData ->
                        exportCsvSafely(csvData)
                    },
                    onPickCustomPpFolder = {
                        try {
                            customPpFolderPickerLauncher.launch(null)
                        } catch (_: Exception) {
                            viewModel.showToast("❌ ফাইল ম্যানেজার খোলা যায়নি!")
                        }
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntentAction(intent)
    }

    override fun onResume() {
        super.onResume()
        startOtpBackgroundService()
        viewModel.refreshAppStatus()
        flushPendingOtpClipboard()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            flushPendingOtpClipboard()
        }
    }

    private fun handleIntentAction(intent: Intent?) {
        if (intent?.getBooleanExtra(BackgroundPollingEngine.EXTRA_OPEN_NOTICES, false) == true) {
            intent.removeExtra(BackgroundPollingEngine.EXTRA_OPEN_NOTICES)
            viewModel.openNoticesDialogFromNotification()
        }
    }

    private fun flushPendingOtpClipboard() {
        val pendingOtp = OtpManager.consumePendingAutoCopyOtp(this)
        if (!pendingOtp.isNullOrEmpty()) {
            copyToClipboard(this, "OTP_CODE", pendingOtp, showToast = false)
            Toast.makeText(this, "✅ OTP Auto-Copied: $pendingOtp", Toast.LENGTH_SHORT).show()
        }
    }

    private fun requestPostNotificationsIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                try {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } catch (_: Exception) {}
            }
        }
    }

    private fun startOtpBackgroundService() {
        try {
            val intent = Intent(this, OtpForegroundService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
        } catch (_: Exception) {}
    }

    private fun exportCsvSafely(csvData: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                val resolver = contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, "RC_ACCOUNTS_${System.currentTimeMillis()}.csv")
                    put(MediaStore.MediaColumns.MIME_TYPE, "text/csv")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/RCFILE")
                }
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    resolver.openOutputStream(uri)?.use { it.write(csvData.toByteArray()) }
                    Toast.makeText(
                        this,
                        "🎉 ডাউনলোড সফল!\nপাথ: Downloads/RCFILE/",
                        Toast.LENGTH_LONG
                    ).show()
                    return
                }
            } catch (_: Exception) {}
        }
        pendingCsvExportData = csvData
        createCsvLauncher.launch("RC_ACCOUNTS.csv")
    }
}

private fun applyFacebookLocaleCookies(locale: String) {
    val cm = CookieManager.getInstance()
    cm.setAcceptCookie(true)
    val cookieVal = "locale=$locale; path=/; domain=${Z.FB_COOKIE_DOMAIN}"
    cm.setCookie(Z.FACEBOOK_ROOT_URL, cookieVal)
    cm.setCookie(Z.FACEBOOK_MOBILE_URL, cookieVal)
    cm.setCookie(Z.FACEBOOK_LIMITED_ROOT_URL, cookieVal)
    cm.flush()
}

private fun readMergedFacebookCookies(): String? {
    val cm = CookieManager.getInstance()
    val merged = LinkedHashMap<String, String>()
    listOf(Z.FACEBOOK_ROOT_URL, Z.FACEBOOK_MOBILE_URL, Z.FACEBOOK_LIMITED_ROOT_URL).forEach { url ->
        val raw = cm.getCookie(url)
        if (!raw.isNullOrBlank()) {
            raw.split(";").forEach { part ->
                val trimmed = part.trim()
                val eq = trimmed.indexOf('=')
                if (eq > 0) {
                    val key = trimmed.substring(0, eq).trim()
                    val value = trimmed.substring(eq + 1).trim()
                    if (key.isNotEmpty() && (!merged.containsKey(key) || value.isNotEmpty())) {
                        merged[key] = "$key=$value"
                    }
                }
            }
        }
    }
    return if (merged.isEmpty()) null else merged.values.joinToString("; ")
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun RcCreateFbApp(
    viewModel: MainViewModel,
    state: com.example.viewmodel.MainUiState,
    otpHistory: List<com.example.data.OtpRecord>,
    notices: List<NoticeItem>,
    unreadNoticeCount: Int,
    noticeError: String,
    onRequestFileChooser: (ValueCallback<Array<Uri>>?) -> Boolean,
    onExportCsv: (String) -> Unit,
    onPickCustomPpFolder: () -> Unit
) {
    val context = LocalContext.current
    val palette = LocalRcPalette.current
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    var mainWebView by remember { mutableStateOf<WebView?>(null) }
    var bgWebView0 by remember { mutableStateOf<WebView?>(null) }
    var bgWebView1 by remember { mutableStateOf<WebView?>(null) }
    var twoFaWebView by remember { mutableStateOf<WebView?>(null) }
    var autoPpWebView by remember { mutableStateOf<WebView?>(null) }
    var uidCheckWebView by remember { mutableStateOf<WebView?>(null) }
    var mountBgSlot0 by remember { mutableStateOf(false) }
    var mountBgSlot1 by remember { mutableStateOf(false) }
    var mainWebViewGen by remember { mutableIntStateOf(0) }
    var bgWebView0Gen by remember { mutableIntStateOf(0) }
    var bgWebView1Gen by remember { mutableIntStateOf(0) }
    var twoFaWebViewGen by remember { mutableIntStateOf(0) }
    var autoPpWebViewGen by remember { mutableIntStateOf(0) }
    var uidCheckWebViewGen by remember { mutableIntStateOf(0) }
    var mainCrashCount by remember { mutableIntStateOf(0) }
    var bg0CrashCount by remember { mutableIntStateOf(0) }
    var bg1CrashCount by remember { mutableIntStateOf(0) }
    var lastMainUrl by remember { mutableStateOf<String?>(null) }
    val pendingBgUrls = remember { arrayOf<String?>(null, null) }
    var pendingAutoPpUrl by remember { mutableStateOf<String?>(null) }
    var isAppInBackground by remember { mutableStateOf(false) }
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    isAppInBackground = false
                }
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    isAppInBackground = true
                    if (viewModel.uiState.value.isAutoPpTabOpen) {
                        autoPpWebView?.apply {
                            onResume()
                            resumeTimers()
                        }
                        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                            if (viewModel.uiState.value.isAutoPpTabOpen) {
                                autoPpWebView?.apply {
                                    onResume()
                                    resumeTimers()
                                    evaluateJavascript("if(window.autoPpPulse){window.autoPpPulse();}", null)
                                }
                            }
                        }, 120L)
                    }
                    if (viewModel.uiState.value.isUidCheckTabOpen) {
                        uidCheckWebView?.apply {
                            onResume()
                            resumeTimers()
                        }
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    BackHandler(
        enabled = drawerState.isOpen ||
            state.isTwoFaTabOpen ||
            (mainWebView?.canGoBack() == true)
    ) {
        when {
            drawerState.isOpen -> scope.launch { drawerState.close() }
            state.isTwoFaTabOpen -> viewModel.closeTwoFaTab()
            mainWebView?.canGoBack() == true -> mainWebView?.goBack()
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.webCommands.collect { cmd ->
            when (cmd) {
                is WebCommand.LoadMainUrl -> mainWebView?.loadUrl(cmd.url)
                WebCommand.ReloadMain -> {
                    mainWebView?.reload()
                    viewModel.showToast("Refreshed")
                }
                WebCommand.GoBackMain -> {
                    val wv = mainWebView
                    if (wv != null && wv.canGoBack()) {
                        wv.goBack()
                    } else {
                        wv?.reload()
                    }
                }
                is WebCommand.EvalMainJs -> mainWebView?.evaluateJavascript(cmd.script, null)
                is WebCommand.SetUserAgent -> mainWebView?.settings?.userAgentString = cmd.ua
                is WebCommand.ApplyFbLocale -> {
                    applyFacebookLocaleCookies(cmd.locale)
                    if (cmd.reloadCurrent) {
                        val current = mainWebView?.url
                        if (current != null && current.contains(Z.FB_LIMITED_REG_PATH)) {
                            mainWebView?.loadUrl("${Z.FACEBOOK_REG_URL}locale=${cmd.locale}")
                        } else {
                            mainWebView?.reload()
                        }
                    }
                }
                is WebCommand.ClearSession -> {
                    listOf(bgWebView0, bgWebView1).forEach { bg ->
                        bg?.apply {
                            stopLoading()
                            clearCache(true)
                            clearFormData()
                            clearHistory()
                            loadUrl("about:blank")
                        }
                    }
                    twoFaWebView?.apply {
                        stopLoading()
                        clearCache(true)
                        clearFormData()
                        clearHistory()
                        loadUrl("about:blank")
                    }
                    autoPpWebView?.apply {
                        stopLoading()
                        clearCache(true)
                        clearFormData()
                        clearHistory()
                        loadUrl("about:blank")
                    }
                    uidCheckWebView?.apply {
                        stopLoading()
                        clearCache(true)
                        clearFormData()
                        clearHistory()
                        loadUrl("about:blank")
                    }
                    try {
                        WebStorage.getInstance().deleteAllData()
                    } catch (_: Exception) {}
                    val cm = CookieManager.getInstance()
                    cm.removeAllCookies {
                        cm.flush()
                        applyFacebookLocaleCookies(state.fbLocale)
                        mainWebView?.apply {
                            stopLoading()
                            settings.userAgentString = cmd.newUserAgent
                            clearCache(true)
                            clearFormData()
                            clearHistory()
                            val freshUrl = "${Z.FACEBOOK_MOBILE_URL}?locale=${state.fbLocale}"
                            lastMainUrl = freshUrl
                            loadUrl(freshUrl)
                        }
                    }
                }
                is WebCommand.ClearAndLoadBgCheck -> {
                    if (cmd.slotIndex == 0) mountBgSlot0 = true else mountBgSlot1 = true
                    val target = if (cmd.slotIndex == 0) bgWebView0 else bgWebView1
                    if (target != null) {
                        pendingBgUrls[cmd.slotIndex] = null
                        CheckerProfileManager.clearBrowserSlotData(target, cmd.slotIndex) {
                            target.loadUrl(cmd.url)
                        }
                    } else {
                        pendingBgUrls[cmd.slotIndex] = cmd.url
                    }
                }
                is WebCommand.EvalBgJs -> {
                    val target = if (cmd.slotIndex == 0) bgWebView0 else bgWebView1
                    target?.evaluateJavascript(cmd.script, null)
                }
                is WebCommand.StopBgCheck -> {
                    pendingBgUrls[cmd.slotIndex] = null
                    val target = if (cmd.slotIndex == 0) bgWebView0 else bgWebView1
                    if (target != null) {
                        CheckerProfileManager.clearBrowserSlotData(target, cmd.slotIndex) {
                            target.loadUrl("about:blank")
                        }
                    }
                }
                WebCommand.StopAllBgChecks -> {
                    pendingBgUrls[0] = null
                    pendingBgUrls[1] = null
                    bgWebView0?.let { bg0 ->
                        CheckerProfileManager.clearBrowserSlotData(bg0, 0) {
                            bg0.loadUrl("about:blank")
                        }
                    }
                    bgWebView1?.let { bg1 ->
                        CheckerProfileManager.clearBrowserSlotData(bg1, 1) {
                            bg1.loadUrl("about:blank")
                        }
                    }
                }
                is WebCommand.OpenTwoFaTab -> twoFaWebView?.loadUrl(cmd.url)
                is WebCommand.EvalTwoFaJs -> twoFaWebView?.evaluateJavascript(cmd.script, null)
                WebCommand.CloseTwoFaTab -> {
                    twoFaWebView?.stopLoading()
                    twoFaWebView?.loadUrl("about:blank")
                }
                is WebCommand.OpenAutoPpTab -> {
                    try { CookieManager.getInstance().flush() } catch (_: Exception) {}
                    val wv = autoPpWebView
                    if (wv != null) {
                        pendingAutoPpUrl = null
                        wv.apply {
                            onResume()
                            resumeTimers()
                            stopLoading()
                            loadUrl(cmd.url)
                        }
                    } else {
                        pendingAutoPpUrl = cmd.url
                    }
                }
                is WebCommand.EvalAutoPpJs -> {
                    autoPpWebView?.apply {
                        if (isAppInBackground) {
                            onResume()
                            resumeTimers()
                        }
                        evaluateJavascript(cmd.script, null)
                    }
                }
                is WebCommand.NativeTapAutoPp -> performNativeTap(autoPpWebView, cmd.xRatio, cmd.yRatio)
                WebCommand.CloseAutoPpTab -> {
                    pendingAutoPpUrl = null
                    autoPpWebView?.stopLoading()
                    autoPpWebView?.loadUrl("about:blank")
                }
                is WebCommand.OpenUidCheckTab -> {
                    uidCheckWebView?.apply {
                        stopLoading()
                        loadUrl(cmd.url)
                    }
                }
                is WebCommand.EvalUidCheckJs -> uidCheckWebView?.evaluateJavascript(cmd.script, null)
                WebCommand.CloseUidCheckTab -> {
                    uidCheckWebView?.stopLoading()
                    uidCheckWebView?.loadUrl("about:blank")
                }
                WebCommand.SyncCookiesForUid -> {
                    viewModel.checkCookiesForFirstUid(readMergedFacebookCookies())
                }
                is WebCommand.ExportCsv -> onExportCsv(cmd.csvData)
            }
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = drawerState.isOpen,
        drawerContent = {
            RcDrawerContent(
                state = state,
                onSetApiKey = {
                    scope.launch { drawerState.close() }
                    viewModel.openDialog(ActiveDialog.RcApiKey)
                },
                onOpenSpeed = {
                    scope.launch { drawerState.close() }
                    viewModel.openDialog(ActiveDialog.SpeedSelector)
                },
                onToggleCheck = {
                    viewModel.toggleCheckVerification()
                    scope.launch { drawerState.close() }
                },
                onOpenTelegram = {
                    LinkGuard.openTelegram(context)
                    scope.launch { drawerState.close() }
                },
                onToggleDesktop = {
                    viewModel.toggleDesktopMode()
                    scope.launch { drawerState.close() }
                },
                onSelectSheetMode = { mode ->
                    viewModel.setSheetMode(mode)
                    scope.launch { drawerState.close() }
                },
                onOpenNamesManager = {
                    scope.launch { drawerState.close() }
                    viewModel.openDialog(ActiveDialog.NamesManager)
                },
                onOpenMailMod = {
                    scope.launch { drawerState.close() }
                    viewModel.openDialog(ActiveDialog.MailMod)
                },
                onOpenOtpHistory = {
                    scope.launch { drawerState.close() }
                    viewModel.openDialog(ActiveDialog.OtpHistory)
                },
                onClearSheet = {
                    scope.launch { drawerState.close() }
                    viewModel.openDialog(ActiveDialog.ConfirmClearSheet)
                },
                onOpenLanguagePicker = {
                    scope.launch { drawerState.close() }
                    viewModel.openDialog(ActiveDialog.LanguagePicker)
                },
                onOpenUserAgent = {
                    scope.launch { drawerState.close() }
                    viewModel.openUserAgentDialog()
                },
                onRotateDeviceId = {
                    scope.launch { drawerState.close() }
                    viewModel.rotateDeviceIdentityManually()
                },
                onOpenLoginCookie = {
                    scope.launch { drawerState.close() }
                    viewModel.openLoginCookieDialog()
                },
                onUploadPpFolder = {
                    scope.launch { drawerState.close() }
                    onPickCustomPpFolder()
                },
                onToggleCustomPpMode = { enabled ->
                    viewModel.setCustomPpMode(enabled)
                },
                onSelectAutoCreateGender = { gender ->
                    viewModel.setAutoCreateGender(gender)
                }
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.panelBackground)
                .navigationBarsPadding()
        ) {
            ControlPanel(
                state = state,
                unreadNoticeCount = unreadNoticeCount,
                onBackOrRefresh = { viewModel.onBackOrReloadWeb() },
                onOpenNoticesDialog = { viewModel.openDialog(ActiveDialog.Notices) },
                onOpenSpeedDialog = { viewModel.openDialog(ActiveDialog.SpeedSelector) },
                onRangeButtonClick = { viewModel.openDialog(ActiveDialog.RangePicker) },
                onFbClick = { viewModel.onFbButtonClick() },
                onMbasicClick = { viewModel.onMbasicClick() },
                onUidClick = {
                    viewModel.onUidClick(readMergedFacebookCookies())
                },
                onCookiesClick = {
                    viewModel.onCookiesClick(readMergedFacebookCookies())
                },
                onDeleteClick = { viewModel.onDeleteSessionClick() },
                onMenuClick = { scope.launch { drawerState.open() } },
                onPassTap = { viewModel.onPassTap() },
                onPassLongPress = { viewModel.openDialog(ActiveDialog.PasswordManager) },
                on2FaClick = { viewModel.on2FaTabClick() },
                on2FaGenClick = {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    val clipText = if (clipboard?.hasPrimaryClip() == true) {
                        clipboard.primaryClip?.getItemAt(0)?.text?.toString() ?: ""
                    } else ""
                    viewModel.on2FaGenFromClipboard(clipText)
                },
                onAutoPpClick = { viewModel.onAutoPpClick() },
                onLoginCcClick = { viewModel.openLoginCookieDialog() },
                onRangeInputChange = { viewModel.updateRangeInput(it) },
                onGetManualClick = { viewModel.onGetManualClick() },
                onOtpStatusClick = {
                    val text = state.otpStatus.substringAfter(":").trim()
                    if (text.isNotEmpty() && text != "-") {
                        copyToClipboard(context, "Status", text)
                    }
                },
                onSaveClick = {
                    viewModel.onSaveSheetClick(readMergedFacebookCookies())
                },
                onViewSheetClick = { viewModel.openDialog(ActiveDialog.SheetPreview) },
                onToggleTheme = { viewModel.toggleTheme() },
                onHubLabelClick = { LinkGuard.openTelegram(context) }
            )

            // Embedded WebView Area + Hidden Background Checker Browsers + 2FA Overlay Tab
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(palette.panelBackground)
            ) {
                // Hidden 2x Background Checker WebViews (lazily mounted only when checking runs)
                if (mountBgSlot0) {
                    key(bgWebView0Gen) {
                        AndroidView(
                            factory = { ctx ->
                                createBgCheckWebView(
                                    context = ctx,
                                    slotIndex = 0,
                                    viewModel = viewModel,
                                    onRendererGone = { deadView ->
                                        try {
                                            (deadView?.parent as? ViewGroup)?.removeView(deadView)
                                            deadView?.destroy()
                                        } catch (_: Exception) {}
                                        if (bgWebView0 === deadView) bgWebView0 = null
                                        if (bg0CrashCount < 2) {
                                            bg0CrashCount++
                                            bgWebView0Gen++
                                        } else {
                                            mountBgSlot0 = false
                                        }
                                    }
                                ).also { created ->
                                    bgWebView0 = created
                                    val pending = pendingBgUrls[0]
                                    if (pending != null) {
                                        pendingBgUrls[0] = null
                                        CheckerProfileManager.clearBrowserSlotData(created, 0) {
                                            created.loadUrl(pending)
                                        }
                                    }
                                }
                            },
                            modifier = Modifier
                                .fillMaxSize()
                                .alpha(0f)
                        )
                    }
                }
                if (mountBgSlot1) {
                    key(bgWebView1Gen) {
                        AndroidView(
                            factory = { ctx ->
                                createBgCheckWebView(
                                    context = ctx,
                                    slotIndex = 1,
                                    viewModel = viewModel,
                                    onRendererGone = { deadView ->
                                        try {
                                            (deadView?.parent as? ViewGroup)?.removeView(deadView)
                                            deadView?.destroy()
                                        } catch (_: Exception) {}
                                        if (bgWebView1 === deadView) bgWebView1 = null
                                        if (bg1CrashCount < 2) {
                                            bg1CrashCount++
                                            bgWebView1Gen++
                                        } else {
                                            mountBgSlot1 = false
                                        }
                                    }
                                ).also { created ->
                                    bgWebView1 = created
                                    val pending = pendingBgUrls[1]
                                    if (pending != null) {
                                        pendingBgUrls[1] = null
                                        CheckerProfileManager.clearBrowserSlotData(created, 1) {
                                            created.loadUrl(pending)
                                        }
                                    }
                                }
                            },
                            modifier = Modifier
                                .fillMaxSize()
                                .alpha(0f)
                        )
                    }
                }

                // Persistent Hidden Auto PP Desktop WebView (always laid out behind Main WebView so background uploads never stall)
                key(autoPpWebViewGen) {
                    AndroidView(
                        factory = { ctx ->
                            WebView(ctx).apply {
                                layoutParams = FrameLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                    setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
                                }
                                isFocusable = false
                                isFocusableInTouchMode = false
                                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                                setBackgroundColor(android.graphics.Color.TRANSPARENT)
                                settings.apply {
                                    javaScriptEnabled = true
                                    domStorageEnabled = true
                                    databaseEnabled = true
                                    userAgentString = MainViewModel.DESKTOP_UA
                                    useWideViewPort = true
                                    loadWithOverviewMode = true
                                    allowFileAccess = true
                                    allowContentAccess = true
                                    loadsImagesAutomatically = true
                                }
                                val wv = this
                                CookieManager.getInstance().apply {
                                    setAcceptCookie(true)
                                    setAcceptThirdPartyCookies(wv, true)
                                }
                                addJavascriptInterface(AutoPpBridge(viewModel), "AutoPpBridge")
                                webViewClient = object : WebViewClient() {
                                    override fun onPageCommitVisible(view: WebView?, url: String?) {
                                        super.onPageCommitVisible(view, url)
                                        if (!url.isNullOrBlank() && url != "about:blank") {
                                            viewModel.onAutoPpPageFinished(url)
                                        }
                                    }

                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        super.onPageFinished(view, url)
                                        if (!url.isNullOrBlank() && url != "about:blank") {
                                            viewModel.onAutoPpPageFinished(url)
                                        }
                                    }

                                    override fun onRenderProcessGone(
                                        view: WebView?,
                                        detail: RenderProcessGoneDetail?
                                    ): Boolean {
                                        (view?.parent as? ViewGroup)?.removeView(view)
                                        view?.destroy()
                                        if (autoPpWebView === view) autoPpWebView = null
                                        autoPpWebViewGen++
                                        return true
                                    }
                                }
                                webChromeClient = object : WebChromeClient() {
                                    override fun onShowFileChooser(
                                        webView: WebView?,
                                        filePathCallback: ValueCallback<Array<Uri>>?,
                                        fileChooserParams: FileChooserParams?
                                    ): Boolean {
                                        val autoPath = viewModel.getCurrentAutoPpFilePath()
                                        if (autoPath.isNotEmpty()) {
                                            val file = File(autoPath)
                                            if (file.exists()) {
                                                val fileUri = try {
                                                    FileProvider.getUriForFile(
                                                        ctx,
                                                        "${ctx.packageName}.fileprovider",
                                                        file
                                                    )
                                                } catch (_: Exception) {
                                                    Uri.fromFile(file)
                                                }
                                                filePathCallback?.onReceiveValue(arrayOf(fileUri))
                                                webView?.post {
                                                    webView.evaluateJavascript(
                                                        "window.autoPpFileChosen = true; if(window.autoPpPulse){window.autoPpPulse();}",
                                                        null
                                                    )
                                                }
                                                return true
                                            }
                                        }
                                        return onRequestFileChooser(filePathCallback)
                                    }
                                }
                                val initialAutoUrl = pendingAutoPpUrl ?: if (viewModel.uiState.value.isAutoPpTabOpen) {
                                    Z.FACEBOOK_PROFILE_DESKTOP_URL
                                } else {
                                    "about:blank"
                                }
                                pendingAutoPpUrl = null
                                loadUrl(initialAutoUrl)
                                autoPpWebView = this
                            }
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .alpha(0f)
                    )
                }

                // Hidden Live UID Checker WebView (runs invisibly behind Main WebView)
                if (state.isUidCheckTabOpen) {
                    DisposableEffect(uidCheckWebViewGen) {
                        onDispose {
                            try {
                                uidCheckWebView?.stopLoading()
                                uidCheckWebView?.destroy()
                            } catch (_: Exception) {}
                            uidCheckWebView = null
                        }
                    }
                    key(uidCheckWebViewGen) {
                        AndroidView(
                            factory = { ctx ->
                                WebView(ctx).apply {
                                    layoutParams = FrameLayout.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT
                                    )
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                        setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
                                    }
                                    isFocusable = false
                                    isFocusableInTouchMode = false
                                    descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                                    setBackgroundColor(android.graphics.Color.TRANSPARENT)
                                    settings.apply {
                                        javaScriptEnabled = true
                                        domStorageEnabled = true
                                        databaseEnabled = true
                                        if (viewModel.mobileUserAgent.isNotEmpty()) {
                                            userAgentString = viewModel.mobileUserAgent
                                        }
                                        useWideViewPort = true
                                        loadWithOverviewMode = true
                                    }
                                    val wv = this
                                    CookieManager.getInstance().apply {
                                        setAcceptCookie(true)
                                        setAcceptThirdPartyCookies(wv, true)
                                    }
                                    addJavascriptInterface(UidCheckBridge(viewModel), "UidCheckBridge")
                                    webViewClient = object : WebViewClient() {
                                        override fun onPageFinished(view: WebView?, url: String?) {
                                            super.onPageFinished(view, url)
                                            viewModel.onUidCheckPageFinished(url)
                                        }

                                        override fun onRenderProcessGone(
                                            view: WebView?,
                                            detail: RenderProcessGoneDetail?
                                        ): Boolean {
                                            try {
                                                (view?.parent as? ViewGroup)?.removeView(view)
                                                view?.destroy()
                                            } catch (_: Exception) {}
                                            if (uidCheckWebView === view) uidCheckWebView = null
                                            uidCheckWebViewGen++
                                            return true
                                        }
                                    }
                                    loadUrl(Z.DONGVAN_CHECK_UID_URL)
                                    uidCheckWebView = this
                                }
                            },
                            modifier = Modifier
                                .fillMaxSize()
                                .alpha(0f)
                        )
                    }
                }

                // Main Facebook WebView (opaque foreground)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(palette.panelBackground)
                ) {
                    key(mainWebViewGen) {
                        AndroidView(
                            factory = { ctx ->
                                WebView(ctx).apply {
                                    layoutParams = FrameLayout.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT
                                    )
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                        setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
                                    }
                                    setBackgroundColor(
                                        if (state.isDarkTheme) android.graphics.Color.parseColor("#0F172A")
                                        else android.graphics.Color.WHITE
                                    )
                                    settings.apply {
                                        javaScriptEnabled = true
                                        domStorageEnabled = true
                                        databaseEnabled = true
                                        setSupportZoom(true)
                                        builtInZoomControls = true
                                        displayZoomControls = false
                                        allowFileAccess = true
                                        allowContentAccess = true
                                        cacheMode = WebSettings.LOAD_DEFAULT
                                        loadsImagesAutomatically = true
                                        useWideViewPort = true
                                        loadWithOverviewMode = true
                                    }
                                    val defaultUa = viewModel.mobileUserAgent.ifEmpty { settings.userAgentString }
                                    viewModel.mobileUserAgent = defaultUa
                                    settings.userAgentString = when {
                                        state.isDesktopMode -> MainViewModel.DESKTOP_UA
                                        state.currentUserAgent.isNotEmpty() -> state.currentUserAgent
                                        else -> defaultUa
                                    }
                                    addJavascriptInterface(WebAppInterface(viewModel), "AndroidBridge")
                                    val wv = this
                                    CookieManager.getInstance().apply {
                                        setAcceptCookie(true)
                                        setAcceptThirdPartyCookies(wv, true)
                                    }
                                    applyFacebookLocaleCookies(state.fbLocale)
                                    webViewClient = object : WebViewClient() {
                                        override fun onPageCommitVisible(view: WebView?, url: String?) {
                                            super.onPageCommitVisible(view, url)
                                            viewModel.checkCookiesForFirstUid(readMergedFacebookCookies())
                                            if (!url.isNullOrBlank() && url != "about:blank") {
                                                view?.evaluateJavascript(viewModel.getCurrentDeviceSpoofScript(), null)
                                            }
                                        }

                                        override fun onPageFinished(view: WebView?, url: String?) {
                                            super.onPageFinished(view, url)
                                            viewModel.checkCookiesForFirstUid(readMergedFacebookCookies())
                                            if (!url.isNullOrBlank() && url != "about:blank") {
                                                lastMainUrl = url
                                                mainCrashCount = 0
                                                view?.evaluateJavascript(viewModel.getCurrentDeviceSpoofScript(), null)
                                            }
                                            viewModel.onMainWebPageFinished(url)
                                        }

                                        override fun onRenderProcessGone(
                                            view: WebView?,
                                            detail: RenderProcessGoneDetail?
                                        ): Boolean {
                                            val currentUrl = view?.url?.takeIf { it.isNotBlank() && it != "about:blank" }
                                            if (currentUrl != null) {
                                                lastMainUrl = currentUrl
                                            }
                                            try {
                                                (view?.parent as? ViewGroup)?.removeView(view)
                                                view?.destroy()
                                            } catch (_: Exception) {}
                                            if (mainWebView === view) mainWebView = null
                                            mainCrashCount++
                                            if (mainCrashCount > 2) {
                                                lastMainUrl = "about:blank"
                                                viewModel.showToast("⚠️ WebView রেন্ডারার রিস্টার্ট হয়েছে, রিফ্রেশ করুন")
                                            }
                                            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                                                mainWebViewGen++
                                            }, 250L)
                                            return true
                                        }
                                    }
                                    webChromeClient = object : WebChromeClient() {
                                        override fun onShowFileChooser(
                                            webView: WebView?,
                                            filePathCallback: ValueCallback<Array<Uri>>?,
                                            fileChooserParams: FileChooserParams?
                                        ): Boolean {
                                            return onRequestFileChooser(filePathCallback)
                                        }
                                    }
                                    val initialUrl = lastMainUrl?.takeIf { it.isNotBlank() }
                                        ?: "${Z.FACEBOOK_MOBILE_URL}?locale=${state.fbLocale}"
                                    loadUrl(initialUrl)
                                    mainWebView = this
                                }
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                // 2FA Auto-Setup Overlay Tab
                if (state.isTwoFaTabOpen) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFF0F172A))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0xFF1E293B))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "🛡️ 2FA Auto-Setup Tab",
                                color = Color(0xFF38BDF8),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "✕ Close Tab",
                                color = Color(0xFFEF4444),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clickable { viewModel.closeTwoFaTab() }
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                        key(twoFaWebViewGen) {
                            AndroidView(
                                factory = { ctx ->
                                    WebView(ctx).apply {
                                        layoutParams = FrameLayout.LayoutParams(
                                            ViewGroup.LayoutParams.MATCH_PARENT,
                                            ViewGroup.LayoutParams.MATCH_PARENT
                                        )
                                        settings.apply {
                                            javaScriptEnabled = true
                                            domStorageEnabled = true
                                            databaseEnabled = true
                                            if (viewModel.mobileUserAgent.isNotEmpty()) {
                                                userAgentString = viewModel.mobileUserAgent
                                            }
                                            setSupportZoom(true)
                                            builtInZoomControls = true
                                            displayZoomControls = false
                                        }
                                        addJavascriptInterface(TwoFaBridge(viewModel), "TwoFaBridge")
                                        webViewClient = object : WebViewClient() {
                                            override fun onPageFinished(view: WebView?, url: String?) {
                                                super.onPageFinished(view, url)
                                                viewModel.onTwoFaPageFinished()
                                            }

                                            override fun onRenderProcessGone(
                                                view: WebView?,
                                                detail: RenderProcessGoneDetail?
                                            ): Boolean {
                                                (view?.parent as? ViewGroup)?.removeView(view)
                                                view?.destroy()
                                                if (twoFaWebView === view) twoFaWebView = null
                                                twoFaWebViewGen++
                                                return true
                                            }
                                        }
                                        loadUrl(Z.FACEBOOK_2FA_URL)
                                        twoFaWebView = this
                                    }
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            mainWebView?.destroy()
            bgWebView0?.destroy()
            bgWebView1?.destroy()
            twoFaWebView?.destroy()
            autoPpWebView?.destroy()
            uidCheckWebView?.destroy()
        }
    }

    RcDialogsHost(
        state = state,
        otpHistory = otpHistory,
        notices = notices,
        noticeError = noticeError,
        onDismiss = { viewModel.dismissDialog() },
        onSelectRangeTab = { viewModel.loadRangesForTab(it) },
        onRangeSearchChange = { viewModel.onRangeSearchQueryChange(it) },
        onSelectRange = { viewModel.onRangeSelected(it) },
        onSaveRcApi = { key -> viewModel.saveRcApiConfig(key) },
        onSelectSpeed = { viewModel.setSpeedMultiplier(it) },
        onRefreshNotices = { viewModel.refreshNotices() },
        onOpenNoticeCenter = { viewModel.openNoticesDialogFromNotification() },
        onDismissStartupNotice = { viewModel.dismissStartupNoticePopup() },
        onSavePassword = { viewModel.savePassword(it) },
        onSaveCustomNames = { viewModel.saveCustomNames(it) },
        onClearCustomNames = { viewModel.clearCustomNames() },
        onSaveMailMod = { list, key -> viewModel.saveMailMod(list, key) },
        onExportCsv = { viewModel.exportSheetCsv() },
        onCopyAllSheet = { viewModel.copyAllSheetExcelFormat() },
        onCheckSheetUids = { viewModel.startSheetUidCheck() },
        onClearSheet = { viewModel.clearSheetData() },
        onSaveTwoFaPrompt = { uid, cookies, mode, secret ->
            viewModel.saveTwoFaPromptRow(uid, cookies, mode, secret)
        },
        onClearOtpHistory = {
            OtpManager.clearAll(context)
            viewModel.showToast("OTP History Cleared!")
        },
        onSelectFbLanguage = { option ->
            viewModel.selectFacebookLanguage(option)
        },
        onSelectPpCategory = { category ->
            viewModel.startAutoPpUpload(category)
        },
        onToggleCustomPpMode = { enabled ->
            viewModel.setCustomPpMode(enabled)
        },
        onPickCustomPpFolder = {
            onPickCustomPpFolder()
        },
        onUseCustomPp = {
            viewModel.startAutoPpCustomUpload()
        },
        onSetUserAgent = { ua ->
            viewModel.setCustomUserAgent(ua)
        },
        onLoginCookie = { cookie ->
            viewModel.loginWithCookie(cookie)
        }
    )

    // Full-Screen App OFF Maintenance / Telegram Join Overlay
    if (!state.isAppEnabled) {
        val exitAppAction = {
            try {
                context.stopService(Intent(context, OtpForegroundService::class.java))
            } catch (_: Exception) {}
            val act = context as? android.app.Activity
            act?.finishAndRemoveTask() ?: act?.finishAffinity()
            Unit
        }

        BackHandler(enabled = true) {
            exitAppAction()
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xF5020617))
                .clickable(enabled = true, onClick = {})
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF7F1D1D)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = "App Locked",
                            tint = Color(0xFFFCA5A5),
                            modifier = Modifier.size(34.dp)
                        )
                    }

                    Text(
                        text = "অ্যাপটি সাময়িকভাবে বন্ধ আছে",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 18.sp,
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )

                    Text(
                        text = state.offNoticeMessage,
                        fontSize = 14.sp,
                        color = Color(0xFFCBD5E1),
                        textAlign = TextAlign.Center,
                        lineHeight = 20.sp
                    )

                    Button(
                        onClick = {
                            try {
                                val tgIntent = Intent(Intent.ACTION_VIEW, Uri.parse(state.telegramChannelUrl)).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                context.startActivity(tgIntent)
                            } catch (_: Exception) {
                                LinkGuard.openTelegram(context)
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("app_off_telegram_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7)),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Send,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = Color.White
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "@rciasin চ্যানেলে Join থাকুন",
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }

                    Button(
                        onClick = exitAppAction,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("app_off_ok_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626))
                    ) {
                        Text(
                            text = "OK",
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
private fun createBgCheckWebView(
    context: Context,
    slotIndex: Int,
    viewModel: MainViewModel,
    onRendererGone: (WebView?) -> Unit
): WebView {
    val slotUa = if (slotIndex == 0) {
        viewModel.mobileUserAgent.ifEmpty {
            "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
        }
    } else {
        "Mozilla/5.0 (Linux; Android 14; SM-S918B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/121.0.0.0 Mobile Safari/537.36"
    }

    return WebView(context).apply {
        layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        isFocusable = false
        isFocusableInTouchMode = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        CheckerProfileManager.attachIsolatedProfile(this, slotIndex)
        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            userAgentString = slotUa
            loadsImagesAutomatically = true
            cacheMode = WebSettings.LOAD_NO_CACHE
            useWideViewPort = true
            loadWithOverviewMode = true
        }
        addJavascriptInterface(BgCheckBridge(viewModel), "BgCheckBridge")
        webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                viewModel.onBgPageFinished(slotIndex)
            }

            override fun onRenderProcessGone(
                view: WebView?,
                detail: RenderProcessGoneDetail?
            ): Boolean {
                onRendererGone(view)
                return true
            }
        }
    }
}

@Keep
class WebAppInterface(private val viewModel: MainViewModel) {
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

    @JavascriptInterface
    fun requestAutoNumber() {
        mainHandler.post { viewModel.requestAutoNumberFromJs() }
    }

    @JavascriptInterface
    fun submit2FaSecret(secretKey: String) {
        mainHandler.post { viewModel.handleAuto2FaGeneration(secretKey) }
    }

    @JavascriptInterface
    fun notifyMissingPassword() {
        mainHandler.post {
            viewModel.showToast("⚠️ স্থায়ী পাসওয়ার্ড সেট করা নেই! দয়া করে পাসওয়ার্ড সেট করুন।")
            viewModel.openDialog(ActiveDialog.PasswordManager)
        }
    }
}

@Keep
class BgCheckBridge(private val viewModel: MainViewModel) {
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

    @JavascriptInterface
    fun onSubmitted(slotIndex: Int, phoneNumber: String) {
        mainHandler.post { viewModel.onBgSubmitted(slotIndex, phoneNumber) }
    }

    @JavascriptInterface
    fun onSomethingWrong(slotIndex: Int, phoneNumber: String) {
        mainHandler.post { viewModel.handleBgSomethingWrong(slotIndex, phoneNumber) }
    }

    @JavascriptInterface
    fun onCheckResult(slotIndex: Int, isFresh: Boolean, number: String) {
        mainHandler.post { viewModel.handleBgVerificationResult(slotIndex, isFresh, number) }
    }
}

@Keep
class TwoFaBridge(private val viewModel: MainViewModel) {
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

    @JavascriptInterface
    fun onKeyFound(secretKey: String) {
        mainHandler.post { viewModel.handleTwoFaKeyExtracted(secretKey) }
    }

    @JavascriptInterface
    fun on2FaFinished() {
        mainHandler.post { viewModel.showToast("🎉 2FA Setup Completed Successfully!") }
    }

    @JavascriptInterface
    fun onMissingPassword() {
        mainHandler.post {
            viewModel.showToast("⚠️ স্থায়ী পাসওয়ার্ড সেট করা নেই! দয়া করে পাসওয়ার্ড সেট করুন।")
            viewModel.openDialog(ActiveDialog.PasswordManager)
        }
    }
}

private fun performNativeTap(webView: WebView?, xRatio: Float, yRatio: Float) {
    val wv = webView ?: return
    if (wv.width <= 0 || wv.height <= 0) return
    val px = xRatio.coerceIn(0.02f, 0.98f) * wv.width
    val py = yRatio.coerceIn(0.02f, 0.98f) * wv.height
    val downTime = SystemClock.uptimeMillis()
    val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, px, py, 0).apply {
        source = android.view.InputDevice.SOURCE_TOUCHSCREEN
    }
    wv.dispatchTouchEvent(down)
    wv.postDelayed({
        val upTime = SystemClock.uptimeMillis()
        val up = MotionEvent.obtain(downTime, upTime, MotionEvent.ACTION_UP, px, py, 0).apply {
            source = android.view.InputDevice.SOURCE_TOUCHSCREEN
        }
        wv.dispatchTouchEvent(up)
        down.recycle()
        up.recycle()
    }, 40L)
}

@Keep
class AutoPpBridge(private val viewModel: MainViewModel) {
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

    @JavascriptInterface
    fun onStatus(status: String) {
        mainHandler.post { viewModel.onAutoPpStatusUpdate(status) }
    }

    @JavascriptInterface
    fun onCompleted() {
        mainHandler.post { viewModel.onAutoPpCompleted() }
    }

    @JavascriptInterface
    fun onFailed(reason: String) {
        mainHandler.post { viewModel.onAutoPpFailed(reason) }
    }

    @JavascriptInterface
    fun tapAtRatio(xRatio: Float, yRatio: Float) {
        mainHandler.post { viewModel.requestAutoPpNativeTap(xRatio, yRatio) }
    }
}

@Keep
class UidCheckBridge(private val viewModel: MainViewModel) {
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

    @JavascriptInterface
    fun onStatus(status: String) {
        mainHandler.post { viewModel.onUidCheckProgress(status) }
    }

    @JavascriptInterface
    fun onResults(liveRaw: String, deadRaw: String, isFinished: Boolean) {
        mainHandler.post { viewModel.onUidCheckResultsUpdated(liveRaw, deadRaw, isFinished) }
    }
}
