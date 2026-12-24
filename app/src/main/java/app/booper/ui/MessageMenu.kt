package app.booper.ui

import app.booper.data.Extra

/** Which rows the menu of a message has; the rest are one long press or the settings away. */
object MessageMenu {
    val rows = listOf(
        "edit" to "Edit", "download" to "Download", "copy" to "Copy", "pin" to "Pin message", "quote" to "Add to reply", "ai" to "Ask AI",
        "notes" to "Save to my notes", "issue" to "Open a GitHub issue", "later" to "Reply later", "translate" to "Translate", "forward" to "Forward",
        "unread" to "Mark as Unread", "sticker" to "Save sticker", "star" to "Star", "share" to "Share",
    )
    private const val OFF = "quote,ai,notes,issue,unread,star"
    fun hidden(): Set<String> = Extra.text("menuHidden", OFF).split(',').filter { it.isNotEmpty() }.toSet()
    fun show(id: String, on: Boolean) = keep(if (on) hidden() - id else hidden() + id)
    fun showAll() = keep(emptySet())
    // a lone comma stands for "none hidden": an empty text would bring the first choice back
    private fun keep(l: Set<String>) = Extra.put("menuHidden", l.joinToString(",").ifEmpty { "," })
}
