package app.booper.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.booper.data.splitText

/** [text] in [n] parts of about the same length, cut between paragraphs, lines or words. */
internal fun inParts(text: String, n: Int): List<String> {
    if (n <= 1) return listOf(text)
    // a cut lies before the limit, so the limit grows until the parts are few enough
    var size = (text.length + n - 1) / n
    while (true) { val l = splitText(text, size); if (l.size <= n) return l; size += maxOf(1, size / 20) }
}

/** Asks how a long text is divided: in so many parts, or none longer than a number of characters. [max]: what the network takes at once. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SplitDialog(text: String, max: Int, close: () -> Unit, done: (List<String>) -> Unit) {
    var count by remember { mutableStateOf(2) }
    var most by remember { mutableStateOf("") }
    val limit = most.toIntOrNull()?.takeIf { it >= 100 }
    val parts = remember(text, count, limit) { (if (limit != null) splitText(text, limit) else inParts(text, count)).flatMap { splitText(it, max) } }
    AlertDialog(close, containerColor = Color.Black, title = { Text(L("Split the text")) },
        dismissButton = { TextButton(close) { Text(L("Cancel")) } },
        confirmButton = { TextButton({ close(); done(parts) }) { Text(L("Split")) } },
        text = { Column {
            Text(L("Number of parts"), fontSize = 13.sp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(2, 3, 4, 5, 8, 10).forEach { n -> FilterChip(limit == null && count == n, { count = n; most = "" }, { Text("$n") }) } }
            OutlinedTextField(most, { v -> most = v.filter { it.isDigit() }.take(7) }, Modifier.fillMaxWidth().padding(top = 8.dp), singleLine = true, label = { Text(L("Or: characters in each part at most")) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            Text(L("%1\$d parts, the longest has %2\$d characters").format(parts.size, parts.maxOfOrNull { it.length } ?: 0), Modifier.padding(top = 10.dp), fontSize = 13.sp)
        } })
}
