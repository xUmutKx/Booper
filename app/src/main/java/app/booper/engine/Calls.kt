package app.booper.engine

import app.booper.ui.CallActivity
import android.Manifest
import android.app.Activity
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.widget.Toast
import app.booper.data.Kind
import app.booper.data.Network
import app.booper.data.Store
import app.booper.ui.L

/**
 * Starts a call at once. WhatsApp calls run in Booper itself (see [Voip]). WhatsApp and Telegram also put a "call" entry on the contacts they know; opening that entry rings
 * without another tap. The call itself runs in their app, no other app is let into it.
 */
object Calls {
    private fun installed(c: Context, p: String) = runCatching { c.packageManager.getPackageInfo(p, 0) }.isSuccess
    private fun toast(c: Context, t: String) = Toast.makeText(c, t, Toast.LENGTH_LONG).show()

    fun whatsApp(c: Context): String? = listOf("com.whatsapp", "com.whatsapp.w4b").firstOrNull { installed(c, it) }
    /** The number of the person behind [key], under any id that is merged with it. */
    fun number(key: String): String? = Store.linked(key).firstOrNull { it.endsWith("@s.whatsapp.net") }?.substringAfter('|')?.substringBefore('@')?.takeIf { n -> n.all { it.isDigit() } }

    fun start(c: Context, key: String, video: Boolean) {
        val net = Store.account(key.substringBefore('|'))?.network
        if (Store.isCrowd(key)) { toast(c, L("Calls open in the official app")); return }
        val here = if (net == Network.TELEGRAM || net?.kind == Kind.WEB) null else Voip.target(key)
        if (here != null) { CallActivity.call(c, here, video); return }
        when {
            net == Network.TELEGRAM -> telegram(c, key, video)
            net?.kind == Kind.WEB -> Engine.call(key)
            number(key) != null -> whatsApp(c, number(key)!!, video)
            else -> toast(c, L("Calls open in the official app"))
        }
    }

    /** Leaves the call to the WhatsApp app. */
    fun official(c: Context, key: String, video: Boolean) { number(key)?.let { whatsApp(c, it, video) } }

    private fun may(c: Context): Boolean {
        val need = listOf(Manifest.permission.CALL_PHONE, Manifest.permission.READ_CONTACTS).filter { c.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (need.isEmpty()) return true
        (c as? Activity)?.requestPermissions(need.toTypedArray(), 7)
        toast(c, L("Allow this once, then call again"))
        return false
    }
    /** Opens the contact entry of [type] that belongs to [who]. */
    private fun entry(c: Context, type: String, who: List<String>, pkg: String): Boolean = runCatching {
        val id = c.contentResolver.query(ContactsContract.Data.CONTENT_URI, arrayOf(ContactsContract.Data._ID),
            "${ContactsContract.Data.MIMETYPE}=? AND ${ContactsContract.Data.DATA1} IN (${who.joinToString(",") { "?" }})", (listOf(type) + who).toTypedArray(), null)
            ?.use { if (it.moveToFirst()) it.getLong(0) else null } ?: return false
        c.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(ContentUris.withAppendedId(ContactsContract.Data.CONTENT_URI, id), type).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    }.getOrElse { android.util.Log.w("Booper", "call", it); false }

    private fun whatsApp(c: Context, n: String, video: Boolean) {
        val pkg = whatsApp(c)
        if (pkg == null) { runCatching { c.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:+$n")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }; return }
        if (!may(c)) return
        if (entry(c, "vnd.android.cursor.item/vnd.$pkg." + (if (video) "video.call" else "voip.call"), listOf("$n@s.whatsapp.net"), pkg)) return
        toast(c, L("Save this number in your contacts to call in one step"))
        runCatching { c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$n")).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
    private fun telegram(c: Context, key: String, video: Boolean) {
        val pkg = listOf("org.telegram.messenger", "org.telegram.messenger.web").firstOrNull { installed(c, it) }
        if (pkg == null) { toast(c, L("Telegram is not installed")); return }
        if (!may(c)) return
        val id = key.substringAfter('|').filter { it.isDigit() }
        if (entry(c, "vnd.android.cursor.item/vnd.org.telegram.messenger.android.call" + if (video) ".video" else "", listOf(id), pkg)) return
        toast(c, L("Save this number in your contacts to call in one step"))
        runCatching { c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("tg://openmessage?user_id=$id")).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}
