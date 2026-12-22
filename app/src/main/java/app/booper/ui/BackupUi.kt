package app.booper.ui

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.engine.AutoBackup

/** Settings row of the weekly encrypted backup. */
@Composable
fun AutoBackupRow() {
    val ctx = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    var ask by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var pass by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    fun now() {
        busy = true
        AutoBackup.run { err -> busy = false; tick++; Toast.makeText(ctx, if (err == null) L("Backup saved") else L("Backup failed") + ": " + L(err), Toast.LENGTH_LONG).show() }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { u: Uri? ->
        val p = pass; pass = ""
        if (u != null && p.isNotEmpty()) {
            busy = true
            Thread {
                val r = runCatching { AutoBackup.turnOn(u, p) }
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    busy = false; tick++
                    if (r.isSuccess) now() else Toast.makeText(ctx, L("Could not write to the backup folder"), Toast.LENGTH_LONG).show()
                }
            }.start()
        }
    }
    val sub = remember(tick, busy) {
        when {
            busy -> L("Working…")
            !AutoBackup.on -> L("Off")
            AutoBackup.failed.isNotBlank() -> L("Backup failed") + ": " + L(AutoBackup.failed)
            AutoBackup.last == 0L -> L("On")
            else -> L("Last backup") + ": " + java.text.SimpleDateFormat("dd.MM.yyyy HH:mm", java.util.Locale.getDefault()).format(java.util.Date(AutoBackup.last))
        }
    }
    MenuRow(Icons.Outlined.Lock, L("Weekly encrypted backup"), sub = sub) { if (!busy) { if (AutoBackup.on) menu = true else ask = true } }
    if (menu) AlertDialog(onDismissRequest = { menu = false }, containerColor = Color.Black, title = { Text(L("Weekly encrypted backup")) },
        text = { Text(L("The last three backups are kept in the folder you picked.")) },
        confirmButton = { TextButton({ menu = false; now() }) { Text(L("Back up now")) } },
        dismissButton = { TextButton({ menu = false; AutoBackup.turnOff(); tick++ }) { Text(L("Turn off")) } })
    if (ask) {
        var a by remember { mutableStateOf("") }
        var b by remember { mutableStateOf("") }
        val ok = a.length >= 6 && a == b
        AlertDialog(onDismissRequest = { ask = false }, containerColor = Color.Black, title = { Text(L("Weekly encrypted backup")) }, text = {
            Column {
                Text(L("Choose a password (at least 6 characters), then a folder. Without the password the backup cannot be opened, and nobody can reset it."), fontSize = 14.sp)
                Password(a, L("Password")) { a = it }
                Password(b, L("Password again")) { b = it }
            }
        }, confirmButton = { TextButton({ pass = a; ask = false; runCatching { pick.launch(null) } }, enabled = ok) { Text(L("Choose folder")) } },
            dismissButton = { TextButton({ ask = false }) { Text(L("Cancel")) } })
    }
}

/** Asks for the password of an encrypted backup that is about to be restored. */
@Composable
fun BackupPasswordDialog(onDismiss: () -> Unit, onOk: (String) -> Unit) {
    var p by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = onDismiss, containerColor = Color.Black, title = { Text(L("Password of this backup")) }, text = { Password(p, L("Password")) { p = it } },
        confirmButton = { TextButton({ onOk(p) }, enabled = p.isNotEmpty()) { Text(L("Restore backup")) } }, dismissButton = { TextButton(onDismiss) { Text(L("Cancel")) } })
}

@Composable
private fun Password(v: String, label: String, onChange: (String) -> Unit) = OutlinedTextField(v, onChange, Modifier.fillMaxWidth().padding(top = 10.dp), label = { Text(label) }, singleLine = true,
    visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
