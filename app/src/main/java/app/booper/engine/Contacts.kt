package app.booper.engine

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract

/** Phone address book lookup: shows saved names instead of bare numbers. */
object Contacts {
    @Volatile private var map: Map<String, String> = emptyMap()
    private val num = Regex("""\+?\d[\d\s\-()]{6,}\d""")

    /** Hidden WhatsApp ids (digits) and the phone number behind each. */
    private val lids = java.util.concurrent.ConcurrentHashMap<String, String>()
    fun learn(lid: String, pn: String) {
        val l = lid.substringAfter('|').substringBefore('@').substringBefore(':'); val p = pn.substringAfter('|').substringBefore('@').filter { it.isDigit() }
        if (l.isNotEmpty() && p.length >= 7) lids[l] = p
    }

    /** A title or name that is only a hidden id becomes the saved name or number behind it; anything else stays. */
    fun clean(s: String): String {
        val t = s.trim().removePrefix("~").trim()
        val lid = t.endsWith("@lid")
        val d = t.substringBefore('@').removePrefix("+")
        if (d.length < 13 || !d.all { it.isDigit() }) return s
        val phone = lids[d]
        // phone numbers reach 13 digits, hidden ids are longer
        if (phone == null && !lid && d.length < 14) return s
        return if (phone != null) name("+$phone") else hidden(d)
    }

    /** Somebody whose number WhatsApp does not tell: the end of their id keeps them apart. */
    private fun hidden(d: String) = app.booper.ui.L("Hidden number") + " ·" + d.takeLast(4)
    /** A title that says nothing about who or what it is; such a one is asked for again. */
    fun unnamed(title: String, id: String): Boolean {
        val t = title.trim()
        if (t.isEmpty() || t == id || t == id.substringBefore('@') || t == "Unknown number" || t == "Bilinmeyen numara") return true
        if (t.startsWith(app.booper.ui.L("Hidden number")) || t.endsWith("@lid") || t.endsWith("@g.us")) return true
        return t.removePrefix("+").let { it.length >= 14 && it.all { c -> c.isDigit() } }
    }

    private fun key(n: String): String = n.filter { it.isDigit() }.takeLast(10)

    /** Everybody in the phone's contacts: the name and the number as it was saved. */
    @Volatile var book: List<Pair<String, String>> = emptyList()
        private set

    fun load(c: Context) {
        if (c.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return
        runCatching {
            val m = HashMap<String, String>(); val all = ArrayList<Pair<String, String>>()
            c.contentResolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME), null, null, null)?.use { cur ->
                while (cur.moveToNext()) {
                    val n = cur.getString(0) ?: continue; val d = cur.getString(1) ?: continue
                    all.add(d to n)
                    val k = key(n); if (k.length >= 7) m[k] = d
                    val k2 = n.filter { it.isDigit() }; if (k2.length >= 7) m[k2] = d
                }
            }
            map = m; book = all
        }
    }

    /** Name for a phone-number-looking string, or the input unchanged. */
    fun name(s: String): String {
        val t = s.trim().removePrefix("~").trim()
        if (t.endsWith("@lid")) return clean(t)
        if (!num.matches(t)) return s
        if (t.removePrefix("+").let { d -> d.all { it.isDigit() } && (lids.containsKey(d) || d.length >= 14) }) return clean(t)
        if (map.isEmpty()) return fmt(t)
        return map[key(t)] ?: fmt(t)
    }

    /** Turkish numbers as "+90 506 516 32 13"; anything else is left as it came. */
    fun fmt(n: String): String {
        val d = n.filter { it.isDigit() }
        return if (d.length == 12 && d.startsWith("90")) "+90 ${d.substring(2, 5)} ${d.substring(5, 8)} ${d.substring(8, 10)} ${d.substring(10)}"
        else if (d.length == 11 && d.startsWith("0")) "+90 ${d.substring(1, 4)} ${d.substring(4, 7)} ${d.substring(7, 9)} ${d.substring(9)}"
        else n
    }

    /** WhatsApp LIDs are 13+ digit ids with no phone number behind them. */
    fun isLid(s: String) = s.trim().let { t -> t.length >= 13 && t.all { it.isDigit() } }

    private val tag = Regex("""@(\+\d{8,15})(?!\d)""")
    /** "@+905551234567" of someone the network has no name for: the address book may have one. */
    fun tags(t: String): String = if ("@+" !in t) t else tag.replace(t) { "@" + name(it.groupValues[1]) }

    fun byPhone(phone: String): String? = key(phone).takeIf { it.length >= 7 }?.let { map[it] }

    /** Rewrites a "+905551234567: text" preview prefix. */
    fun preview(line: String): String {
        val p = tags(line)
        if (map.isEmpty()) return p
        val i = p.indexOf(": "); if (i <= 0) return p
        val who = p.substring(0, i); val r = name(who)
        return if (r === who) p else r + p.substring(i)
    }
}
