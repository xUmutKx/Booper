package app.booper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.data.Account
import app.booper.data.Chat
import app.booper.data.ChatMeta
import app.booper.data.Kind
import app.booper.data.Store

private val Grey = Color(0xFF9A9A9E)

/** Whom to send what another app shared: pinned chats on top, the inbox below, a search over everything. The assistants have a page of their own. */
@Composable
internal fun ShareToScreen() {
    val accounts by Store.accounts.collectAsState()
    val chats by Store.chats.collectAsState()
    val meta by Store.meta.collectAsState()
    var words by rememberSaveable { mutableStateOf("") }
    var only by rememberSaveable { mutableStateOf("") }
    fun assistant(a: Account) = a.network.kind == Kind.AI || a.network in aiSites
    val people = accounts.filter { it.enabled && !assistant(it) }
    val list = remember(accounts, chats, meta, words, only) {
        val ids = people.map { it.id }.filter { only.isEmpty() || it == only }.toSet()
        val q = words.trim()
        filterChats(if (q.isNotEmpty()) "all" else if (only.isNotEmpty()) "acc:$only" else "inbox", chats.filterKeys { it in ids }.values.flatten(), meta, System.currentTimeMillis(), false, q).filter { !it.readOnly }
    }
    val pinned = if (words.isBlank()) list.filter { meta[it.key]?.pinned == true }.sortedBy { meta[it.key]?.pinOrder ?: 0L } else emptyList()
    val rest = list - pinned.toSet()
    fun cancel() { Ui.share = null; if (Nav.top == Screen.ShareTo) Nav.pop() }
    androidx.activity.compose.BackHandler { if (words.isNotEmpty()) words = "" else cancel() }

    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ cancel() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, L("Back"), tint = Color.White) }
            Column(Modifier.weight(1f).padding(start = 6.dp)) {
                Text(L("Choose a chat to share"), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Ui.share?.let { sh ->
                    val what = if (sh.uris.isNotEmpty()) L("%d files").format(sh.uris.size) else sh.text
                    if (what.isNotBlank()) Text(what, color = Grey, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        OutlinedTextField(words, { words = it }, Modifier.fillMaxWidth().padding(horizontal = 14.dp), singleLine = true, placeholder = { Text(L("Search chats")) }, shape = RoundedCornerShape(24.dp),
            leadingIcon = { Icon(Icons.Outlined.Search, null, Modifier.size(20.dp)) },
            trailingIcon = { if (words.isNotEmpty()) IconButton({ words = "" }) { Icon(Icons.Outlined.Close, L("Close"), Modifier.size(20.dp)) } })
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            @Composable fun chip(on: Boolean, name: String, icon: @Composable () -> Unit, click: () -> Unit) =
                Row(Modifier.clip(CircleShape).background(if (on) Color.White else Color.Black).border(1.dp, if (on) Color.White else Color(0xFF333336), CircleShape).clickable(onClick = click).padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    icon(); Text(name, color = if (on) Color.Black else Color.White, fontSize = 13.sp, maxLines = 1)
                }
            chip(only.isEmpty(), L("All"), {}) { only = "" }
            if (accounts.any { it.enabled && assistant(it) }) chip(false, L("AI"), { Icon(Icons.Outlined.AutoAwesome, null, Modifier.padding(end = 6.dp).size(16.dp), tint = Color.White) }) { Nav.push(Screen.AiAll) }
            if (people.size > 1) people.forEach { a -> chip(only == a.id, a.name, { NetTile(a.network, 18.dp, a.id); Spacer(Modifier.width(6.dp)) }) { only = if (only == a.id) "" else a.id } }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(bottom = 20.dp)) {
            if (pinned.isNotEmpty()) item(key = "pinned") {
                LazyRow(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(pinned, key = { it.key }) { c ->
                        Column(Modifier.width(78.dp).clip(RoundedCornerShape(16.dp)).clickable { Nav.openChat(c.key) }.padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Face(c, meta[c.key] ?: ChatMeta(), 58)
                            Text(c.name(), Modifier.padding(top = 6.dp, start = 4.dp, end = 4.dp), color = Color.White, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
            items(rest, key = { it.key }) { c ->
                Row(Modifier.fillMaxWidth().clickable { Nav.openChat(c.key) }.padding(horizontal = 18.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Face(c, meta[c.key] ?: ChatMeta(), 48)
                    Column(Modifier.weight(1f).padding(start = 14.dp)) {
                        Text(c.name(), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(Store.account(c.accountId)?.name.orEmpty(), color = Grey, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            if (list.isEmpty()) item { Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { Text(L("No chats"), color = Grey) } }
        }
    }
}

@Composable
private fun Face(c: Chat, m: ChatMeta, size: Int) {
    val net = Store.account(c.accountId)?.network
    if (c.group && c.avatarSrc() == null) GroupHead(c.key, size.dp) else Avatar(c.avatarSrc(), c.name(), size.dp, net, m.locked, true, c.accountId)
}
