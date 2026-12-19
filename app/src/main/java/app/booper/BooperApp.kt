package app.booper

import android.app.Application
import app.booper.data.Prefs
import app.booper.data.Store
import app.booper.engine.Engine
import app.booper.engine.Notifier
import app.booper.service.SyncService

class BooperApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        Store.init(this)
        Notifier.init(this)
        Engine.init(this)
        app.booper.engine.Native.init(this)
        Engine.startAll()
        SyncService.start(this)
    }
}
