package app.booper.ui

import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.gestures.draggable
import android.Manifest
import android.content.Intent
import androidx.core.net.toUri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.runtime.CompositionLocalProvider
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import app.booper.data.Prefs
import app.booper.data.Store
import app.booper.engine.Engine
import app.booper.service.SyncService

object Nav {
    val mainStack = mutableStateListOf<Screen>(Screen.Inbox)
    /** The back stack of the window being used: bubbles and quick reply have their own, so they never move the app. */
    var host by mutableStateOf(mainStack)
    val stack get() = host
    val inBubble get() = host !== mainStack && !Panes.owns(host)
    val top get() = stack.last()
    /** Two panes are showing: the list stays on the left, everything else opens on the right. */
    var wide = false
    /** The last touch was on the list: what it opens takes the place of what was on the right. */
    var fromList = false
    fun push(s: Screen) { if (wide && fromList && !inBubble) home(); turn = 0; stack.add(s) }
    fun pop() { turn = 0; if (stack.size > 1) stack.removeAt(stack.lastIndex) }
    fun replace(s: Screen) { pop(); push(s) }
    /** How the last screen came: 0 as always, 1 / -1 the next or the one before from the side, 2 / -2 from below or above. */
    var turn = 0
        private set
    fun pushFrom(s: Screen, way: Int) { push(s); turn = way }
    fun turnTo(s: Screen, way: Int) { replace(s); turn = way }
    /** The page that grew out of a picture, and where that stands on the screen; it goes back into it. */
    var grown: Pair<Screen, androidx.compose.ui.graphics.TransformOrigin>? = null
        private set
    fun grow(s: Screen, from: androidx.compose.ui.graphics.TransformOrigin) { push(s); grown = s to from }
    fun home() { while (stack.size > 1) stack.removeAt(stack.lastIndex) }
    var activity: MainActivity? = null

    /** Biometric / device-credential gate (no Google services needed). */
    /** True while our own biometric / PIN prompt is showing, so its activity switch doesn't re-lock the app. */
    @Volatile var authing = false
    @Volatile var authEndedAt = 0L

    fun auth(title: String, pinOnly: Boolean = false, ok: () -> Unit) {
        // Booper's own pattern, when it was chosen in place of Android's lock
        PatternLock.load(); if (PatternLock.on && !pinOnly) { PatternLock.ask = title to ok; return }
        systemAuth(title, pinOnly, ok)
    }
    /** Android's own lock: fingerprint first, then the phone's PIN or pattern. */
    fun systemAuth(title: String, pinOnly: Boolean = false, ok: () -> Unit) {
        val a = activity ?: return ok()
        if (authing) return
        val bm = BiometricManager.from(a)
        val bio = BiometricManager.Authenticators.BIOMETRIC_WEAK
        val auths = bio or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        if (Build.VERSION.SDK_INT >= 30 && bm.canAuthenticate(auths) != BiometricManager.BIOMETRIC_SUCCESS) return ok()
        // Fingerprint first (no PIN pad); "Use PIN" falls back to the device credential.
        val fingerOnly = !pinOnly && bm.canAuthenticate(bio) == BiometricManager.BIOMETRIC_SUCCESS
        val info = BiometricPrompt.PromptInfo.Builder().setTitle(title).apply {
            if (fingerOnly) { setAllowedAuthenticators(bio); setNegativeButtonText(L("Use PIN")); setConfirmationRequired(false) }
            else if (Build.VERSION.SDK_INT >= 30) setAllowedAuthenticators(auths) else @Suppress("DEPRECATION") setDeviceCredentialAllowed(true)
        }.build()
        authing = true
        BiometricPrompt(a, ContextCompat.getMainExecutor(a), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                authing = false; authEndedAt = SystemClock.elapsedRealtime(); ok()
            }
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                authing = false; authEndedAt = SystemClock.elapsedRealtime()
                if (fingerOnly && errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON) systemAuth(title, true, ok)
            }
        }).authenticate(info)
    }

    fun openWebChat(key: String, accId: String) {
        app.booper.engine.Engine.openChat(key)
        if (key.substringAfter('|').startsWith("/")) app.booper.engine.Engine.openPage(accId, key.substringAfter('|'))
        app.booper.engine.Engine.seen(key)
        push(Screen.Web(accId, Store.chat(key)?.title.orEmpty()))
    }

    fun openChat(key: String) {
        // a chat of the hidden vault, from wherever it is opened, wants the vault's PIN first
        if (Store.meta(key).hidden && (Ui.space != HiddenVault.SPACE || HiddenVault.decoy) && HiddenVault.hasPin) { HiddenVault.ask = key; return }
        val go = { push(Screen.Chat(key)) }
        if (Store.meta(key).locked && Prefs.v.chatLock) auth(L("Locked chat")) { go() } else go()
    }
}

