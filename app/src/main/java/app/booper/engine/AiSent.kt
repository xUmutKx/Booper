package app.booper.engine

/** What was attached to a message, kept on the phone: the services give back little more than the names. */
object AiSent {
    private fun key(acc: String, text: String, names: List<String>) = "sent|$acc|" + text.trim().ifEmpty { names.joinToString("/") }
    fun keep(acc: String, text: String, files: List<ClaudeFile>) {
        if (files.isNotEmpty()) AiDrafts.setFiles(key(acc, text, files.map { it.name }), files)
    }
    fun of(acc: String, text: String, names: List<String>): List<ClaudeFile> =
        if (text.isBlank() && names.isEmpty()) emptyList() else AiDrafts.files(key(acc, text, names))
}
