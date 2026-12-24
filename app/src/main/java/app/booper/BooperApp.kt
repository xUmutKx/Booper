package app.booper

import android.app.Application
import app.booper.data.Prefs
import app.booper.data.Store
import app.booper.engine.Engine
import app.booper.engine.Notifier
import app.booper.service.SyncService

class BooperApp : Application(), coil.ImageLoaderFactory {
    // the same for windows asked for through the app itself (see SafeContext)
    override fun startIntentSender(intent: android.content.IntentSender?, fillInIntent: android.content.Intent?, flagsMask: Int, flagsValues: Int, extraFlags: Int, options: android.os.Bundle?) {
        app.booper.engine.quietly { super.startIntentSender(intent, fillInIntent, flagsMask, flagsValues, extraFlags, options) }
    }
    override fun startIntentSender(intent: android.content.IntentSender?, fillInIntent: android.content.Intent?, flagsMask: Int, flagsValues: Int, extraFlags: Int) {
        app.booper.engine.quietly { super.startIntentSender(intent, fillInIntent, flagsMask, flagsValues, extraFlags) }
    }

    /** Animated stickers and GIFs play wherever a picture is shown. */
    override fun newImageLoader(): coil.ImageLoader = coil.ImageLoader.Builder(this).components {
        add(coil.decode.SvgDecoder.Factory())
        if (android.os.Build.VERSION.SDK_INT >= 28) add(coil.decode.ImageDecoderDecoder.Factory()) else add(coil.decode.GifDecoder.Factory())
    }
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
        Engine.startAll()
        app.booper.service.MailJob.plan(this)
        // keep-media policy: delete cached media older than N days
        Prefs.v.keepMediaDays.takeIf { it > 0 }?.let { d ->
            Thread { val cut = System.currentTimeMillis() - d * 86_400_000L; Engine.mediaDir().listFiles()?.filter { it.lastModified() < cut }?.forEach { it.delete() } }.start()
        }
        app.booper.engine.AiQueue.rearm()
        app.booper.engine.GitWatch.start()
        app.booper.engine.Expire.rearm()
        SyncService.start(this)
        app.booper.service.ChatWidget.watch(this)
        app.booper.engine.Updater.check()
    }
}