class MainActivity : FragmentActivity() {
    // held sideways, the column that is touched says so itself
    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean { app.booper.engine.Heat.touched = SystemClock.uptimeMillis(); if (!Nav.wide || !Panes.owns(Nav.host)) Nav.host = Nav.mainStack; return super.dispatchTouchEvent(ev) }

    override fun onResume() {
        super.onResume()
        Nav.host = Nav.mainStack
        Thread { app.booper.engine.Contacts.load(applicationContext) }.start()
        if (app.booper.data.Extra.flag("shakeLock")) sensors()?.let { sm ->
            sm.getDefaultSensor(android.hardware.Sensor.TYPE_ACCELEROMETER)?.let { sm.registerListener(shake, it, android.hardware.SensorManager.SENSOR_DELAY_UI) }
        }
    }
    override fun onPause() { sensors()?.unregisterListener(shake); super.onPause() }
    private fun sensors() = getSystemService(android.hardware.SensorManager::class.java)

    /** Three hard shakes within a second and a half lock the app. */
    private val shake = object : android.hardware.SensorEventListener {
        private val hits = ArrayDeque<Long>()
        override fun onSensorChanged(e: android.hardware.SensorEvent) {
            val g = kotlin.math.sqrt(e.values[0] * e.values[0] + e.values[1] * e.values[1] + e.values[2] * e.values[2]) / android.hardware.SensorManager.GRAVITY_EARTH
            if (g < 2.7f) return
            val now = SystemClock.elapsedRealtime()
            if (hits.isNotEmpty() && now - hits.last() < 180) return
            hits.addLast(now)
            while (hits.isNotEmpty() && now - hits.first() > 1500) hits.removeFirst()
            if (hits.size >= 3 && !locked) { hits.clear(); locked = true; sessionUnlocked = false }
        }
        override fun onAccuracyChanged(s: android.hardware.Sensor?, a: Int) {}
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        Thread { app.booper.engine.Contacts.load(applicationContext) }.start()
    }

    private var locked by mutableStateOf(false)
    companion object {
        /** Unlocked for this app session (reset when the app is closed / removed from recents). */
        @Volatile var sessionUnlocked = false
        var stoppedAt = 0L
    }

