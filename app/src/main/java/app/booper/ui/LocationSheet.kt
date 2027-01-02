package app.booper.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.engine.Native

/** Send where you are once, or live for a chosen time (WhatsApp and Telegram). */
@Composable
internal fun LocationSheet(key: String, canLive: Boolean, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    // seconds asked for while the permission question is open; -1: none
    var wanted by rememberSaveable { mutableStateOf(-1) }
    var custom by remember { mutableStateOf("") }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        val s = wanted; wanted = -1
        if (s >= 0 && r.values.any { it }) { Native.shareLocation(key, s); onDismiss() }
        else if (s >= 0) Toast.makeText(ctx, L("Location unavailable (allow location permission)"), Toast.LENGTH_SHORT).show()
    }
    fun go(seconds: Int) {
        val perms = arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION)
        if (perms.any { ctx.checkSelfPermission(it) == android.content.pm.PackageManager.PERMISSION_GRANTED }) { Native.shareLocation(key, seconds); onDismiss() }
        else { wanted = seconds; ask.launch(perms) }
    }
    AlertDialog(onDismissRequest = onDismiss, containerColor = Color.Black, title = { Text(L("Location")) },
        confirmButton = { TextButton(onDismiss) { Text(L("Cancel")) } },
        text = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Pill(L("Send current location"), false) { go(0) }
                if (canLive) {
                    Text(L("Share live location"), fontSize = 13.sp)
                    if (app.booper.data.Store.account(key.substringBefore('|'))?.network == app.booper.data.Network.WHATSAPP)
                        Text(L("In WhatsApp's own app the others may see it as ended right away."), fontSize = 12.sp, color = Color(0xFFFF9F6B))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Pill(L("15 min"), false) { go(15 * 60) }
                        Pill(L("1 hour"), false) { go(3600) }
                        Pill(L("8 hours"), false) { go(8 * 3600) }
                    }
                    OutlinedTextField(custom, { custom = it.filter(Char::isDigit).take(4) }, Modifier.fillMaxWidth(), label = { Text(L("Custom, in minutes")) }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    val minutes = custom.toIntOrNull() ?: 0
                    if (minutes > 0) Pill(L("Start")  + " · " + minutes.coerceAtMost(1440) + " " + L("min"), false) { go(minutes.coerceAtMost(1440) * 60) }
                }
            }
        })
}
