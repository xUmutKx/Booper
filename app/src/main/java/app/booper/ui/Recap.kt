package app.booper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.data.Chat
import app.booper.data.Kind
import app.booper.data.Message
import app.booper.data.Network
import app.booper.data.Store
import app.booper.engine.Contacts
import app.booper.engine.Engine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Who wrote what, and about what, across all chats. Worked out on the phone from the messages it already
 * holds: nothing is sent anywhere and no model is asked.
 */
object Recap {
    private val sp get() = Engine.appContext().getSharedPreferences("booper", 0)
    private var held by mutableStateOf<Boolean?>(null)
    /** The line on top of the inbox that leads here; off unless turned on in Settings. */
    var on: Boolean
        get() = held ?: sp.getBoolean("recap", false)
        set(v) { held = v; sp.edit().putBoolean("recap", v).apply() }

    class Line(val who: String, val text: String)
    class Part(val key: String, val name: String, val net: Network?, val count: Int, val people: List<Pair<String, Int>>, val topics: List<String>,
               val asks: List<Line>, val plans: List<Line>, val links: List<String>, val media: String, val last: Line?, val waiting: Boolean, val ts: Long)

    private val stop = ("acaba ama artık aslında bana bazı belki ben bence benim beni biraz bile bir birlikte biri bizim bize biz böyle bunu bunun buna burada çok çünkü daha dedi değil diye " +
        "evet falan filan gibi göre hani hatta hayır hepsi her hiç için ile ise işte kadar kendi mı mi mu mü nasıl neden nerede neyse olan olarak oldu olur onun ona onu onlar orada oraya " +
        "öyle sana sanki sen senin seni şey şeyi şimdi şöyle şuan tamam tabi tabii tam var vardı yani yapıyor yine yok zaten sonra önce bugün yarın abi kanka " +
        "about after again also because been before being could does doing from have here just like more only other over really some than that them then there these they this those " +
        "very want was were what when where which will with would your yours yeah okay haha").split(' ').toHashSet()
    private val word = Regex("""\p{L}{4,}""")
    private val link = Regex("""https?://\S+""")
    private val plan = Regex("""\b([01]?\d|2[0-3])[:.][0-5]\d\b|\b(yarın|bugün|akşam|sabah|öğlen|pazartesi|salı|çarşamba|perşembe|cuma|cumartesi|pazar|haftaya|toplantı|buluş\w*|tomorrow|tonight|monday|tuesday|wednesday|thursday|friday|saturday|sunday|meeting)\b""", RegexOption.IGNORE_CASE)
    private val question = Regex("""\?|\b(mı|mi|mu|mü|mısın|misin|musun|müsün)\b""", RegexOption.IGNORE_CASE)

    private fun who(m: Message, chat: String) = m.sender.takeIf { it.isNotBlank() && !Contacts.isLid(it) }?.let { Contacts.name(it) } ?: chat

    /** The words a chat kept coming back to. */
    private fun topics(l: List<Message>, names: Set<String>): List<String> {
        val n = HashMap<String, Int>()
        l.forEach { m -> word.findAll(link.replace(m.text, " ")).map { it.value.lowercase() }.toSet().forEach { w -> if (w !in stop && w !in names) n[w] = (n[w] ?: 0) + 1 } }
        return n.entries.filter { it.value >= 2 || l.size <= 3 }.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenByDescending { it.key.length }).take(6).map { it.key }
    }

    /** [since] 0: what is unread. */
    fun build(since: Long, only: Network?): List<Part> {
        val accounts = Store.accounts.value.filter { it.enabled && it.network.kind != Kind.AI && it.network !in aiSites && (only == null || it.network == only) }.associateBy { it.id }
        return Store.chats.value.filterKeys { it in accounts }.values.flatten().mapNotNull { c: Chat ->
            val meta = Store.meta(c.key)
            if (meta.hidden || meta.locked || meta.lowPriority || isStoryChat(c.id) || app.booper.engine.Crowds.left(c.key)) return@mapNotNull null
            val all = Store.messages.value[c.key].orEmpty()
            val l = if (since == 0L) (if (c.unread > 0) all.filter { !it.out }.takeLast(c.unread) else emptyList()) else all.filter { !it.out && it.ts >= since }
            val seen = l.filter { !it.viewOnce }
            if (l.isEmpty()) return@mapNotNull null
            val name = Contacts.name(c.name())
            val people = seen.groupingBy { who(it, name) }.eachCount().entries.sortedByDescending { it.value }.map { it.key to it.value }
            val skip = (people.map { it.first } + name).flatMap { it.lowercase().split(' ') }.toHashSet()
            fun line(m: Message) = Line(who(m, name), m.text.trim().replace('\n', ' ').take(180))
            val kinds = seen.flatMap { it.media }.groupingBy { it.type }.eachCount()
            val media = listOf("image" to L("Photo"), "video" to L("Video"), "audio" to L("Voice message"), "file" to L("File"), "sticker" to L("Sticker"))
                .mapNotNull { (t, label) -> kinds[t]?.let { "$label $it" } }.joinToString(" · ")
            Part(c.key, name, accounts[c.accountId]?.network, l.size, people, topics(seen, skip),
                seen.filter { it.text.isNotBlank() && question.containsMatchIn(link.replace(it.text, " ")) }.takeLast(3).map { line(it) },
                seen.filter { it.text.isNotBlank() && plan.containsMatchIn(link.replace(it.text, " ")) }.takeLast(3).map { line(it) },
                seen.flatMap { m -> link.findAll(m.text).map { it.value }.toList() }.distinct().takeLast(3),
                media, seen.lastOrNull { it.text.isNotBlank() }?.let { line(it) },
                // theirs was the last word, and it asked something
                all.lastOrNull()?.let { !it.out && question.containsMatchIn(link.replace(it.text, " ")) } == true,
                l.maxOf { it.ts })
        }.sortedWith(compareByDescending<Part> { it.waiting }.thenByDescending { it.count }.thenByDescending { it.ts })
    }
}