    /** Asks once to be left out of battery optimisation; without it messages wait until the app is opened. */
    private fun askBattery() {
        val sp = getSharedPreferences("booper", 0)
        if (!Prefs.v.backgroundSync || Store.accounts.value.isEmpty() || sp.getBoolean("askedBattery", false)) return
        if (getSystemService(android.os.PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)) return
        sp.edit().putBoolean("askedBattery", true).apply()
        runCatching { startActivity(Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, android.net.Uri.parse("package:$packageName"))) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Nav.activity = this
        // opened anew (not brought back by the system): start in the inbox, not where it was left
        if (savedInstanceState == null) {
            Panes.lanes.toList().forEach { Panes.close(it) }
            Nav.host = Nav.mainStack; Nav.home()
            Ui.space = "inbox"; Ui.filter = "all"; Ui.searching = false; Ui.query = ""; Ui.selected.clear()
            Ui.sheetFor = null; Ui.newChat = false
        }
        // left unlocked a moment ago: taking the app off the recent list and opening it again does not ask either
        if (Prefs.v.lockMode == 1 && leftUnlockedJustNow()) sessionUnlocked = true
        locked = Prefs.v.appLock && !(Prefs.v.lockMode != 2 && sessionUnlocked)
        requestPermissions((if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.POST_NOTIFICATIONS) else emptyArray()) + Manifest.permission.READ_CONTACTS, 1)
        handle(intent)
        SyncService.start(this)
        // how many pictures are drawn, for the report on heat
        runCatching { window.addOnFrameMetricsAvailableListener({ _, m, _ -> app.booper.engine.Heat.frame(m) }, frameDesk) }
        askBattery()
        setContent {
            val s by Prefs.s.collectAsState()
            // the hidden vault also stays out of screenshots and the list of recent apps
            val vault by remember { androidx.compose.runtime.derivedStateOf { HiddenVault.isOpen() } }
            LaunchedEffect(s.secureScreen, vault) {
                if (s.secureScreen || vault) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
            // sixty pictures a second instead of 120 while power is saved or the phone is warm
            val saver = app.booper.data.Extra.flag("saver")
            LaunchedEffect(saver) {
                while (true) {
                    app.booper.engine.Engine.front.first { it > 0 }
                    val want = if (sparing(this@MainActivity)) 60f else 0f
                    runCatching { val a = window.attributes; if (a.preferredRefreshRate != want) { a.preferredRefreshRate = want; window.attributes = a } }
                    kotlinx.coroutines.delay(10_000)
                }
            }
            BooperTheme(s) {
                val d = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale * s.fontScale)) {
                    androidx.compose.material3.Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
                        if (locked) LockScreen { Nav.auth(L("Unlock Booper")) { locked = false; sessionUnlocked = true } }
                        else Box(Modifier.fillMaxSize().padding(top = if (app.booper.data.Extra.flag("oneHand")) (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.3f).dp else 0.dp)) { Root(); LiftLayer() }
                        PatternGate()
                    }
                }
            }
        }
    }

    // autofill asks the screen as well; a window that is not there must not end the app (see SafeContext)
    override fun startIntentSender(intent: android.content.IntentSender, fillInIntent: Intent?, flagsMask: Int, flagsValues: Int, extraFlags: Int, options: Bundle?) {
        app.booper.engine.quietly { super.startIntentSender(intent, fillInIntent, flagsMask, flagsValues, extraFlags, options) }
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); handle(intent) }
    private fun handle(i: Intent?) {
        Nav.host = Nav.mainStack
        if ((i?.action == Intent.ACTION_SEND || i?.action == Intent.ACTION_SEND_MULTIPLE) && i.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) {
            val uris = mutableListOf<android.net.Uri>()
            @Suppress("DEPRECATION")
            if (i.action == Intent.ACTION_SEND) (i.getParcelableExtra<android.net.Uri>(Intent.EXTRA_STREAM))?.let { uris += it }
            else i.getParcelableArrayListExtra<android.net.Uri>(Intent.EXTRA_STREAM)?.let { uris += it }
            Ui.share = ShareData(i.getStringExtra(Intent.EXTRA_TEXT).orEmpty(), uris)
            Nav.home()
            // a person picked right in the share menu: straight into that chat
            Ui.sharePick = i.getStringExtra("android.intent.extra.shortcut.ID")?.takeIf { Store.chat(it) != null && !Store.meta(it).locked }
            Nav.push(Screen.ShareTo)
            return
        }
        // a notification or a link opened meanwhile must not get what was meant for somebody else
        if (i != null && i.action != Intent.ACTION_MAIN) Ui.share = null
        if (i?.getBooleanExtra("update", false) == true) {
            // the tap on the notification is the answer: the download starts, the dialog shows how far it is
            val u = app.booper.engine.Updater
            if (u.found != null) { u.ask = true; u.install() } else u.check(true) { if (u.found != null) u.install() }
        }
        i?.getStringExtra("gitRepo")?.takeIf { it.isNotBlank() }?.let { repo ->
            val no = i.getIntExtra("gitNo", 0)
            val run = i.getLongExtra("gitRun", 0)
            Nav.home(); Nav.push(if (no > 0) Screen.GitTalk(repo, no) else if (run > 0) Screen.GitRun(repo, run, true) else Screen.GitRepo(repo, i.getStringExtra("gitTab") ?: "code"))
        }
        if (i?.getBooleanExtra("mail", false) == true) {
            i.getStringExtra("mailAcc")?.takeIf { it.isNotBlank() }?.let { MailStore.select(it) }
            // a sign-in that waits for this mail stays underneath
            if (Nav.stack.none { it is Screen.Login }) Nav.home()
            Nav.push(Screen.Mail)
            val uid = i.getLongExtra("uid", 0)
            if (uid > 0) Nav.push(Screen.MailView("INBOX", uid, i.getStringExtra("from").orEmpty(), i.getStringExtra("subject").orEmpty(), i.getLongExtra("date", 0), i.getStringExtra("mailAcc").orEmpty()))
        }
        i?.getStringExtra("human")?.takeIf { Store.account(it) != null }?.let { Nav.home(); openCheck(it) }
        i?.getStringExtra("chat")?.let {
            Nav.home(); Nav.openChat(it)
            // opened from a lock-screen notification: ask to unlock the phone right away, chat is already open behind it
            runCatching {
                val km = getSystemService(android.app.KeyguardManager::class.java)
                if (km.isKeyguardLocked) km.requestDismissKeyguard(this, null)
            }
        }
        // "Open with Booper" on a file in another app
        if (i?.action == Intent.ACTION_VIEW && i.data?.scheme == "content") {
            val u = i.data!!; i.data = null
            Nav.home(); lifecycleScope.launch { openUri(applicationContext, u, true) }
            return
        }
        i?.data?.toString()?.let { u ->
            // what Booper has no place for goes on to the browser
            if (!openLink(u)) runCatching { startActivity(Intent(Intent.ACTION_VIEW, u.toUri()).setPackage("com.android.chrome")) }
                .onFailure { runCatching { startActivity(Intent.createChooser(Intent(Intent.ACTION_VIEW, u.toUri()), null)) } }
        }
    }

    override fun onStop() { super.onStop(); app.booper.engine.Engine.front.value--; Store.flush(); if (!Nav.authing) { stoppedAt = SystemClock.elapsedRealtime(); rememberLeft() }; app.booper.engine.Notifier.publishShare() }

    /** How many times the phone has started: a restart always asks again. */
    private fun boot() = runCatching { android.provider.Settings.Global.getInt(contentResolver, android.provider.Settings.Global.BOOT_COUNT) }.getOrDefault(-1)
    private fun rememberLeft() {
        val e = getSharedPreferences("booper", 0).edit()
        if (locked) e.remove("lockLeft") else e.putLong("lockLeft", SystemClock.elapsedRealtime()).putInt("lockBoot", boot())
        e.apply()
    }
    private fun leftUnlockedJustNow(): Boolean {
        val sp = getSharedPreferences("booper", 0)
        val at = sp.getLong("lockLeft", -1)
        val away = SystemClock.elapsedRealtime() - at
        return at >= 0 && boot() >= 0 && sp.getInt("lockBoot", -2) == boot() && away >= 0 && away <= Prefs.v.appLockTimeoutSec * 1000L
    }
    override fun onStart() {
        super.onStart()
        app.booper.engine.Heat.touched = SystemClock.uptimeMillis()
        app.booper.engine.Engine.front.value++
        val s = Prefs.v
        // away for a minute: the vault is closed again
        if (stoppedAt != 0L && SystemClock.elapsedRealtime() - stoppedAt > 60_000 && !Nav.authing) HiddenVault.close()
        if (!s.appLock || stoppedAt == 0L || Nav.authing || locked) return
        if (SystemClock.elapsedRealtime() - Nav.authEndedAt < 3000) return
        when (s.lockMode) {
            0 -> if (!sessionUnlocked) locked = true
            1 -> if (SystemClock.elapsedRealtime() - stoppedAt > s.appLockTimeoutSec * 1000L) { locked = true; sessionUnlocked = false }
            else -> { locked = true; sessionUnlocked = false }
        }
    }
    override fun onDestroy() {
        if (isFinishing && !isChangingConfigurations) sessionUnlocked = false
        if (Nav.activity === this) Nav.activity = null; super.onDestroy()
    }
}

