package app.booper.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import app.booper.engine.CarMode

/** Large and quiet: who wrote, what, and one button. The screen stays on. */
@Composable
fun CarScreen() {
    val ctx = LocalContext.current
    val view = LocalView.current
    val mic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) { if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) mic.launch(Manifest.permission.RECORD_AUDIO) }
    DisposableEffect(Unit) {
        CarMode.start(); view.keepScreenOn = true
        onDispose { CarMode.stop(); view.keepScreenOn = false }
    }
    val m = CarMode.last
    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(L("Car mode"), Modifier.weight(1f), color = Color(0xFF8E8E93), fontSize = 20.sp)
            IconButton({ Nav.pop() }, Modifier.size(56.dp)) { Icon(Icons.Outlined.Close, L("Close"), Modifier.size(34.dp), tint = Color.White) }
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            if (m == null) Text(L("New messages are read out here. Then just say your answer."), color = Color.White, fontSize = 24.sp, lineHeight = 32.sp, textAlign = TextAlign.Center)
            else {
                Text(m.who, color = Color.White, fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Spacer(Modifier.height(14.dp))
                Text(m.text, color = Color(0xFFD0D0D4), fontSize = 26.sp, lineHeight = 34.sp, maxLines = 8, textAlign = TextAlign.Center)
            }
            if (CarMode.heard.isNotEmpty()) Text(L("You") + ": " + CarMode.heard, Modifier.padding(top = 26.dp), color = Color.White, fontSize = 26.sp, lineHeight = 34.sp, textAlign = TextAlign.Center)
            else if (CarMode.remark.isNotEmpty()) Text(CarMode.remark, Modifier.padding(top = 26.dp), color = Color(0xFF8E8E93), fontSize = 22.sp, lineHeight = 30.sp, textAlign = TextAlign.Center)
        }
        Text(when (CarMode.step) { CarMode.Step.WAIT -> if (m == null) L("Waiting for messages") else L("Tap to answer"); CarMode.Step.SPEAK -> L("Reading"); CarMode.Step.LISTEN -> L("Listening") },
            Modifier.padding(vertical = 14.dp), color = Color(0xFF8E8E93), fontSize = 20.sp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(84.dp).clip(CircleShape).background(Color(0xFF1C1C1E)).clickable(enabled = m != null) { CarMode.again() }, contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Replay, L("Read again"), Modifier.size(38.dp), tint = if (m != null) Color.White else Color(0xFF55555A))
            }
            Spacer(Modifier.width(26.dp))
            Box(Modifier.size(132.dp).clip(CircleShape).background(if (m == null) Color(0xFF1C1C1E) else Color.White).clickable(enabled = m != null) { CarMode.tap() }, contentAlignment = Alignment.Center) {
                Icon(if (CarMode.step == CarMode.Step.WAIT) Icons.Outlined.Mic else Icons.Outlined.Stop, null, Modifier.size(60.dp), tint = if (m == null) Color(0xFF55555A) else Color.Black)
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}
