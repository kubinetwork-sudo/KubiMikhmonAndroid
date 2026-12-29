package id.kubinetwork.mikhmon

import android.content.Intent
import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.kubinetwork.mikhmon.data.BillingItem
import id.kubinetwork.mikhmon.data.DashboardData
import id.kubinetwork.mikhmon.data.RouterItem
import id.kubinetwork.mikhmon.data.CustomerSaveBody
import id.kubinetwork.mikhmon.routeros.RouterProfile
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.net.HttpURLConnection
import java.net.URL

class MainActivity : ComponentActivity() {
    private val updateDownloadReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != DownloadManager.ACTION_DOWNLOAD_COMPLETE) return
            val id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L)
            if (id < 0L) return
            val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val cursor = manager.query(DownloadManager.Query().setFilterById(id))
            val status = cursor.use {
                if (!it.moveToFirst()) return
                it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            }
            if (status != DownloadManager.STATUS_SUCCESSFUL) {
                Toast.makeText(context, "Update gagal diunduh. Silakan coba lagi.", Toast.LENGTH_LONG).show()
                return
            }
            val uri = manager.getUriForDownloadedFile(id) ?: run {
                Toast.makeText(context, "File update tidak ditemukan.", Toast.LENGTH_LONG).show()
                return
            }
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            runCatching { context.startActivity(installIntent) }.onFailure {
                Toast.makeText(context, "Izinkan pemasangan dari sumber ini untuk memasang update.", Toast.LENGTH_LONG).show()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
                    val settingsIntent = Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${context.packageName}")
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { context.startActivity(settingsIntent) }
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val filter = android.content.IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(updateDownloadReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(updateDownloadReceiver, filter)
        }
        setContent { KubiMikhmonApp() }
    }

    override fun onDestroy() {
        unregisterReceiver(updateDownloadReceiver)
        super.onDestroy()
    }
}

@Composable
fun KubiMikhmonApp(vm: MainViewModel = viewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    var updateInfo by remember { mutableStateOf<UpdateInfo?>(null) }
    var showDirectRouterDialog by remember { mutableStateOf(false) }
    var checkingUpdate by remember { mutableStateOf(false) }
    val updateScope = rememberCoroutineScope()

    fun checkForUpdate() {
        if (checkingUpdate) return
        updateScope.launch {
            checkingUpdate = true
            updateInfo = runCatching { findLatestUpdate() }.getOrNull()
            checkingUpdate = false
        }
    }

    LaunchedEffect(Unit) { checkForUpdate() }

    MaterialTheme {
        when {
            state.loading && !state.loggedIn && state.dashboard == null -> LoadingScreen()
            !state.loggedIn -> LoginScreen(state.error, state.loading, state.routers, state.routerProfiles, state.routerStatus, { showDirectRouterDialog = true }, vm::login, vm::selectRouter, vm::saveRouterProfile, vm::deleteRouterProfile, vm::testRouterConnection)
            else -> DashboardScreen(state.dashboard, state.billing, state.error, state.loading, state.selectedRouter, state.routers, vm::refresh, vm::logout, vm::confirmPayment, vm::isolationAction, vm::saveCustomer, vm::changeRouter, { checkForUpdate() }, checkingUpdate, state.routerProfiles, state.directRouter, state.routerStatus, vm::saveRouterProfile, vm::deleteRouterProfile, vm::testRouterConnection)
        }
    }
    updateInfo?.let { info ->
        UpdateDialog(info, onDismiss = { updateInfo = null })
    }
    if (!state.loggedIn && showDirectRouterDialog) {
        DirectRouterDialog(
            profiles = state.routerProfiles,
            active = state.directRouter,
            status = state.routerStatus,
            onDismiss = { showDirectRouterDialog = false },
            onSave = vm::saveRouterProfile,
            onDelete = vm::deleteRouterProfile,
            onTest = vm::testRouterConnection
        )
    }
}

@Serializable
private data class GithubAsset(val name: String = "", val browser_download_url: String = "")