@Composable
fun LockScreen(unlock: () -> Unit) {
    LaunchedEffect(Unit) { unlock() }
    // black screen with the logo and a big fingerprint target; tapping it brings the system prompt back
    Column(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        androidx.compose.material3.Icon(androidx.compose.ui.res.painterResource(app.booper.R.drawable.fg_default), null, Modifier.size(96.dp), tint = androidx.compose.ui.graphics.Color.White)
        Spacer(Modifier.height(18.dp))
        Text("Booper", fontSize = 30.sp, color = androidx.compose.ui.graphics.Color.White)
        Spacer(Modifier.height(48.dp))
        Box(Modifier.size(84.dp).clip(androidx.compose.foundation.shape.CircleShape).clickable { unlock() }, contentAlignment = Alignment.Center) {
            androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Outlined.Fingerprint, null, Modifier.size(60.dp), tint = androidx.compose.ui.graphics.Color.White)
        }
        Text(L("Unlock"), Modifier.padding(top = 16.dp).clickable { unlock() }.padding(12.dp), color = androidx.compose.ui.graphics.Color.White, fontSize = 16.sp)
    }
}

@Composable
fun Root(stack: androidx.compose.runtime.snapshots.SnapshotStateList<Screen> = Nav.mainStack, base: (@Composable () -> Unit)? = null) {
    BackHandler(stack.size > 1) { Nav.host = stack; Nav.pop() }
    var lastSize by remember { mutableStateOf(stack.size) }
    val forward = stack.size >= lastSize
    SideEffect { lastSize = stack.size }
    if (base != null) OnePane(stack, forward, base)
    else androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
        // a tablet (or a big phone) held sideways: the list on the left, the chat on the right
        val wide = maxWidth >= 600.dp && maxWidth > maxHeight
        val columns = (maxWidth.value / 250).toInt().coerceIn(2, 4)
        SideEffect { Nav.wide = wide; Panes.on = wide; Panes.columns = columns; if (!wide && Panes.owns(Nav.host)) Nav.host = Nav.mainStack }
        if (wide) PaneRow(maxWidth) else OnePane(stack, forward, null)
    }
    if (base != null) return
    ProblemReportDialog()
    UpdateDialog()
    VaultDialog()
    if (app.booper.engine.Safe.locked) LockedStoreNotice()
    // invite links open as a draggable sheet over whatever screen is showing
    Ui.joinLink?.takeIf { inviteNetwork(it) != null }?.let { InviteSheet(it) { Ui.joinLink = null } }
}


