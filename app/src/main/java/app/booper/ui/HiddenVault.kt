package app.booper.ui

import android.util.Base64
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.data.Store
import app.booper.engine.Engine
import app.booper.engine.Notifier
import app.booper.engine.Vault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Chats that show up nowhere until the vault is opened with its own PIN. Only a salted hash of the PIN is stored. */
object HiddenVault {
    const val SPACE = "vault"
    /** What the PIN is asked for: "" to look into the vault, "hide:<chat>" to put a chat in, or a chat to open. */
    var ask by mutableStateOf<String?>(null)
    private fun sp() = Engine.appContext().getSharedPreferences("booper", 0)
    val hasPin: Boolean get() = !sp().getString("vaultHash", "").isNullOrEmpty()

    fun setPin(pin: String) {
        val salt = Vault.random(16)
        sp().edit().putString("vaultHash", b64(Vault.key(pin, salt))).putString("vaultSalt", b64(salt)).putInt("vaultFails", 0).putLong("vaultWait", 0).apply()
    }
    /** After five wrong tries there is a pause that gets longer each time. */
    fun waitSeconds(): Long = ((sp().getLong("vaultWait", 0) - System.currentTimeMillis()) / 1000).coerceIn(0, 3600)
    fun check(pin: String): Boolean {
        if (waitSeconds() > 0) return false
        val salt = Base64.decode(sp().getString("vaultSalt", ""), Base64.NO_WRAP); val want = Base64.decode(sp().getString("vaultHash", ""), Base64.NO_WRAP)
        if (java.security.MessageDigest.isEqual(Vault.key(pin, salt), want)) { sp().edit().putInt("vaultFails", 0).apply(); return true }
        val n = sp().getInt("vaultFails", 0) + 1
        sp().edit().putInt("vaultFails", n).apply { if (n >= 5) putLong("vaultWait", System.currentTimeMillis() + (30_000L shl (n - 5).coerceAtMost(6))) }.apply()
        return false
    }
    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)

    fun hide(key: String, on: Boolean) = Store.linked(key).forEach { k ->
        Store.editMeta(k) { it.copy(hidden = on, pinned = if (on) false else it.pinned) }
        if (on) Notifier.forget(k)
    }
    /** Hides at once when there is a PIN already, otherwise one is chosen first. */
    fun put(key: String) { if (hasPin) hide(key, true) else ask = "hide:$key" }

    fun isOpen(): Boolean = Ui.space == SPACE || Nav.mainStack.any { s -> (s is Screen.Chat && Store.meta(s.key).hidden) || (s is Screen.ChatInfo && Store.meta(s.key).hidden) }
    fun close() { if (isOpen()) { Ui.space = "inbox"; Ui.query = ""; Ui.searching = false; Ui.sheetFor = null; Nav.mainStack.apply { while (size > 1) removeAt(lastIndex) } } }

    fun passed(what: String) {
        when {
            what.startsWith("hide:") -> hide(what.drop(5), true)
            what.isEmpty() -> { Nav.home(); Ui.searching = false; Ui.query = ""; Ui.filter = "all"; Ui.space = SPACE }
            else -> { Ui.space = SPACE; Nav.openChat(what) }
        }
    }
}

@Composable
fun VaultDialog() {
    val what = HiddenVault.ask ?: return
    val make = remember(what) { !HiddenVault.hasPin }
    var pin by remember(what) { mutableStateOf("") }
    var again by remember(what) { mutableStateOf("") }
    var err by remember(what) { mutableStateOf("") }
    var busy by remember(what) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun go() {
        if (busy) return
        if (make && pin.length < 4) { err = L("At least 4 digits"); return }
        if (make && pin != again) { err = L("The two PINs are different"); return }
        HiddenVault.waitSeconds().takeIf { !make && it > 0 }?.let { err = L("Too many wrong tries, wait %d seconds").format(it); return }
        busy = true
        scope.launch {
            val ok = withContext(Dispatchers.Default) { if (make) { HiddenVault.setPin(pin); true } else HiddenVault.check(pin) }
            busy = false
            if (ok) { HiddenVault.ask = null; HiddenVault.passed(what) } else { pin = ""; err = L("Wrong PIN") }
        }
    }
    AlertDialog(onDismissRequest = { HiddenVault.ask = null }, title = { Text(if (make) L("PIN for the hidden vault") else L("Hidden vault")) }, text = {
        Column {
            if (make) Text(L("Choose a PIN that is not your phone's. If you forget it, the chats in the vault cannot be opened in Booper any more."), fontSize = 14.sp)
            PinField(pin, L("PIN")) { pin = it; err = "" }
            if (make) PinField(again, L("PIN again")) { again = it; err = "" }
            if (err.isNotEmpty()) Text(err, Modifier.padding(top = 8.dp), color = Color(0xFFFF6B6B), fontSize = 13.sp)
        }
    }, confirmButton = { TextButton({ go() }, enabled = pin.isNotEmpty() && !busy) { Text(if (busy) L("Working…") else if (make) L("Save") else L("Open")) } },
        dismissButton = { TextButton({ HiddenVault.ask = null }) { Text(L("Cancel")) } })
}

@Composable
private fun PinField(v: String, label: String, onChange: (String) -> Unit) =
    OutlinedTextField(v, { t -> onChange(t.filter { it.isDigit() }.take(12)) }, Modifier.padding(top = 10.dp), label = { Text(label) }, singleLine = true,
        visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
