package app.booper.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Name, time and place of an event to invite a chat to. */
@Composable
internal fun EventDialog(onDismiss: () -> Unit, send: (name: String, about: String, place: String, at: Long) -> Unit) {
    var name by remember { mutableStateOf("") }
    var about by remember { mutableStateOf("") }
    var place by remember { mutableStateOf("") }
    var at by remember { mutableStateOf(0L) }
    var picking by remember { mutableStateOf(false) }
    if (picking) { TimePickDialog(L("When"), { picking = false }) { at = it }; return }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(L("New event")) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(name, { name = it.take(100) }, Modifier.fillMaxWidth(), label = { Text(L("Name")) }, singleLine = true)
            TextButton({ picking = true }) { Text(if (at == 0L) L("Pick a time") else stamp(at)) }
            OutlinedTextField(place, { place = it.take(200) }, Modifier.fillMaxWidth(), label = { Text(L("Place (optional)")) }, singleLine = true)
            OutlinedTextField(about, { about = it.take(1000) }, Modifier.fillMaxWidth(), label = { Text(L("Description (optional)")) })
        }
    }, confirmButton = { TextButton({ send(name.trim(), about.trim(), place.trim(), at) }, enabled = name.isNotBlank() && at > 0) { Text(L("Send")) } },
        dismissButton = { TextButton(onDismiss) { Text(L("Cancel")) } })
}