/** Floating quick-reply window opened from notifications . */
class QuickReplyActivity : FragmentActivity() {
    private val stack = mutableStateListOf<Screen>()
    override fun onStart() { super.onStart(); app.booper.engine.Engine.front.value++ }
    override fun onStop() { super.onStop(); app.booper.engine.Engine.front.value--; Store.flush() }
    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean { app.booper.engine.Heat.touched = SystemClock.uptimeMillis(); Nav.host = stack; return super.dispatchTouchEvent(ev) }
    override fun onDestroy() { if (Nav.host === stack) Nav.host = Nav.mainStack; super.onDestroy() }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val key = intent.getStringExtra("chat") ?: run { finish(); return }
        val bubble = intent.getBooleanExtra("bubble", false) || (Build.VERSION.SDK_INT >= 31 && isLaunchedFromBubble)
        val needLock = if (bubble) Prefs.v.lockBubbles && (Prefs.v.appLock || (Store.meta(key).locked && Prefs.v.chatLock))
            else (Prefs.v.appLock && !(Prefs.v.lockMode == 0 && MainActivity.sessionUnlocked)) || (Store.meta(key).locked && Prefs.v.chatLock)
        if (needLock) {
            startActivity(Intent(this, MainActivity::class.java).putExtra("chat", key)); finish(); return
        }
        Nav.host = stack
        stack.add(Screen.Chat(key))
        setContent {
            val s by Prefs.s.collectAsState()
            BooperTheme(s) {
                androidx.compose.material3.Surface(Modifier.fillMaxSize(), color = androidx.compose.ui.graphics.Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground) {
                    Root(stack) { ChatView(key, quick = !bubble, bubble = bubble, onClose = { finish() }) }
                }
            }
        }
    }
}


/** Chat inside an Android conversation bubble (no lock prompt unless enabled in Labs). */
class BubbleActivity : FragmentActivity() {
    private val stack = mutableStateListOf<Screen>()
    override fun onStop() { super.onStop(); Store.flush() }
    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean { app.booper.engine.Heat.touched = SystemClock.uptimeMillis(); Nav.host = stack; return super.dispatchTouchEvent(ev) }
    // folded away, a bubble is not always stopped: only an unfolded one is in front
    override fun onResume() { super.onResume(); Nav.host = stack; app.booper.engine.Engine.bubbleFront++; app.booper.engine.Engine.front.value++ }
    override fun onPause() { super.onPause(); app.booper.engine.Engine.front.value--; app.booper.engine.Engine.bubbleFront-- }
    override fun onDestroy() { if (Nav.host === stack) Nav.host = Nav.mainStack; super.onDestroy() }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val key = intent.getStringExtra("chat") ?: run { finish(); return }
        val s0 = Prefs.v
        var locked by mutableStateOf(s0.lockBubbles && (s0.appLock || (Store.meta(key).locked && s0.chatLock)))
        stack.add(Screen.Chat(key))
        setContent {
            val s by Prefs.s.collectAsState()
            BooperTheme(s) {
                androidx.compose.material3.Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
                    if (locked) LockScreen {
                        PatternLock.load()
                        if (PatternLock.on) { PatternLock.ask = L("Unlock Booper") to { locked = false } } else {
                        androidx.biometric.BiometricPrompt(this, androidx.core.content.ContextCompat.getMainExecutor(this), object : androidx.biometric.BiometricPrompt.AuthenticationCallback() {
                            override fun onAuthenticationSucceeded(r: androidx.biometric.BiometricPrompt.AuthenticationResult) { locked = false }
                        }).authenticate(androidx.biometric.BiometricPrompt.PromptInfo.Builder().setTitle(L("Unlock Booper"))
                            .setAllowedAuthenticators(androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK or androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL).build()) }
                    } else Root(stack) { ChatView(key, quick = false, bubble = true, onClose = { finish() }) }
                    PatternGate()
                }
            }
        }
    }
}