@Serializable
private data class GithubRelease(
    val tag_name: String = "",
    val name: String = "",
    val html_url: String = "",
    val body: String = "",
    val assets: List<GithubAsset> = emptyList()
)

private data class UpdateInfo(
    val version: String,
    val notes: String,
    val downloadUrl: String,
    val apkAvailable: Boolean
)

private suspend fun findLatestUpdate(): UpdateInfo? = withContext(Dispatchers.IO) {
    val connection = URL("https://api.github.com/repos/kubinetwork-sudo/KubiMikhmonAndroid/releases/latest")
        .openConnection() as HttpURLConnection
    try {
        connection.requestMethod = "GET"
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        connection.setRequestProperty("User-Agent", "KubiMikhmonAndroid")
        connection.connectTimeout = 10_000
        connection.readTimeout = 10_000
        if (connection.responseCode !in 200..299) return@withContext null
        val release = Json { ignoreUnknownKeys = true }.decodeFromString<GithubRelease>(connection.inputStream.readBytes().toString(Charsets.UTF_8))
        val latest = release.tag_name.removePrefix("v").trim()
        if (latest.isBlank() || compareVersions(latest, BuildConfig.VERSION_NAME) <= 0) return@withContext null
        val apk = release.assets.firstOrNull { it.name.endsWith(".apk", ignoreCase = true) }
        UpdateInfo(latest, release.body, apk?.browser_download_url ?: release.html_url, apk != null)
    } finally {
        connection.disconnect()
    }
}

private fun compareVersions(left: String, right: String): Int {
    val a = left.split(".").map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
    val b = right.split(".").map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
    return (0 until maxOf(a.size, b.size)).firstNotNullOfOrNull { index ->
        val comparison = (a.getOrElse(index) { 0 }).compareTo(b.getOrElse(index) { 0 })
        comparison.takeIf { it != 0 }
    } ?: 0
}

@Composable
private fun UpdateDialog(info: UpdateInfo, onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Update tersedia") },
        text = {
            Column {
                Text("Versi baru ${info.version} tersedia.")
                if (info.notes.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(info.notes.take(600))
                }
            }
        },
        confirmButton = {
                Button(onClick = {
                if (info.apkAvailable) downloadUpdate(context, info)
                else context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(info.downloadUrl)))
                onDismiss()
            }) { Text(if (info.apkAvailable) "Unduh Update" else "Buka Release") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Nanti") } }
    )
}

private fun downloadUpdate(context: Context, info: UpdateInfo) {
    val fileName = "KubiMikhmon-${info.version}.apk"
    runCatching {
        val request = DownloadManager.Request(Uri.parse(info.downloadUrl))
            .setTitle("Update KubiMikhmon ${info.version}")
            .setDescription("Mengunduh APK terbaru")
            .setMimeType("application/vnd.android.package-archive")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, fileName)
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        manager.enqueue(request)
        Toast.makeText(context, "Update sedang diunduh. Buka notifikasi setelah selesai.", Toast.LENGTH_LONG).show()
    }.onFailure {
        Toast.makeText(context, "Gagal mengunduh update: ${it.message ?: "kesalahan jaringan"}", Toast.LENGTH_LONG).show()
    }
}

@Composable
private fun LoadingScreen() {
    Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
        CircularProgressIndicator()
        Spacer(Modifier.height(12.dp))
        Text("Memuat KubiMikhmon...")
    }
}

