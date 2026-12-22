package app.booper.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.engine.MsgTranslate
import app.booper.engine.VoiceText

/** Who writes voice messages out, and the speech models kept on the phone. */
@Composable
fun VoiceTextDialog(onDismiss: () -> Unit) {
    var engine by remember { mutableStateOf(VoiceText.engine) }
    var lang by remember { mutableStateOf(VoiceText.lang) }
    val changed = VoiceText.changed.intValue
    val ais = remember { VoiceText.aiAccounts().distinctBy { it.network } }
    val dim = MaterialTheme.colorScheme.onSurfaceVariant
    fun use(v: String) { engine = v; VoiceText.engine = v }
    @Composable fun choice(on: Boolean, title: String, sub: String, pick: () -> Unit) {
        Row(Modifier.fillMaxWidth().clickable(onClick = pick), verticalAlignment = Alignment.CenterVertically) {
            RadioButton(on, pick)
            Column(Modifier.weight(1f).padding(vertical = 6.dp)) { Text(title); Text(sub, fontSize = 12.sp, color = dim) }
        }
    }
    AlertDialog(onDismissRequest = onDismiss, confirmButton = { TextButton(onDismiss) { Text(L("Close")) } }, title = { Text(L("Voice to text")) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            // a chosen account that is gone counts as the phone
            val byPhone = ais.none { it.network.id == engine }
            choice(byPhone, L("On this phone"), L("Private, but understands less")) { use("phone") }
            ais.forEach { a -> choice(engine == a.network.id, a.network.title, L("Understands much better; the audio is sent to this service with your key")) { use(a.network.id) } }
            if (ais.isEmpty()) Text(L("For better results add a ChatGPT or Gemini key under Accounts. Claude cannot take audio."), fontSize = 12.sp, color = dim, modifier = Modifier.padding(vertical = 6.dp))
            Spacer(Modifier.height(10.dp))
            Text(L("Language and speech models"), fontSize = 13.sp, color = dim)
            Text(L("Vosk has one Turkish model (small) and no multilingual one."), fontSize = 12.sp, color = dim)
            VoiceText.packs.forEach { p ->
                val got = remember(p.code, changed) { VoiceText.installed(p) }
                val mb = VoiceText.downloading[p.code]
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(lang == p.code, { lang = p.code; VoiceText.lang = p.code })
                    Column(Modifier.weight(1f).clickable { lang = p.code; VoiceText.lang = p.code }.padding(vertical = 6.dp)) {
                        Text(MsgTranslate.name(p.code))
                        Text(if (mb != null) "$mb / ${p.mb} MB" else "${p.mb} MB" + if (got) " · " + L("Downloaded") else "", fontSize = 12.sp, color = dim)
                        if (mb != null) LinearProgressIndicator(progress = { (mb.toFloat() / p.mb).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                    }
                    when {
                        mb != null -> IconButton({ VoiceText.cancel(p.code) }) { Icon(Icons.Outlined.Close, L("Cancel")) }
                        got -> IconButton({ VoiceText.delete(p) }) { Icon(Icons.Outlined.Delete, L("Delete")) }
                        else -> IconButton({ VoiceText.download(p) }) { Icon(Icons.Outlined.Download, L("Download")) }
                    }
                }
            }
        }
    })
}