/** After a crash / ANR: offer to open a prefilled GitHub issue. */
@Composable
fun ProblemReportDialog() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var problem by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { problem = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { app.booper.engine.Backup.pendingProblem(ctx) } }
    val p = problem ?: return
    val anr = p.startsWith("ANR")
    val done = { app.booper.engine.Backup.clearProblem(ctx); problem = null }
    val clip = androidx.compose.ui.platform.LocalClipboardManager.current
    androidx.compose.material3.AlertDialog(onDismissRequest = done,
        icon = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Outlined.BugReport, null) },
        title = { Text(if (anr) L("Booper stopped responding") else L("Booper crashed")) },
        text = {
            androidx.compose.foundation.layout.Column {
                Text(L("Do you want to report this as an issue? It opens GitHub with the error filled in; you can check it before sending."))
                Text(p.lineSequence().drop(1).take(4).joinToString("\n"), Modifier.padding(top = 10.dp), fontSize = 11.sp, maxLines = 4,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
            }
        },
        confirmButton = { androidx.compose.material3.TextButton({
            runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, app.booper.engine.Backup.issueUrl(p).toUri())) }; done()
        }) { Text(L("Report issue")) } },
        dismissButton = { androidx.compose.foundation.layout.Row {
            androidx.compose.material3.TextButton({ clip.setText(androidx.compose.ui.text.AnnotatedString(p)); done() }) { Text(L("Copy")) }
            androidx.compose.material3.TextButton(done) { Text(L("No")) }
        } })
}

@Composable
private fun OnePane(stack: androidx.compose.runtime.snapshots.SnapshotStateList<Screen>, forward: Boolean, base: (@Composable () -> Unit)?) {
    val tabs = setOf(Screen.Inbox, Screen.Mail, Screen.Feed)
    // keeps tabs, folders and scroll positions of a page for when one goes back to it
    val saved = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    AnimatedContent(stack.last(), transitionSpec = {
        // Inbox, Mail and Social change in place: the bar below them stands still
        if (initialState in tabs && targetState in tabs) return@AnimatedContent androidx.compose.animation.EnterTransition.None togetherWith androidx.compose.animation.ExitTransition.None
        Nav.grown?.let { (page, at) ->
            val time = androidx.compose.animation.core.tween<Float>(300, easing = androidx.compose.animation.core.FastOutSlowInEasing)
            if (targetState === page) return@AnimatedContent (androidx.compose.animation.scaleIn(time, 0.08f, at) + fadeIn(time)) togetherWith fadeOut(time)
            // on the way back the list lies under the page that shrinks
            if (initialState === page && !forward) return@AnimatedContent (fadeIn(time) togetherWith (androidx.compose.animation.scaleOut(time, 0.08f, at) + fadeOut(time))).apply { targetContentZIndex = -1f }
        }
        val way = Nav.turn
        if (way != 0) {
            // the next conversation pushes this one out, the way the finger went
            val quick = androidx.compose.animation.core.tween<androidx.compose.ui.unit.IntOffset>(200, easing = androidx.compose.animation.core.FastOutSlowInEasing)
            val to = if (way > 0) 1 else -1
            return@AnimatedContent if (kotlin.math.abs(way) == 1) androidx.compose.animation.slideInHorizontally(quick) { it * to } togetherWith androidx.compose.animation.slideOutHorizontally(quick) { -it * to }
            else androidx.compose.animation.slideInVertically(quick) { it * to } togetherWith androidx.compose.animation.slideOutVertically(quick) { -it * to }
        }
        val spec = androidx.compose.animation.core.tween<androidx.compose.ui.unit.IntOffset>(260, easing = androidx.compose.animation.core.FastOutSlowInEasing)
        if (forward) (androidx.compose.animation.slideInHorizontally(spec) { it / 3 } + fadeIn()) togetherWith (androidx.compose.animation.slideOutHorizontally(spec) { -it / 6 } + fadeOut())
        else (androidx.compose.animation.slideInHorizontally(spec) { -it / 6 } + fadeIn()) togetherWith (androidx.compose.animation.slideOutHorizontally(spec) { it / 3 } + fadeOut())
    }, label = "nav") { s ->
        saved.SaveableStateProvider(System.identityHashCode(s)) { if (base != null && s === stack.first()) base() else ScreenOf(s) }
    }
}