@Composable
private fun LoginScreen(
    error: String?, loading: Boolean, routers: List<RouterItem>,
    routerProfiles: List<RouterProfile>, routerStatus: String?,
    onOpenDirect: () -> Unit,
    onLogin: (String, String) -> Unit, onSelectRouter: (RouterItem) -> Unit,
    onSaveRouterProfile: (RouterProfile) -> Unit,
    onDeleteRouterProfile: (String) -> Unit,
    onTestRouterConnection: (RouterProfile) -> Unit
) {
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center) {
        Text("KubiMikhmon", style = MaterialTheme.typography.headlineMedium)
        Text("Login memakai akun Mikhmon hosting. Koneksi MikroTik diambil dari konfigurasi hosting.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(24.dp))
        OutlinedTextField(username, { username = it }, Modifier.fillMaxWidth(), label = { Text("Username Mikhmon hosting") }, singleLine = true)
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), label = { Text("Password Mikhmon hosting") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
        if (error != null) {
            Spacer(Modifier.height(12.dp))
            Text(error, color = MaterialTheme.colorScheme.error)
        }
        Spacer(Modifier.height(18.dp))
        Button(onClick = { onLogin(username, password) }, enabled = !loading, modifier = Modifier.fillMaxWidth()) {
            if (loading) CircularProgressIndicator(strokeWidth = 2.dp) else Text("Masuk")
        }
        OutlinedButton(onClick = onOpenDirect, enabled = !loading, modifier = Modifier.fillMaxWidth()) {
            Text("Koneksi RouterOS langsung")
        }
        if (routers.isNotEmpty()) {
            Spacer(Modifier.height(20.dp))
            Text("Pilih router", style = MaterialTheme.typography.titleMedium)
            routers.forEach { router ->
                OutlinedButton(onClick = { onSelectRouter(router) }, modifier = Modifier.fillMaxWidth()) {
                    Text(router.name.ifBlank { router.host.ifBlank { router.id } })
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DashboardScreen(
    dashboard: DashboardData?, billing: List<BillingItem>, error: String?, loading: Boolean,
    selectedRouter: RouterItem?, routers: List<RouterItem>,
    onRefresh: () -> Unit, onLogout: () -> Unit, onConfirmPayment: (String, String) -> Unit,
    onIsolationAction: (String, String) -> Unit, onSaveCustomer: (CustomerSaveBody) -> Unit,
    onChangeRouter: (RouterItem) -> Unit, onCheckUpdate: () -> Unit, checkingUpdate: Boolean,
    routerProfiles: List<RouterProfile>, directRouter: RouterProfile?, routerStatus: String?,
    onSaveRouterProfile: (RouterProfile) -> Unit, onDeleteRouterProfile: (String) -> Unit,
    onTestRouterConnection: (RouterProfile) -> Unit
) {
    var search by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf(BillingFilter.ALL) }
    var paymentTarget by remember { mutableStateOf<BillingItem?>(null) }
    var isolationTarget by remember { mutableStateOf<Pair<BillingItem, String>?>(null) }
    var editTarget by remember { mutableStateOf<BillingItem?>(null) }
    var showRouterDialog by remember { mutableStateOf(false) }
    var showDirectRouterDialog by remember { mutableStateOf(false) }
    val filteredBilling = billing.filter { item ->
        val needle = search.trim().lowercase()
        val matchesSearch = needle.isBlank() || listOf(item.customer_name, item.account, item.customer_phone, item.phone)
            .any { it.lowercase().contains(needle) }
        val matchesStatus = when (statusFilter) {
            BillingFilter.ALL -> true
            BillingFilter.PAID -> item.paid
            BillingFilter.UNPAID -> !item.paid
            BillingFilter.DEFERRED -> item.billing_status == "deferred"
            BillingFilter.LEAVE -> item.billing_status == "leave"
            BillingFilter.UNSET -> item.billing_status == "unset"
        }
        matchesSearch && matchesStatus
    }
    Scaffold(topBar = {
        TopAppBar(title = { Text("KubiMikhmon") }, actions = {
            TextButton(onClick = onRefresh) { Text("Refresh") }
            TextButton(onClick = { showRouterDialog = true }) { Text("Router") }
            TextButton(onClick = { showDirectRouterDialog = true }) { Text("Koneksi") }
            TextButton(onClick = onCheckUpdate, enabled = !checkingUpdate) { Text(if (checkingUpdate) "Cek..." else "Update") }
            TextButton(onClick = onLogout) { Text("Keluar") }
        })
    }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (error != null) item { ErrorBanner(error, onRefresh) }
            if (loading) item { CircularProgressIndicator() }
            item { DashboardCard(dashboard) }
            item { Text("Tagihan Pelanggan", style = MaterialTheme.typography.titleLarge) }
            item { BillingSummary(billing) }
            item {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Cari nama atau akun pelanggan") },
                    singleLine = true
                )
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = statusFilter == BillingFilter.ALL, onClick = { statusFilter = BillingFilter.ALL }, label = { Text("Semua") })
                    FilterChip(selected = statusFilter == BillingFilter.UNPAID, onClick = { statusFilter = BillingFilter.UNPAID }, label = { Text("Belum bayar") })
                    FilterChip(selected = statusFilter == BillingFilter.PAID, onClick = { statusFilter = BillingFilter.PAID }, label = { Text("Lunas") })
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = statusFilter == BillingFilter.DEFERRED, onClick = { statusFilter = BillingFilter.DEFERRED }, label = { Text("Ditunda") })
                    FilterChip(selected = statusFilter == BillingFilter.LEAVE, onClick = { statusFilter = BillingFilter.LEAVE }, label = { Text("Cuti") })
                    FilterChip(selected = statusFilter == BillingFilter.UNSET, onClick = { statusFilter = BillingFilter.UNSET }, label = { Text("Belum diatur") })
                }
            }
            if (filteredBilling.isEmpty()) item { Text("Tidak ada tagihan yang sesuai.") }
            items(filteredBilling) { billingItem ->
                BillingCard(
                    billingItem,
                    onConfirmPayment = { paymentTarget = billingItem },
                    onIsolationAction = { operation -> isolationTarget = billingItem to operation },
                    onEdit = { editTarget = billingItem }
                )
            }
        }
    }
    paymentTarget?.let { item ->
        PaymentMethodDialog(
            item = item,
            onDismiss = { paymentTarget = null },
            onConfirm = { method -> paymentTarget = null; onConfirmPayment(item.account, method) }
        )
    }
    isolationTarget?.let { (item, operation) ->
        IsolationDialog(
            item = item,
            operation = operation,
            onDismiss = { isolationTarget = null },
            onConfirm = { isolationTarget = null; onIsolationAction(item.account, operation) }
        )
    }
    editTarget?.let { item ->
        CustomerEditDialog(
            item = item,
            onDismiss = { editTarget = null },
            onSave = { body -> editTarget = null; onSaveCustomer(body) }
        )
    }
    if (showRouterDialog) {
        RouterConnectionDialog(
            selectedRouter = selectedRouter,
            routers = routers,
            onDismiss = { showRouterDialog = false },
            onSelect = { router -> showRouterDialog = false; onChangeRouter(router) }
        )
    }
    if (showDirectRouterDialog) {
        DirectRouterDialog(
            profiles = routerProfiles,
            active = directRouter,
            status = routerStatus,
            onDismiss = { showDirectRouterDialog = false },
            onSave = onSaveRouterProfile,
            onDelete = onDeleteRouterProfile,
            onTest = onTestRouterConnection
        )
    }
}