@Composable
fun RecapScreen() {
    val messages by Store.messages.collectAsState()
    var range by remember { mutableIntStateOf(1) }
    var wa by remember { mutableStateOf(true) }
    val big = app.booper.engine.Crowds.with
    var asked by remember { mutableIntStateOf(0) }
    // which groups are big is asked once where it is not known
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { val since = System.currentTimeMillis() - 7 * 86_400_000L; app.booper.engine.Crowds.learn(Store.messages.value.filterValues { l -> (l.lastOrNull()?.ts ?: 0L) > since }.keys) }; asked++ }
    val hasWa = Store.accounts.value.any { it.network == Network.WHATSAPP }
    val parts by produceState<List<Recap.Part>?>(null, range, wa, messages, big, asked) {
        value = withContext(Dispatchers.Default) {
            val day = 86_400_000L
            val midnight = java.util.Calendar.getInstance().apply { set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0) }.timeInMillis
            val since = when (range) { 0 -> 0L; 1 -> midnight; 2 -> System.currentTimeMillis() - 3 * day; else -> System.currentTimeMillis() - 7 * day }
            Recap.build(since, if (wa && hasWa) Network.WHATSAPP else null)
        }
    }
    val grey = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, L("Back")) }
            Column(Modifier.padding(start = 8.dp)) {
                Text(L("Recap"), fontSize = 20.sp, fontWeight = FontWeight.Medium)
                Text(L("Made on this phone; nothing is sent"), fontSize = 12.sp, color = grey)
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(L("Unread"), L("Today"), L("3 days"), L("Week")).forEachIndexed { i, t -> FilterChip(range == i, { range = i }, { Text(t) }) }
            if (hasWa) FilterChip(wa, { wa = !wa }, { Text("WhatsApp") })
            FilterChip(big, { app.booper.engine.Crowds.with = !big }, { Text(L("Big groups")) })
        }
        LazyColumn(Modifier.weight(1f)) {
            val l = parts
            if (l == null) item { Text(L("Loading…"), Modifier.padding(24.dp), color = grey) }
            else if (l.isEmpty()) item { Text(L("Nothing here"), Modifier.padding(24.dp), color = grey) }
            else {
                item {
                    Column(Modifier.padding(horizontal = 22.dp, vertical = 10.dp)) {
                        Text(L("%d messages in %d chats").format(l.sumOf { it.count }, l.size), fontSize = 17.sp)
                        val waiting = l.filter { it.waiting }
                        if (waiting.isNotEmpty()) Text(L("Waiting for your answer") + ": " + waiting.take(8).joinToString(", ") { it.name }, Modifier.padding(top = 4.dp), fontSize = 13.sp, color = grey)
                    }
                }
                items(l, key = { it.key }) { p ->
                    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).clip(RoundedCornerShape(20.dp)).background(Color(0xFF121212)).clickable { Nav.openChat(p.key) }.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            p.net?.let { NetTile(it, 18.dp); Spacer(Modifier.width(8.dp)) }
                            Text(p.name, Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(p.count.toString(), fontSize = 13.sp, color = grey)
                        }
                        if (p.people.size > 1) Text(p.people.take(5).joinToString(", ") { "${it.first} ${it.second}" }, Modifier.padding(top = 4.dp), fontSize = 13.sp, color = grey)
                        if (p.topics.isNotEmpty()) Text(L("About") + ": " + p.topics.joinToString(", "), Modifier.padding(top = 6.dp), fontSize = 14.sp)
                        @Composable fun block(head: String, lines: List<Recap.Line>) {
                            if (lines.isEmpty()) return
                            Text(head, Modifier.padding(top = 8.dp), fontSize = 12.sp, color = grey)
                            lines.forEach { Text(if (it.who == p.name) it.text else it.who + ": " + it.text, fontSize = 14.sp, maxLines = 3, overflow = TextOverflow.Ellipsis) }
                        }
                        block(L("Questions"), p.asks)
                        block(L("Dates and plans"), p.plans)
                        if (p.links.isNotEmpty()) { Text(L("Links"), Modifier.padding(top = 8.dp), fontSize = 12.sp, color = grey); p.links.forEach { Text(it, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) } }
                        if (p.media.isNotBlank()) Text(p.media, Modifier.padding(top = 8.dp), fontSize = 13.sp, color = grey)
                        if (p.asks.isEmpty() && p.plans.isEmpty()) p.last?.let { block(L("Last message"), listOf(it)) }
                    }
                }
            }
        }
    }
}