@Composable
internal fun ScreenOf(s: Screen) {
        when (s) {
        Screen.Inbox -> InboxScreen()
        Screen.Spaces -> SpacesScreen()
        is Screen.Discord -> DiscordScreen(s.accId)
        is Screen.Claude -> ClaudeHome(s.accId)
        is Screen.Duet -> DuetScreen(s.accId)
        is Screen.ClaudeTalk -> ClaudeTalkScreen(s.accId, s.kind, s.id, s.org, temp = s.temp, no = s.no)
        is Screen.Ai -> AiHome(s.accId)
        is Screen.Notebooks -> NotebooksScreen(s.accId)
        is Screen.Notebook -> NotebookScreen(s.accId, s.id, s.title)
        is Screen.AiTalk -> AiTalkScreen(s.accId, s.id, s.title, s.path, s.temp, no = s.no)
        is Screen.LocalGroup -> LocalGroupScreen(s.id)
        is Screen.LocalGroupEdit -> LocalGroupEdit(s.id)
        is Screen.Chat -> {
            val acc = s.key.substringBefore('|')
            val claude = if (Store.account(acc)?.network == app.booper.data.Network.CLAUDE_WEB) claudePath(s.key.substringAfter('|')) else null
            val ai = if (app.booper.engine.PageAi.has(Store.account(acc)?.network)) app.booper.engine.PageAi.path(s.key.substringAfter('|')) else null
            if (claude != null) ClaudeTalkScreen(acc, claude.first, if (claude.first == "code") "cse_" + claude.second.removePrefix("cse_").removePrefix("session_") else claude.second, "", s.key)
            else if (ai != null) AiTalkScreen(acc, ai, Store.chat(s.key)?.title.orEmpty(), chatKey = s.key) else ChatScreen(s.key)
        }
        is Screen.Split -> SplitScreen(s.a, s.b)
        is Screen.ChatInfo -> ChatInfoScreen(s.key, s.from)
        is Screen.Face -> FaceScreen(s)
        is Screen.MediaView -> GalleryScreen(listOf(GalleryItem(s.src, false)), 0)
        is Screen.Gallery -> GalleryScreen(s.items, s.start)
        is Screen.TextFile -> TextFileScreen(s.path, s.name)
        is Screen.FileView -> FileViewScreen(s.path, s.name)
        Screen.Files -> FilesScreen()
        is Screen.ChatMedia -> ChatMediaScreen(s.key)
        is Screen.PhotoStack -> PhotoStackScreen(s.items)
        is Screen.Person -> PersonScreen(s)
        is Screen.Web -> WebScreen(s.accId, s.title)
        is Screen.Look -> LookScreen(s.path)
        is Screen.PrivateAsk -> PrivateAskScreen()
        is Screen.Link -> LinkScreen(s.url, s.accId)
        is Screen.PostPage -> if (s.src == "wk") WikiScreen(s.id) else PostScreen(s.src, s.id)
        is Screen.Dot -> DotScreen(s.accId)
        is Screen.Codex -> CodexScreen(s.accId)
        is Screen.CodexTask -> CodexTaskScreen(s.accId, s.id, s.title)
        is Screen.CodexUse -> CodexUseScreen(s.accId)
        is Screen.Shelf -> ShelfScreen(s.src, s.saved)
        is Screen.Login -> LoginScreen(s.accId, s.fresh)
        Screen.Customize -> CustomizeScreen()
        Screen.NewChat -> NewChatScreen()
        Screen.CreateGroup -> CreateGroupScreen()
        Screen.Settings -> SettingsScreen()
        Screen.Stories -> StoriesScreen()
        Screen.Blast -> BlastScreen()
        Screen.Recap -> RecapScreen()
        Screen.Notes -> NotesScreen()
        Screen.Usage -> UsageScreen()
        Screen.DataUse -> DataUseScreen()
        Screen.HeatUse -> HeatScreen()
        Screen.Feed -> FeedScreen()
        is Screen.GitRepo -> GitRepoScreen(s.repo, s.tab)
        is Screen.GitTalk -> GitTalkScreen(s.repo, s.n)
        is Screen.GitRun -> GitRunScreen(s.repo, s.id, s.get)
        is Screen.GitFile -> GitFileScreen(s.repo, s.path, s.ref, s.push, s.fresh)
        is Screen.GitJoin -> GitJoinScreen(s.repo, s.base, s.head)
        is Screen.GitDiff -> GitDiffScreen(s.repo, s.what, s.title)
        is Screen.IgProfile -> IgProfileScreen(s.accId, s.user)
        is Screen.IgPost -> IgPostScreen(s.accId, s.id)
        Screen.Mail -> MailScreen()
        is Screen.MailView -> MailViewScreen(s.acc.ifBlank { MailStore.user }, s.folder, s.uid, s.from, s.subject, s.date)
        is Screen.MailCompose -> MailComposeScreen(s.to, s.cc, s.subject, s.body, s.replyId, s.acc)
        is Screen.Video -> GalleryScreen(listOf(GalleryItem(s.src, true)), 0)
        Screen.Accounts -> AccountsScreen()
        Screen.AiAll -> AiAllScreen()
        Screen.ShareTo -> ShareToScreen()
        Screen.Appearance -> AppearanceScreen()
        Screen.Notifications -> NotificationsScreen()
        Screen.Privacy -> PrivacyScreen()
        Screen.Labs -> LabsScreen()
        Screen.Storage -> StorageScreen()
        Screen.AppIcon -> AppIconScreen()
        Screen.SendLater -> SendLaterScreen()
        Screen.About -> AboutScreen()
        Screen.CrashLog -> CrashLogScreen()
        Screen.RedditFilter -> RedditFilterScreen()
        Screen.SocialNews -> SocialNewsScreen()
        is Screen.Starred -> StarredScreen(s.key)
        is Screen.ChatStats -> ChatStatsScreen(s.key)
        Screen.Past -> PastScreen()
        Screen.Car -> CarScreen()
        is Screen.Place -> PlaceScreen(s.key, s.id, s.text)
    }
}