@Composable
private fun RouterConnectionDialog(
    selectedRouter: RouterItem?,
    routers: List<RouterItem>,
    onDismiss: () -> Unit,
    onSelect: (RouterItem) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Koneksi Router") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Router aktif: ${selectedRouter?.name ?: "Belum dipilih"}")
                Text("Host: ${selectedRouter?.host ?: "-"}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (routers.isEmpty()) {
                    Text("Tidak ada router dari Mobile API. Pastikan router KUBINETWORK sudah tersimpan di Mikhmon hosting.", color = MaterialTheme.colorScheme.error)
                } else {
                    routers.forEach { router ->
                        OutlinedButton(onClick = { onSelect(router) }, modifier = Modifier.fillMaxWidth()) {
                            Text(if (router.id == selectedRouter?.id) "âœ“ ${router.name.ifBlank { router.host }}" else router.name.ifBlank { router.host })
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Tutup") } }
    )
}

@Composable
private fun ErrorBanner(message: String, onRetry: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(message, color = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f))
            TextButton(onClick = onRetry) { Text("Coba Lagi") }
        }
    }
}

private enum class BillingFilter { ALL, PAID, UNPAID, DEFERRED, LEAVE, UNSET }

@Composable
private fun BillingSummary(items: List<BillingItem>) {
    val paid = items.count { it.paid }
    val unpaid = items.size - paid
    Card(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            horizontalArrangement = Arrangement.SpaceAround
        ) {
            SummaryValue("Total", items.size.toString())
            SummaryValue("Belum bayar", unpaid.toString())
            SummaryValue("Lunas", paid.toString())
        }
    }
}

