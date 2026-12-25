package app.booper.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.data.Store
import app.booper.engine.Native
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** What a group's info page showed, so that coming back from a member finds it as it was left. */
internal object GroupPages {
    val open = mutableStateMapOf<String, Boolean>()
    val details = java.util.concurrent.ConcurrentHashMap<String, String>()
    val scroll = java.util.concurrent.ConcurrentHashMap<String, LazyListState>()
}

/** Pictures of group members, in full size, asked one after another so that WhatsApp is not flooded. */
internal object MemberPics {
    val byId = mutableStateMapOf<String, String>()
    /** When a member was asked about without an answer: again after a while, the line may only have been down. */
    private val asked = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val one = Mutex()
    suspend fun fetch(acc: String, id: String, name: String) {
        if (id.isBlank()) return
        one.withLock {
            val url = byId[id] ?: if (System.currentTimeMillis() - (asked[id] ?: 0L) < 600_000L) return else withContext(Dispatchers.IO) { Native.memberPic(acc, id) }.also { asked[id] = System.currentTimeMillis(); delay(100) }
            if (url.isBlank()) return
            byId[id] = url
            // the same face stands beside the member's messages
            Native.face(name, url)
        }
    }
}

/** One member's face: the picture as soon as it is there, until then the first letter in a ring of their colour. */
@Composable
internal fun MemberFace(acc: String, id: String, name: String, size: Int, ring: Color) {
    LaunchedEffect(acc, id) { MemberPics.fetch(acc, id, name) }
    val pic = MemberPics.byId[id] ?: Native.senderAvatars[name]
    Box(Modifier.size(size.dp).clip(CircleShape).background(Color.Black).border(1.dp, ring, CircleShape), contentAlignment = Alignment.Center) {
        Text(name.trimStart('~', '+', ' ').take(1).uppercase().ifBlank { "?" }, color = Color.White, fontWeight = FontWeight.Bold, fontSize = (size / 2.4f).sp)
        if (pic != null) AsyncImage(pic, null, Modifier.fillMaxSize().clip(CircleShape), contentScale = ContentScale.Crop)
    }
}

/** A few members' faces overlapping each other, for the People row. */
@Composable
internal fun FaceStack(acc: String, people: List<GroupPerson>) {
    Row(horizontalArrangement = Arrangement.spacedBy((-10).dp)) {
        people.filter { !it.me }.take(5).forEach { MemberFace(acc, it.id, it.name, 32, Color.White.copy(alpha = 0.5f)) }
    }
}

/** When a WhatsApp group is opened, its members' faces are fetched for the messages. */
@Composable
internal fun GroupFacesFor(key: String) {
    val acc = Store.account(key.substringBefore('|')) ?: return
    if (acc.network != app.booper.data.Network.WHATSAPP || Store.chat(key)?.group != true) return
    LaunchedEffect(key) {
        val json = GroupPages.details[key] ?: withContext(Dispatchers.IO) { Native.groupDetails(key) }.also { if (it != "{}") GroupPages.details[key] = it }
        val ps = runCatching { org.json.JSONObject(json).optJSONArray("people") }.getOrNull() ?: return@LaunchedEffect
        // a very big group would be hundreds of questions: the first ones are enough, the rest come with their messages
        for (i in 0 until minOf(ps.length(), 80)) {
            val o = ps.getJSONObject(i)
            MemberPics.fetch(acc.id, o.optString("id"), app.booper.engine.Contacts.name(o.optString("name").ifBlank { "+" + o.optString("phone") }))
        }
    }
}

/** The large picture of a member, asked for under every id WhatsApp has for them; once more after a while when the line was down. */
internal suspend fun largeFace(p: Screen.Face): String? {
    for (wait in longArrayOf(0, 2500, 6000)) {
        delay(wait)
        val got = withContext(Dispatchers.IO) {
            runCatching { org.json.JSONObject(Native.personCard(p.accId, p.group, p.msg, p.id, p.name)).optString("pic") }.getOrDefault("").ifBlank { if (p.id.isBlank()) "" else Native.memberPic(p.accId, p.id) }
        }
        if (got.isNotBlank()) { if (got.startsWith("http")) { if (p.id.isNotBlank()) MemberPics.byId[p.id] = got; Native.face(p.name, got) }; return got }
    }
    return null
}

/** A profile picture on the whole screen: the small one at once, the large one in its place as soon as it is there. */
@Composable
internal fun FaceScreen(p: Screen.Face) {
    val small = remember(p) { MemberPics.byId[p.id] ?: Native.senderAvatars[p.name] }
    var pic by remember(p) { mutableStateOf(small) }
    var looking by remember(p) { mutableStateOf(true) }
    LaunchedEffect(p) { largeFace(p)?.let { pic = it }; looking = false }
    val now = pic
    if (now != null) androidx.compose.runtime.key(now) { GalleryScreen(listOf(GalleryItem(now, false)), 0) }
    else Box(Modifier.fillMaxSize().background(Color.Black).clickable { Nav.pop() }, contentAlignment = Alignment.Center) {
        if (looking) androidx.compose.material3.CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp)
        else Text(L("No profile photo, or it is hidden from you"), Modifier.padding(32.dp), color = Color.White)
    }
}
