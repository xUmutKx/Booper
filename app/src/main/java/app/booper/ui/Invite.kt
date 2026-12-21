@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package app.booper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.data.Network
import app.booper.data.Store
import app.booper.engine.Engine
import app.booper.engine.Native
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Which network an invite link belongs to (null = not an invite we know). */
fun inviteNetwork(link: String): Network? = when {
    "chat.whatsapp.com" in link -> Network.WHATSAPP
    "t.me/" in link || "telegram.me/" in link || link.startsWith("tg:") -> Network.TELEGRAM
    "discord.gg/" in link || "discord.com/invite/" in link || "discordapp.com/invite/" in link -> Network.DISCORD
    else -> null
}

private data class Preview(val name: String, val desc: String, val members: Int, val photo: Any?, val channel: Boolean, val joined: Boolean)

/** Discord's public invite endpoint needs no login. */
private fun discordPreview(link: String): Preview {
    val code = link.trimEnd('/').substringAfterLast('/').substringBefore('?')
    val c = URL("https://discord.com/api/v10/invites/$code?with_counts=true").openConnection() as HttpURLConnection
    c.connectTimeout = 10000; c.readTimeout = 10000
    val o = JSONObject(c.inputStream.bufferedReader().readText())
    val g = o.optJSONObject("guild") ?: o.optJSONObject("channel") ?: JSONObject()
    val icon = g.optString("icon").takeIf { it.isNotBlank() && it != "null" }?.let { "https://cdn.discordapp.com/icons/${g.optString("id")}/$it.png?size=256" }
    return Preview(g.optString("name"), g.optString("description").takeIf { it != "null" }.orEmpty(), o.optInt("approximate_member_count"), icon, false, false)
}

/** Draggable bottom sheet: invite preview (photo, name, members, description) and "Accept invite". */
@Composable
fun InviteSheet(link: String, onDismiss: () -> Unit) {
    val net = inviteNetwork(link)
    val accounts by Store.accounts.collectAsState()
    val accs = accounts.filter { it.network == net && (it.loggedIn || net == Network.DISCORD) && it.enabled }
    var accId by remember { mutableStateOf(accs.firstOrNull()?.id) }
    var pv by remember { mutableStateOf<Preview?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val mv by Engine.mediaVersion.collectAsState()
    LaunchedEffect(link, accId) {
        err = null; pv = null
        withContext(Dispatchers.IO) {
            runCatching {
                if (net == Network.DISCORD) discordPreview(link)
                else {
                    val a = accId ?: error(L("No connected account for this network"))
                    val o = JSONObject(Native.invitePreview(a, link))
                    Preview(o.optString("name"), o.optString("description"), o.optInt("members"), o.optString("photo").takeIf { it.isNotBlank() }?.let { "bm:$it" },
                        o.optBoolean("channel"), o.optBoolean("joined"))
                }
            }.onSuccess { pv = it }.onFailure { err = it.message ?: L("Invalid or expired link") }
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Color.Black, contentColor = Color.White,
        dragHandle = { BottomSheetDefaults.DragHandle(color = Color(0xFF5A5A5E)) }, shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(L("Invitation") + if (net != null) " · " + net.title else "", fontSize = 13.sp, color = Color.Gray)
            Spacer(Modifier.height(16.dp))
            val p = pv
            Box(Modifier.size(92.dp).clip(CircleShape).background(Color(0xFF1C1C1E)).border(1.dp, Color(0xFF3A3A3C), CircleShape), contentAlignment = Alignment.Center) {
                val src: Any? = when (val ph = p?.photo) { is String -> if (ph.startsWith("bm:")) (if (mv >= 0) Engine.mediaFile(ph) else null) else ph; else -> null }
                if (src != null) AsyncImage(src, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                else Text((p?.name ?: "").take(1).uppercase().ifBlank { "#" }, fontSize = 36.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(14.dp))
            when {
                err != null -> Text("⚠️ " + err, color = Color(0xFFFF8A8A), textAlign = TextAlign.Center)
                p == null -> CircularProgressIndicator(Modifier.size(28.dp), color = Color.White, strokeWidth = 2.dp)
                else -> {
                    Text(p.name.ifBlank { link }, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                    if (p.members > 0) Text("${p.members} " + if (p.channel) L("subscribers") else L("members"), fontSize = 14.sp, color = Color.Gray, modifier = Modifier.padding(top = 4.dp))
                    if (p.desc.isNotBlank()) Text(linkified(p.desc), Modifier.padding(top = 12.dp), fontSize = 15.sp, color = Color(0xFFDDDDDD), textAlign = TextAlign.Center)
                }
            }
            Text(link, Modifier.padding(top = 10.dp), fontSize = 12.sp, color = Color(0xFF6B6B70), maxLines = 1)
            if (accs.size > 1) {
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { accs.forEach { a -> Pill(a.name, accId == a.id) { accId = a.id } } }
            }
            Spacer(Modifier.height(22.dp))
            val a = accs.firstOrNull { it.id == accId }
            Button({
                if (a == null || busy) return@Button
                if (net == Network.DISCORD) { Engine.openUrl(a.id, link); onDismiss(); Nav.push(Screen.Web(a.id)); return@Button }
                busy = true
                Native.joinThen(a.id, link) { e, id ->
                    busy = false
                    if (e != null) err = e else { onDismiss(); if (id.isNotBlank()) Nav.openChat("${a.id}|$id") }
                }
            }, Modifier.fillMaxWidth().height(52.dp), enabled = a != null && !busy && (p != null || net == Network.DISCORD), shape = RoundedCornerShape(26.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black)) {
                Text(when { busy -> L("Working…"); a == null -> L("No connected account for this network"); p?.joined == true -> L("Open"); else -> L("Accept invite") }, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
            TextButton(onDismiss, Modifier.padding(top = 4.dp)) { Text(L("Not now"), color = Color.Gray) }
        }
    }
}