@Composable
private fun SummaryValue(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleLarge)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun DashboardCard(data: DashboardData?) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text("Dashboard Router", style = MaterialTheme.typography.titleMedium)
            Text("RouterOS: ${data?.resource?.version ?: "-"}")
            Text("CPU: ${data?.resource?.cpuLoad ?: 0}%   |   Uptime: ${data?.resource?.uptime ?: "-"}")
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text("PPPoE: ${data?.pppoe_active ?: 0}/${data?.pppoe_total ?: 0} aktif")
            Text("Hotspot: ${data?.hotspot_active ?: 0}/${data?.hotspot_users ?: 0} aktif")
        }
    }
}

@Composable
private fun BillingCard(
    item: BillingItem,
    onConfirmPayment: () -> Unit,
    onIsolationAction: (String) -> Unit,
    onEdit: () -> Unit
) {
    val context = LocalContext.current
    val phone = item.customer_phone.ifBlank { item.phone }.filter { it.isDigit() }
    val receiptUrl = item.receipt_url.ifBlank { item.invoice_url }
    val message = buildBillingMessage(item, receiptUrl)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(item.customer_name.ifBlank { item.account }, style = MaterialTheme.typography.titleMedium)
            Text("Akun: ${item.account}")
            Text("Nominal: Rp${item.amount.ifBlank { "-" }}")
            Text("Jatuh tempo: ${item.due_date.ifBlank { "-" }}")
            Text("Status: ${billingStatusLabel(item)}")
            Text(
                if (item.online) "Koneksi: ONLINE" else "Koneksi: OFFLINE",
                color = if (item.online) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (item.payment_method.isNotBlank()) Text("Metode terakhir: ${item.payment_method}")
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onEdit) { Text("Edit Data Pelanggan") }
            if (!item.paid) {
                Spacer(Modifier.height(8.dp))
                Button(onClick = onConfirmPayment) { Text("Konfirmasi Pembayaran") }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = { onIsolationAction(if (item.isolated) "restore" else "isolate") }) {
                Text(if (item.isolated) "Pulihkan Pelanggan" else "Isolir Pelanggan")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    val encoded = URLEncoder.encode(message, StandardCharsets.UTF_8.name())
                    val target = if (phone.isNotBlank()) {
                        "https://api.whatsapp.com/send?phone=${normalizePhone(phone)}&text=$encoded"
                    } else {
                        "https://api.whatsapp.com/send?text=$encoded"
                    }
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target)))
                    }.onFailure {
                        Toast.makeText(context, "WhatsApp tidak tersedia di perangkat ini.", Toast.LENGTH_LONG).show()
                    }
                }) { Text("Kirim WhatsApp") }
                OutlinedButton(onClick = {
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, message)
                    }
                    context.startActivity(Intent.createChooser(shareIntent, "Bagikan tagihan"))
                }) { Text("Bagikan") }
            }
            if (receiptUrl.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(receiptUrl))) }) { Text("Buka Struk") }
                    OutlinedButton(onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText("Link struk elektronik", receiptUrl))
                        Toast.makeText(context, "Link struk disalin.", Toast.LENGTH_SHORT).show()
                    }) { Text("Salin Link") }
                }
            }
            if (phone.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = {
                    context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${normalizePhone(phone)}")))
                }) { Text("Telepon Pelanggan") }
            }
        }
    }
}

private fun billingStatusLabel(item: BillingItem): String = when {
    item.paid || item.billing_status == "paid" -> "LUNAS"
    item.billing_status == "deferred" -> "DITUNDA"
    item.billing_status == "leave" -> "CUTI"
    item.billing_status == "unset" -> "BELUM DIATUR"
    else -> "BELUM TERBAYAR"
}

