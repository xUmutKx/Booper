package app.booper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.data.Store
import app.booper.engine.Checks

/** The account whose page was opened for its check: once that is passed, the way leads back by itself. */
private var checkFor = ""
internal fun openCheck(accId: String) { checkFor = accId; Nav.push(Screen.Login(accId)) }

/** A site that wants to see a person says so here; only the person can show it, so its page is one tap away. [of]: null for all accounts. */
@Composable
internal fun HumanLines(of: Set<String>? = null) {
    val asked by Checks.asked.collectAsState(); val accounts by Store.accounts.collectAsState()
    if (asked.isNotEmpty()) accounts.filter { it.id in asked && it.enabled && (of == null || it.id in of) }.forEach { a ->
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable { openCheck(a.id) }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            NetTile(a.network, 32.dp, a.id); Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(L("%s wants to see that you are a person").format(a.network.title), fontWeight = FontWeight.SemiBold)
                Text(L("Until then no messages come. Pass its check yourself; Booper goes on by itself afterwards."), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.width(8.dp)); Text(L("Open the check"), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** On the page itself: goes back when the check that it was opened for is through. */
@Composable
internal fun BackAfterCheck(accId: String) {
    val asked by Checks.asked.collectAsState(); val open = accId in asked; var was by remember(accId) { mutableStateOf(open) }
    LaunchedEffect(open) {
        if (open) { was = true; return@LaunchedEffect }
        if (!was || checkFor != accId) return@LaunchedEffect
        kotlinx.coroutines.delay(1500)
        checkFor = ""
        if (Nav.stack.lastOrNull() == Screen.Login(accId)) Nav.pop()
    }
}
