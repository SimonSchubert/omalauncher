package dev.omalauncher.pp

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.StrictMode
import dev.omalauncher.pp.backup.Backup
import dev.omalauncher.pp.system.AppLanguage
import dev.omalauncher.pp.widgets.lang.MeshKernels
import dev.omalauncher.pp.widgets.render.NativeMeshKernel

class App : Application() {
    val runtime by lazy { Runtime(this) }

    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.DEBUG) {
            StrictMode.setThreadPolicy(StrictMode.ThreadPolicy.Builder().detectDiskReads().detectDiskWrites().detectCustomSlowCalls().penaltyLog().build())
        }
        MeshKernels.kernel = NativeMeshKernel
    }

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        Backup.applyPending(base)
        AppLanguage.load(this, base)
    }

    override fun getResources(): Resources = AppLanguage.resources(baseContext, super.getResources())

    override fun onConfigurationChanged(newConfig: Configuration) {
        // Android has set the default Locale back to the phone's.
        AppLanguage.applyDefault()
        super.onConfigurationChanged(newConfig)
    }
}