@Composable
private fun PaymentMethodDialog(item: BillingItem, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    val methods = listOf(
        "cash" to "Cash",
        "bri_transfer" to "Transfer BRI",
        "shopeepay" to "ShopeePay",
        "dana" to "DANA",
        "qris_gopay" to "QRIS / GoPay"
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Konfirmasi pembayaran") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(item.customer_name.ifBlank { item.account })
                methods.forEach { (key, label) ->
                    OutlinedButton(onClick = { onConfirm(key) }, modifier = Modifier.fillMaxWidth()) { Text(label) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}

@Composable
private fun IsolationDialog(
    item: BillingItem,
    operation: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val isolate = operation == "isolate"
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isolate) "Isolir pelanggan?" else "Pulihkan pelanggan?") },
        text = {
            Text(
                if (isolate) "Akun ${item.account} akan dipindahkan ke profil isolir."
                else "Profil normal akun ${item.account} akan dipulihkan di MikroTik."
            )
        },
        confirmButton = { Button(onClick = onConfirm) { Text(if (isolate) "Isolir" else "Pulihkan") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}

@Composable
private fun CustomerEditDialog(
    item: BillingItem,
    onDismiss: () -> Unit,
    onSave: (CustomerSaveBody) -> Unit
) {
    var name by remember(item.account) { mutableStateOf(item.customer_name) }
    var phone by remember(item.account) { mutableStateOf(item.customer_phone.ifBlank { item.phone }) }
    var startDate by remember(item.account) { mutableStateOf(item.start_date) }
    var dueDate by remember(item.account) { mutableStateOf(item.due_date) }
    var amount by remember(item.account) { mutableStateOf(item.amount) }
    var status by remember(item.account) { mutableStateOf(if (item.paid) "paid" else item.billing_status) }
    var autoIsolir by remember(item.account) { mutableStateOf(item.auto_isolir) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit pelanggan ${item.account}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Nama pelanggan") }, singleLine = true)
                OutlinedTextField(phone, { phone = it }, label = { Text("Nomor WhatsApp") }, singleLine = true)
                OutlinedTextField(startDate, { startDate = it }, label = { Text("Mulai (YYYY-MM-DD)") }, singleLine = true)
                OutlinedTextField(dueDate, { dueDate = it }, label = { Text("Jatuh tempo (YYYY-MM-DD)") }, singleLine = true)
                OutlinedTextField(amount, { amount = it.filter(Char::isDigit) }, label = { Text("Nominal") }, singleLine = true)
                Text("Status: ${if (status == "paid") "LUNAS" else "BELUM BAYAR"}")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { status = "unpaid" }) { Text("Belum bayar") }
                    OutlinedButton(onClick = { status = "paid" }) { Text("Lunas") }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.Checkbox(checked = autoIsolir, onCheckedChange = { autoIsolir = it })
                    Text("Auto isolir")
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                onSave(CustomerSaveBody(item.account, name.trim(), phone.trim(), startDate.trim(), dueDate.trim(), amount.trim(), status, autoIsolir))
            }, enabled = name.isNotBlank()) { Text("Simpan") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}

private fun normalizePhone(phone: String): String = when {
    phone.startsWith("0") -> "62${phone.drop(1)}"
    phone.startsWith("8") -> "62$phone"
    else -> phone
}

private fun buildBillingMessage(item: BillingItem, receiptUrl: String): String = buildString {
    appendLine("PT. PERSADA DATA MULTIMEDIA")
    appendLine()
    appendLine("Yth. Bapak / Ibu ${item.customer_name.ifBlank { item.account }}")
    appendLine("Pemberitahuan tagihan pelanggan")
    appendLine("Akun: ${item.account}")
    appendLine("Nominal: Rp${item.amount.ifBlank { "0" }}")
    appendLine("Jatuh tempo: ${item.due_date.ifBlank { "-" }}")
    appendLine("Status: ${if (item.paid) "LUNAS" else "BELUM TERBAYAR"}")
    if (receiptUrl.isNotBlank()) {
        appendLine()
        appendLine("Struk elektronik: $receiptUrl")
    }
}