/** The phone's key store did not hand out the key: nothing can be read, and nothing is overwritten either. */
@Composable
private fun LockedStoreNotice() {
    var show by remember { mutableStateOf(true) }
    if (show) androidx.compose.material3.AlertDialog(onDismissRequest = { show = false }, title = { Text(L("Your chats are locked")) },
        text = { Text(L("The phone did not hand out the key for the encrypted messages. Nothing is lost: close Booper and open it again, or restart the phone.")) },
        confirmButton = { androidx.compose.material3.TextButton({ android.os.Process.killProcess(android.os.Process.myPid()) }) { Text(L("Close")) } })
}

/** Offers the new version that was found. */
@Composable
private fun UpdateDialog() {
    val u = app.booper.engine.Updater
    val r = u.found ?: return
    if (!u.ask) return
    androidx.compose.material3.AlertDialog(onDismissRequest = { u.ask = false }, title = { Text(L("New version of Booper") + " " + r.tag) }, text = {
        Column {
            Text(when { u.error.isNotBlank() -> L(u.error); u.progress >= 0 -> L("Downloading…") + " ${u.progress}%"; else -> "%.0f MB".format(r.size / 1048576f) })
            if (u.progress >= 0) androidx.compose.material3.LinearProgressIndicator({ u.progress / 100f }, Modifier.padding(top = 12.dp))
        }
    }, confirmButton = { androidx.compose.material3.TextButton({ u.install() }, enabled = u.progress < 0) { Text(L("Download and install")) } },
        dismissButton = { androidx.compose.material3.TextButton({ u.ask = false }) { Text(L("Later")) } })
}

private val frameDesk by lazy { android.os.Handler(android.os.HandlerThread("frames").apply { start() }.looper) }
