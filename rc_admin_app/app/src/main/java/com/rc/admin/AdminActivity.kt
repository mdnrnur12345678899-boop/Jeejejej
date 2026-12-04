package com.rc.admin

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.util.UUID

class AdminActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color(0xFF38BDF8),
                    background = Color(0xFF020617),
                    surface = Color(0xFF0F172A)
                )
            ) {
                AdminDashboardScreen(
                    onOpenMainApp = {
                        val launchIntent = packageManager.getLaunchIntentForPackage("com.rc.tools.rctools")
                        if (launchIntent != null) {
                            startActivity(launchIntent)
                        } else {
                            Toast.makeText(this, "RCcreateFB অ্যাপটি ইনস্টল করা নেই", Toast.LENGTH_SHORT).show()
                        }
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminDashboardScreen(
    onOpenMainApp: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var isLoading by remember { mutableStateOf(true) }
    var authStatusText by remember { mutableStateOf("Logging in automatically...") }

    var appEnabled by remember { mutableStateOf(true) }
    var noticeMessage by remember { mutableStateOf(AdminFirebaseConfig.DEFAULT_OFF_NOTICE) }
    var telegramUrl by remember { mutableStateOf(AdminFirebaseConfig.DEFAULT_TELEGRAM_URL) }

    var baseUrls by remember { mutableStateOf<List<BaseUrlItem>>(emptyList()) }
    var newUrlName by remember { mutableStateOf("") }
    var newUrlAddress by remember { mutableStateOf("") }

    var isSavingStatus by remember { mutableStateOf(false) }
    var syncFeedback by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    LaunchedEffect(Unit) {
        isLoading = true
        val token = FirebaseAdminManager.getOrFetchAdminToken(context)
        authStatusText = if (token != null) {
            "Logged in: ${AdminFirebaseConfig.ADMIN_EMAIL}"
        } else {
            "Auth Failed! Check Network"
        }
        val status = FirebaseAdminManager.fetchAppControlStatus(context)
        appEnabled = status.isEnabled
        noticeMessage = status.noticeMessage
        telegramUrl = status.telegramUrl
        baseUrls = FirebaseAdminManager.fetchBaseUrls(context)
        isLoading = false
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFDC2626)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.AdminPanelSettings,
                                contentDescription = "Admin",
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "RC ADMIN",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 18.sp,
                                color = Color.White
                            )
                            Text(
                                text = authStatusText,
                                fontSize = 11.sp,
                                color = Color(0xFF10B981)
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = {
                        scope.launch {
                            isLoading = true
                            val status = FirebaseAdminManager.fetchAppControlStatus(context)
                            appEnabled = status.isEnabled
                            noticeMessage = status.noticeMessage
                            telegramUrl = status.telegramUrl
                            baseUrls = FirebaseAdminManager.fetchBaseUrls(context)
                            isLoading = false
                            Toast.makeText(context, "রিফ্রেশ সম্পন্ন", Toast.LENGTH_SHORT).show()
                        }
                    }) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Refresh",
                            tint = Color(0xFF38BDF8)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color(0xFF0F172A)
                )
            )
        },
        containerColor = Color(0xFF020617)
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (isLoading) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color(0xFF38BDF8), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("Firebase থেকে ডাটা লোড হচ্ছে...", color = Color(0xFF94A3B8), fontSize = 13.sp)
                    }
                }
            }

            syncFeedback?.let { (ok, msg) ->
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (ok) Color(0xFF065F46) else Color(0xFF991B1B)
                        )
                    ) {
                        Text(
                            text = if (ok) "✅ $msg" else "⚠️ $msg",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }

            // App Status Switch Banner
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (appEnabled) Color(0xFF064E3B) else Color(0xFF7F1D1D)
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (appEnabled) "🟢 মেইন অ্যাপ সক্রিয় (ON)" else "🔴 মেইন অ্যাপ বন্ধ (OFF)",
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                color = Color.White
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = if (appEnabled)
                                    "RCcreateFB অ্যাপ স্বাভাবিকভাবে চলছে।"
                                else
                                    "RCcreateFB অ্যাপ বন্ধ থাকবে এবং নোটিস দেখাবে।",
                                fontSize = 12.sp,
                                color = Color(0xFFE2E8F0)
                            )
                        }

                        Switch(
                            checked = appEnabled,
                            enabled = !isSavingStatus,
                            onCheckedChange = { checked ->
                                val previous = appEnabled
                                appEnabled = checked
                                scope.launch {
                                    isSavingStatus = true
                                    val (ok, msg) = FirebaseAdminManager.saveAppControlStatus(
                                        context = context,
                                        isEnabled = checked,
                                        noticeMessage = noticeMessage,
                                        telegramUrl = telegramUrl
                                    )
                                    isSavingStatus = false
                                    if (!ok) {
                                        appEnabled = previous
                                    }
                                    syncFeedback = ok to msg
                                    Toast.makeText(context, if (ok) "✅ $msg" else "⚠️ $msg", Toast.LENGTH_LONG).show()
                                }
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = Color(0xFF10B981),
                                uncheckedThumbColor = Color.White,
                                uncheckedTrackColor = Color(0xFFDC2626)
                            )
                        )
                    }
                }
            }

            // Notice & Telegram Settings
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.PowerSettingsNew,
                                contentDescription = null,
                                tint = Color(0xFF38BDF8),
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "অ্যাপ অন/অফ ও নোটিস সেটিংস",
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = Color.White
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        Text("অফ থাকলে যে নোটিস দেখাবে:", fontSize = 12.sp, color = Color(0xFF94A3B8))
                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedTextField(
                            value = noticeMessage,
                            onValueChange = { noticeMessage = it },
                            modifier = Modifier.fillMaxWidth(),
                            minLines = 2,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedBorderColor = Color(0xFF38BDF8),
                                unfocusedBorderColor = Color(0xFF334155),
                                focusedContainerColor = Color(0xFF1E293B),
                                unfocusedContainerColor = Color(0xFF1E293B)
                            ),
                            shape = RoundedCornerShape(10.dp)
                        )

                        Spacer(modifier = Modifier.height(10.dp))
                        Text("টেলিগ্রাম চ্যানেল লিংক (@rciasin):", fontSize = 12.sp, color = Color(0xFF94A3B8))
                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedTextField(
                            value = telegramUrl,
                            onValueChange = { telegramUrl = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedBorderColor = Color(0xFF38BDF8),
                                unfocusedBorderColor = Color(0xFF334155),
                                focusedContainerColor = Color(0xFF1E293B),
                                unfocusedContainerColor = Color(0xFF1E293B)
                            ),
                            shape = RoundedCornerShape(10.dp)
                        )

                        Spacer(modifier = Modifier.height(14.dp))
                        Button(
                            onClick = {
                                scope.launch {
                                    isSavingStatus = true
                                    val (ok, msg) = FirebaseAdminManager.saveAppControlStatus(
                                        context = context,
                                        isEnabled = appEnabled,
                                        noticeMessage = noticeMessage,
                                        telegramUrl = telegramUrl
                                    )
                                    isSavingStatus = false
                                    syncFeedback = ok to msg
                                    Toast.makeText(context, if (ok) "✅ $msg" else "⚠️ $msg", Toast.LENGTH_LONG).show()
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (appEnabled) Color(0xFF0284C7) else Color(0xFFDC2626)
                            ),
                            shape = RoundedCornerShape(10.dp),
                            enabled = !isSavingStatus
                        ) {
                            if (isSavingStatus) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                                Spacer(modifier = Modifier.width(8.dp))
                            }
                            Text("স্ট্যাটাস ও নোটিস সেভ করুন", fontWeight = FontWeight.Bold, color = Color.White)
                        }
                    }
                }
            }

            // Multiple Base URLs Section
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Language,
                                contentDescription = null,
                                tint = Color(0xFF10B981),
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = "Multiple Base URL ম্যানেজার",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    color = Color.White
                                )
                                Text(
                                    text = "যতগুলো URL যোগ করবেন সব মেইন অ্যাপে কার্যকরী থাকবে",
                                    fontSize = 11.sp,
                                    color = Color(0xFF94A3B8)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        baseUrls.forEachIndexed { index, item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                                    .background(Color(0xFF1E293B), RoundedCornerShape(8.dp))
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(if (item.isEnabled) Color(0xFF10B981) else Color(0xFFEF4444))
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.name, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = Color.White)
                                    Text(item.url, fontSize = 11.sp, color = Color(0xFF38BDF8))
                                }

                                Switch(
                                    checked = item.isEnabled,
                                    onCheckedChange = { checked ->
                                        val updated = baseUrls.mapIndexed { i, old ->
                                            if (i == index) old.copy(isEnabled = checked) else old
                                        }
                                        baseUrls = updated
                                        scope.launch {
                                            val (ok, msg) = FirebaseAdminManager.saveBaseUrls(context, updated)
                                            if (!ok) Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = Color.White,
                                        checkedTrackColor = Color(0xFF10B981)
                                    )
                                )

                                IconButton(
                                    onClick = {
                                        if (baseUrls.size > 1) {
                                            val updated = baseUrls.filterIndexed { i, _ -> i != index }
                                            baseUrls = updated
                                            scope.launch {
                                                val (ok, msg) = FirebaseAdminManager.saveBaseUrls(context, updated)
                                                Toast.makeText(context, if (ok) "URL সরানো হয়েছে" else msg, Toast.LENGTH_SHORT).show()
                                            }
                                        } else {
                                            Toast.makeText(context, "কমপক্ষে ১টি URL রাখা আবশ্যক", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Delete,
                                        contentDescription = "Delete",
                                        tint = Color(0xFFEF4444),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        Text("নতুন Base URL যুক্ত করুন:", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFCBD5E1))
                        Spacer(modifier = Modifier.height(6.dp))

                        OutlinedTextField(
                            value = newUrlName,
                            onValueChange = { newUrlName = it },
                            label = { Text("সার্ভার নাম (যেমন: Server 2)", fontSize = 12.sp) },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedBorderColor = Color(0xFF10B981),
                                unfocusedBorderColor = Color(0xFF334155),
                                focusedContainerColor = Color(0xFF1E293B),
                                unfocusedContainerColor = Color(0xFF1E293B)
                            ),
                            shape = RoundedCornerShape(8.dp)
                        )

                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedTextField(
                            value = newUrlAddress,
                            onValueChange = { newUrlAddress = it },
                            label = { Text("URL (https://...)", fontSize = 12.sp) },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedBorderColor = Color(0xFF10B981),
                                unfocusedBorderColor = Color(0xFF334155),
                                focusedContainerColor = Color(0xFF1E293B),
                                unfocusedContainerColor = Color(0xFF1E293B)
                            ),
                            shape = RoundedCornerShape(8.dp)
                        )

                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = {
                                val cleanUrl = newUrlAddress.trim()
                                val cleanName = if (newUrlName.isNotBlank()) newUrlName.trim() else "Server ${baseUrls.size + 1}"
                                if (cleanUrl.startsWith("http://") || cleanUrl.startsWith("https://")) {
                                    val newItem = BaseUrlItem(
                                        id = UUID.randomUUID().toString().take(8),
                                        name = cleanName,
                                        url = cleanUrl,
                                        isEnabled = true
                                    )
                                    val updated = baseUrls + newItem
                                    baseUrls = updated
                                    newUrlName = ""
                                    newUrlAddress = ""
                                    scope.launch {
                                        val (ok, msg) = FirebaseAdminManager.saveBaseUrls(context, updated)
                                        Toast.makeText(context, if (ok) "✅ $msg" else "⚠️ $msg", Toast.LENGTH_LONG).show()
                                    }
                                } else {
                                    Toast.makeText(context, "সঠিক URL প্রদান করুন (https://...)", Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF059669)),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Base URL যোগ করুন", fontWeight = FontWeight.Bold, color = Color.White)
                        }
                    }
                }
            }

            item {
                OutlinedButton(
                    onClick = onOpenMainApp,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFF38BDF8))
                ) {
                    Text("🚀 RCcreateFB (Main App) ওপেন করুন", fontWeight = FontWeight.Bold)
                }
                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }
}
