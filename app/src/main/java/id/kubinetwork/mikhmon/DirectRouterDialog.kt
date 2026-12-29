package id.kubinetwork.mikhmon

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import id.kubinetwork.mikhmon.routeros.RouterProfile
import java.util.UUID

@Composable
fun DirectRouterDialog(
    profiles: List<RouterProfile>,
    active: RouterProfile?,
    status: String?,
    onDismiss: () -> Unit,
    onSave: (RouterProfile) -> Unit,
    onDelete: (String) -> Unit,
    onTest: (RouterProfile) -> Unit
) {
    var selected by remember { mutableStateOf(active ?: profiles.firstOrNull()) }
    var name by remember(selected?.id) { mutableStateOf(selected?.name.orEmpty()) }
    var host by remember(selected?.id) { mutableStateOf(selected?.host.orEmpty()) }
    var port by remember(selected?.id) { mutableStateOf(selected?.port?.toString() ?: "8729") }
    var username by remember(selected?.id) { mutableStateOf(selected?.username.orEmpty()) }
    var password by remember(selected?.id) { mutableStateOf(selected?.password.orEmpty()) }
    var useTls by remember(selected?.id) { mutableStateOf(selected?.useTls ?: true) }
    var caPem by remember(selected?.id) { mutableStateOf(selected?.caCertificatePem.orEmpty()) }
    fun profile() = RouterProfile(
        id = selected?.id ?: UUID.randomUUID().toString(),
        name = name.trim().ifBlank { host.trim() },
        host = host.trim(),
        port = port.toIntOrNull() ?: if (useTls) 8729 else 8728,
        username = username,
        password = password,
        useTls = useTls,
        caCertificatePem = caPem
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Koneksi RouterOS langsung") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (profiles.isNotEmpty()) {
                    Text("Profil tersimpan")
                    profiles.forEach { item ->
                        OutlinedButton(onClick = { selected = item }, modifier = Modifier.fillMaxWidth()) {
                            Text(if (item.id == active?.id) "âœ“ ${item.name}" else item.name)
                        }
                    }
                }
                OutlinedTextField(name, { name = it }, label = { Text("Nama profil") }, singleLine = true)
                OutlinedTextField(host, { host = it }, label = { Text("Host / IP MikroTik") }, singleLine = true)
                OutlinedTextField(port, { port = it.filter(Char::isDigit) }, label = { Text("Port (8729 SSL / 8728 non-SSL)") }, singleLine = true)
                OutlinedTextField(username, { username = it }, label = { Text("Username RouterOS") }, singleLine = true)
                OutlinedTextField(password, { password = it }, label = { Text("Password RouterOS") }, singleLine = true)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = useTls, onCheckedChange = { useTls = it })
                    Text("Gunakan API-SSL dengan validasi sertifikat")
                }
                OutlinedTextField(caPem, { caPem = it }, label = { Text("CA certificate PEM (opsional)") }, minLines = 2)
                if (!status.isNullOrBlank()) Text(status)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { onTest(profile()) }, enabled = host.isNotBlank() && username.isNotBlank()) { Text("Test Koneksi") }
                    OutlinedButton(onClick = { onSave(profile()) }, enabled = host.isNotBlank() && username.isNotBlank()) { Text("Simpan") }
                }
                if (selected != null) {
                    TextButton(onClick = { onDelete(selected!!.id); selected = null }) { Text("Hapus profil") }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Tutup") } }
    )
}

