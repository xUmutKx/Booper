package app.booper.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.engine.Engine
import app.booper.engine.Native
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Who is a close friend on Instagram: those on the list first, then everybody you follow. A tap changes the list on Instagram at once. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CloseFriends(accId: String, close: () -> Unit) {
    val scope = rememberCoroutineScope()
    val all = remember { mutableStateListOf<IgPerson>() }
    /** On the list when they were read: these stay on top, so that nobody jumps away under the finger. */
    val top = remember { mutableStateListOf<String>() }
    val going = remember { mutableStateListOf<String>() }
    var found by remember { mutableStateOf<List<IgPerson>>(emptyList()) }
    var typed by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(true) }; var err by remember { mutableStateOf("") }; var me by remember { mutableStateOf("") }
    fun people(a: JSONArray) = (0 until a.length()).map { IgPerson(a.getJSONObject(it)) }
    fun take(l: List<IgPerson>) { l.forEach { n -> if (all.none { it.id == n.id }) { all.add(n); if (n.close) top.add(n.id) } } }
    suspend fun ask(max: String, q: String) = withContext(Dispatchers.IO) { JSONObject(Native.igFollows(accId, me, "following", max, q)).let { people(it.optJSONArray("people") ?: JSONArray()) to it.optString("next") } }
    LaunchedEffect(Unit) {
        try {
            me = withContext(Dispatchers.IO) { JSONObject(Native.igMe(accId)).optString("id") }
            // not every account gets this list; the marks on those you follow say the same
            withContext(Dispatchers.IO) { runCatching { people(JSONArray(Native.igClose(accId))) } }.onSuccess { take(it) }
            var max = ""
            for (i in 0 until 10) { val (l, next) = ask(max, ""); take(l); max = next; if (next.isBlank()) break; delay(700) }
        } catch (e: CancellationException) { throw e } catch (e: Exception) { err = e.message ?: "Instagram" }
        busy = false
    }
    LaunchedEffect(typed, me) {
        val q = typed.trim(); if (q.isEmpty() || me.isEmpty()) { found = emptyList(); return@LaunchedEffect }
        delay(400)
        try { found = ask("", q).first } catch (e: CancellationException) { throw e } catch (e: Exception) { err = e.message ?: "Instagram" }
    }
    fun turn(p: IgPerson) {
        if (p.id in going) return
        val on = !p.close; going.add(p.id)
        scope.launch {
            withContext(Dispatchers.IO) { runCatching { Native.igCloseSet(accId, p.id, on) } }
                .onSuccess { p.close = on; if (all.none { it.id == p.id }) all.add(p) }
                .onFailure { Toast.makeText(Engine.appContext(), L(it.message ?: "Did not work"), Toast.LENGTH_LONG).show() }
            going.remove(p.id)
        }
    }
    ModalBottomSheet(close, containerColor = Color.Black, contentColor = Color.White, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        val q = typed.trim()
        // the one already here carries the newest mark, so it goes before the same person from the search
        val shown = (if (q.isEmpty()) all.toList() else (all.filter { it.user.contains(q, true) || it.name.contains(q, true) } + found.map { f -> all.firstOrNull { it.id == f.id } ?: f }).distinctBy { it.id }).sortedByDescending { it.id in top }
        Column(Modifier.fillMaxWidth().height((LocalConfiguration.current.screenHeightDp * 0.85f).dp)) {
            Text(L("Choose close friends"), Modifier.padding(horizontal = 16.dp), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Text(L("On the list now") + ": ${all.count { it.close }}${if (busy) "+" else ""} \u00b7 " + L("Nobody is told when you add or remove them"), Modifier.padding(horizontal = 16.dp, vertical = 2.dp), color = Color(0xFF9A9A9E), fontSize = 13.sp)
            OutlinedTextField(typed, { typed = it }, Modifier.fillMaxWidth().padding(12.dp), singleLine = true, shape = CircleShape, placeholder = { Text(L("Search")) }, leadingIcon = { Icon(Icons.Outlined.Search, null) })
            if (err.isNotBlank()) Text(err, Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.error)
            LazyColumn(Modifier.fillMaxSize()) {
                items(shown.size, key = { shown[it].id }) { i -> val p = shown[i]
                    Row(Modifier.clickable { turn(p) }, verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { HitRow(p.pic, p.user, p.name, if (p.verified) Icons.Outlined.Verified else null) { turn(p) } }
                        if (p.id in going) WaitRing(Modifier.padding(end = 18.dp).size(24.dp), strokeWidth = 2.dp)
                        else Icon(if (p.close) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked, null, Modifier.padding(end = 18.dp).size(26.dp), tint = if (p.close) Color(0xFF3FCB6B) else Color(0xFF6A6A6E))
                    }
                }
                if (busy) item { Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) { WaitRing(Modifier.size(26.dp), strokeWidth = 2.dp) } }
            }
        }
    }
}
