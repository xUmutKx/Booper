package app.booper.engine

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract

/** Phone address book lookup: shows saved names instead of bare numbers. */
object Contacts {
    @Volatile private var map: Map<String, String> = emptyMap()
    private val num = Regex("""\+?\d[\d\s\-()]{6,}\d""")

    private fun key(n: String): String = n.filter { it.isDigit() }.takeLast(10)

    fun load(c: Context) {
        if (c.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return
        runCatching {
            val m = HashMap<String, String>()
            c.contentResolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME), null, null, null)?.use { cur ->
                while (cur.moveToNext()) {
                    val n = cur.getString(0) ?: continue; val d = cur.getString(1) ?: continue
                    val k = key(n); if (k.length >= 7) m[k] = d
                    val k2 = n.filter { it.isDigit() }; if (k2.length >= 7) m[k2] = d
                }
            }
            map = m
        }
    }

    /** Name for a phone-number-looking string, or the input unchanged. */
    fun name(s: String): String {
        val t = s.trim().removePrefix("~").trim()
        if (map.isEmpty() || !num.matches(t)) return s
        return map[key(t)] ?: s
    }

    /** WhatsApp LIDs are 13+ digit ids with no phone number behind them. */
    fun isLid(s: String) = s.trim().let { t -> t.length >= 13 && t.all { it.isDigit() } }

    /** Rewrites a "+905551234567: text" preview prefix. */
    fun preview(p: String): String {
        if (map.isEmpty()) return p
        val i = p.indexOf(": "); if (i <= 0) return p
        val who = p.substring(0, i); val r = name(who)
        return if (r === who) p else r + p.substring(i)
    }
}
