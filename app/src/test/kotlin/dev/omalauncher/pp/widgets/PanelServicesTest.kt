package dev.omalauncher.pp.widgets

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import dev.omalauncher.pp.widgets.lang.Num
import dev.omalauncher.pp.widgets.lang.Obj
import dev.omalauncher.pp.widgets.lang.Str
import dev.omalauncher.pp.widgets.lang.Value
import dev.omalauncher.pp.widgets.lang.bool
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import java.lang.reflect.Proxy

class PanelServicesTest {
    private val asked = ArrayList<String>()

    private val nothing =
        Proxy.newProxyInstance(IconServices::class.java.classLoader, arrayOf(IconServices::class.java)) { _, method, args ->
            asked += "${method.name} ${args.orEmpty().joinToString(" ")}"
            null
        } as IconServices

    private val drawer = source(mono = true, "labels" to bool(true), "iconSize" to Num(1.25))
    private val battery = Obj(mapOf("level" to Num(80.0)))
    private val drawerUpdates = MutableStateFlow<Value>(drawer)
    private val batteryUpdates = MutableStateFlow<Value>(battery)

    private val base =
        object : IconServices by nothing {
            override suspend fun android(name: String): Value = if (name == "battery") battery else drawer

            override fun androidUpdates(name: String): Flow<Value>? =
                when (name) {
                    "drawer", "strip" -> drawerUpdates
                    "battery" -> batteryUpdates
                    else -> null
                }
        }

    private var mono by mutableStateOf(false)

    private val panel = PanelServices(base) { mono }

    private fun source(
        mono: Boolean,
        vararg more: Pair<String, Value>,
    ): Value = Obj(mapOf("apps" to Str("a"), "monochrome" to bool(mono)) + more)

    private fun drawerWith(mono: Boolean) = source(mono, "labels" to bool(true), "iconSize" to Num(1.25))

    @Test fun replacesOnlyMonochrome() = runBlocking {
        assertEquals(drawerWith(mono = false), panel.android("drawer"))
        assertEquals(drawerWith(mono = false), panel.android("strip"))
    }

    @Test fun emitsAgainWhenTheSettingChanges() = runBlocking {
        for (name in listOf("drawer", "strip")) {
            mono = false
            Snapshot.sendApplyNotifications()
            val seen = Channel<Value>(Channel.UNLIMITED)
            val job = launch { panel.androidUpdates(name)!!.collect { seen.send(it) } }
            withTimeout(5_000) {
                assertEquals(drawerWith(mono = false), seen.receive())
                mono = true
                Snapshot.sendApplyNotifications()
                assertEquals(drawerWith(mono = true), seen.receive())
            }
            job.cancel()
        }
    }

    @Test fun otherSourcesPassThrough() = runBlocking {
        assertSame(battery, panel.android("battery"))
        assertSame(batteryUpdates, panel.androidUpdates("battery"))
        assertNull(panel.androidUpdates("device"))
    }

    @Test fun picksIconsByItsOwnSetting() {
        panel.appIcon("org.pkg")
        panel.launcherIcon("l:foot")
        mono = true
        panel.appIcon("org.pkg")
        panel.launcherIcon("l:foot")
        panel.launcherMask("l:foot")
        assertEquals(listOf("appIcon org.pkg false", "launcherIcon l:foot false", "appIcon org.pkg true", "launcherIcon l:foot true", "launcherMask l:foot"), asked)
    }
}
