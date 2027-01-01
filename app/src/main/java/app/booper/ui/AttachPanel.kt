package app.booper.ui

import kotlinx.coroutines.flow.first
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.mutableIntStateOf
import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.MotionPhotosOn
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import app.booper.data.Extra
import app.booper.engine.ClaudeFile
import app.booper.engine.Engine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** The keyboard makes room for the attach menu and comes back when that is closed again. */
internal class KeyboardAside(private val kb: SoftwareKeyboardController?, private val focus: FocusRequester, private val up: State<Boolean>, private val high: () -> Int) {
    private var was = false
    /** The height the keyboard had when a panel took its place, in pixels: kept free meanwhile, so that nothing above moves. 0: no such place. */
    var hold by mutableIntStateOf(0)
    /** The keyboard is on its way back into the place. */
    var coming = false; private set
    val now get() = high()
    private val stays get() = Extra.flag("kbStay")
    fun hide() { was = up.value; coming = false; if (!stays) { hold = high(); kb?.hide() } }
    fun back() { coming = was && !stays; if (coming) { runCatching { focus.requestFocus() }; kb?.show() }; was = false }
    /** Whether the pictures have room: not while something is typed. */
    val room get() = stays || !up.value || hold > 0
}

@Composable
internal fun rememberKeyboardAside(focus: FocusRequester): KeyboardAside {
    val kb = LocalSoftwareKeyboardController.current
    val ime = WindowInsets.ime; val density = LocalDensity.current
    val up = remember(ime, density) { derivedStateOf { ime.getBottom(density) > 0 } }
    return remember(kb, focus, up) { KeyboardAside(kb, focus, up) { ime.getBottom(density) } }
}

/** The place of a panel that opens where the keyboard was: as high as the keyboard, less what of it is still there. [bar]: the page keeps the navigation bar free itself. */
@Composable
internal fun AsideRoom(aside: KeyboardAside, open: Boolean, bar: Boolean, content: @Composable () -> Unit) {
    LaunchedEffect(open) {
        if (open || aside.hold == 0) return@LaunchedEffect
        if (aside.coming) kotlinx.coroutines.withTimeoutOrNull(700) { androidx.compose.runtime.snapshotFlow { aside.now >= aside.hold }.first { it } }
        aside.hold = 0
    }
    if (!open && aside.hold == 0) return
    val nav = WindowInsets.navigationBars
    Column(Modifier.fillMaxWidth().clipToBounds().layout { m, c ->
        val whole = aside.hold - if (bar) nav.getBottom(this) else 0
        if (aside.hold == 0) { val p = m.measure(c); layout(p.width, p.height) { p.place(0, 0) } }
        else {
            val p = m.measure(c.copy(minHeight = 0, maxHeight = whole.coerceIn(0, c.maxHeight)))
            layout(p.width, (aside.hold - maxOf(aside.now, if (bar) nav.getBottom(this) else 0)).coerceIn(0, c.maxHeight)) { p.place(0, 0) }
        }
    }) { if (open) content() }
}

/** Which pictures of the grid became which files of a message to an assistant. */
internal class Taken {
    val order = mutableStateListOf<Uri>()
    val made = mutableStateMapOf<Uri, List<ClaudeFile>>()
}

/** The attach menu of the assistants: the same as in a chat, the newest pictures under a row of buttons. */
@Composable
internal fun AttachPanel(files: MutableList<ClaudeFile>, taken: Taken, aside: KeyboardAside, scope: CoroutineScope, read: (Uri) -> List<ClaudeFile>, documents: () -> Unit, close: () -> Unit, more: (() -> Unit)? = null) {
    val ctx = LocalContext.current
    var big by remember { mutableStateOf(false) }
    val phone = remember { PhoneCamera() }
    // sent or taken out by hand: they can be chosen anew
    LaunchedEffect(files.isEmpty()) { if (files.isEmpty()) { taken.order.removeAll { it in taken.made }; taken.made.clear() } }
    fun add(l: List<Uri>) {
        l.forEach { taken.order.remove(it); taken.made.remove(it); taken.order.add(it) }
        scope.launch {
            l.forEach { u ->
                val f = withContext(Dispatchers.IO) { runCatching { read(u) }.getOrDefault(emptyList()) }
                if (u !in taken.order) return@forEach
                if (f.isEmpty()) { taken.order.remove(u); Toast.makeText(ctx, L("Could not read the file"), Toast.LENGTH_SHORT).show() }
                else { taken.made[u] = f; files.addAll(f) }
            }
        }
    }
    var shot by remember { mutableStateOf<Uri?>(null) }
    val take = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) shot?.let { add(listOf(it)) } }
    fun shoot() {
        val u = FileProvider.getUriForFile(ctx, "app.booper.files", File(Engine.mediaDir(), "camera_${System.currentTimeMillis()}.jpg"))
        shot = u; runCatching { take.launch(u) }.onFailure { Toast.makeText(ctx, L("Failed"), Toast.LENGTH_SHORT).show() }
    }
    val allow = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) shoot() }
    val chosen = taken.order.filter { u -> taken.made[u]?.any { it in files } ?: true }
    CompositionLocalProvider(LocalContentColor provides Color.White) {
        Column(Modifier.fillMaxWidth()) {
            LazyRow(contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                item { AttachBtn(Icons.Outlined.MotionPhotosOn, L("Camera")) { phone.open(ctx) } }
                item { AttachBtn(Icons.Outlined.PhotoLibrary, L("Gallery")) { aside.hold = 0; big = !big } }
                item { AttachBtn(Icons.Outlined.Folder, L("Files")) { documents() } }
                item { AttachBtn(Icons.Outlined.ContentPaste, L("Paste")) { clipFiles(ctx).let { if (it.isEmpty()) Toast.makeText(ctx, L("No photo or file is copied"), Toast.LENGTH_SHORT).show() else add(it) } } }
                if (more != null) item { AttachBtn(Icons.Outlined.AutoAwesome, L("Tools")) { more() } }
            }
            if (aside.room) RecentMedia(big, chosen, phone, { if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) shoot() else allow.launch(Manifest.permission.CAMERA) }, close) { add, drop ->
                drop.forEach { u -> taken.order.remove(u); taken.made.remove(u)?.let { files.removeAll(it) } }
                if (add.isNotEmpty()) add(add.map { it.first })
            }
        }
    }
}
