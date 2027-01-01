package app.booper

import android.app.Application
import app.booper.data.Prefs
import app.booper.data.Store
import app.booper.engine.Engine
import app.booper.engine.Notifier
import app.booper.service.SyncService

class BooperApp : Application(), coil.ImageLoaderFactory {
    // the same for windows asked for through the app itself (see SafeContext)
    override fun startIntentSender(intent: android.content.IntentSender, fillInIntent: android.content.Intent?, flagsMask: Int, flagsValues: Int, extraFlags: Int, options: android.os.Bundle?) {
        app.booper.engine.quietly { super.startIntentSender(intent, fillInIntent, flagsMask, flagsValues, extraFlags, options) }
    }
    override fun startIntentSender(intent: android.content.IntentSender, fillInIntent: android.content.Intent?, flagsMask: Int, flagsValues: Int, extraFlags: Int) {
        app.booper.engine.quietly { super.startIntentSender(intent, fillInIntent, flagsMask, flagsValues, extraFlags) }
    }

    /** Animated stickers and GIFs play wherever a picture is shown. */
    override fun newImageLoader(): coil.ImageLoader = coil.ImageLoader.Builder(this).components {
        add(coil.decode.SvgDecoder.Factory())
        if (android.os.Build.VERSION.SDK_INT >= 28) add(coil.decode.ImageDecoderDecoder.Factory()) else add(coil.decode.GifDecoder.Factory())
    }
        .okHttpClient { okhttp3.OkHttpClient.Builder().eventListener(app.booper.engine.DataUse.listener).addInterceptor { c ->
            val r = c.request(); val wiki = r.url.host.endsWith("wikimedia.org") || r.url.host.endsWith("wikipedia.org")
            val q = if (r.url.host.endsWith("pximg.net")) r.newBuilder().header("Referer", "https://www.pixiv.net/").build() else if (wiki) r.newBuilder().header("User-Agent", Engine.OWN_UA).build() else r
            var a = c.proceed(q); var n = 0
            // Wikipedia hands out only so many pictures at once: the rest come a moment later
            while (wiki && a.code == 429 && n < 3) { val s = (a.header("Retry-After")?.toLongOrNull() ?: 0L).coerceIn(1L shl n, 8L); a.close(); Thread.sleep(s * 1000); n++; a = c.proceed(q) }
            a
        }.build() }
        // kept with the app's files: Android empties the cache folder when space runs low, and signed addresses can not be asked twice
        .diskCache { coil.disk.DiskCache.Builder().directory(java.io.File(filesDir, "image_cache")).maxSizeBytes(300L * 1024 * 1024).build() }
        .respectCacheHeaders(false)
        .build()

    override fun onCreate() {
        super.onCreate()
        app.booper.engine.Backup.installCrashLogger(this)
        app.booper.engine.Safe.init(this)
        Prefs.init(this)
        // the store asks it for the app context
        Engine.init(this)
        Store.init(this)
        Notifier.init(this)
        Thread { app.booper.engine.Contacts.load(this) }.start()
        app.booper.engine.Native.init(this)
        // asked for: everything runs in the background again as it did; what was chosen to stop there is forgotten once
        if (!app.booper.data.Extra.flag("bg_back")) {
            app.booper.data.Extra.set("bg_back", true)
            app.booper.data.Extra.set("rest_all", false)
            (app.booper.data.Network.entries.filter { it.native }.map { it.id } + app.booper.engine.Rest.MAIL + app.booper.engine.Rest.GIT + app.booper.engine.Rest.CLAUDE).forEach { app.booper.data.Extra.put("bg_$it", "") }
            app.booper.service.QuietKeep.fit(this)
        }
        Engine.startAll()
        app.booper.service.MailJob.plan(this)
        // keep-media policy: delete cached media older than N days
        Prefs.v.keepMediaDays.takeIf { it > 0 }?.let { d ->
            Thread { val cut = System.currentTimeMillis() - d * 86_400_000L; Engine.mediaDir().listFiles()?.filter { it.lastModified() < cut }?.forEach { it.delete() } }.start()
        }
        app.booper.engine.AiQueue.rearm()
        app.booper.engine.Planned.rearm()
        app.booper.engine.GitWatch.start()
        app.booper.engine.Expire.rearm()
        SyncService.start(this)
        app.booper.service.ChatWidget.watch(this)
        app.booper.engine.Updater.check()
    }
}
