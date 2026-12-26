package dev.omalauncher.pp.widgets

import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.ImageBitmap
import dev.omalauncher.pp.theme.LauncherStyle
import dev.omalauncher.pp.theme.monochromeDrawerIcons
import dev.omalauncher.pp.widgets.lang.Obj
import dev.omalauncher.pp.widgets.lang.Value
import dev.omalauncher.pp.widgets.lang.bool
import dev.omalauncher.pp.widgets.runtime.Services
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

interface IconServices : Services {
    fun appIcon(
        pkg: String,
        mono: Boolean,
    ): ImageBitmap?

    fun launcherIcon(
        key: String,
        mono: Boolean,
    ): ImageBitmap?
}

class PanelServices(
    private val base: IconServices,
    private val mono: () -> Boolean = { LauncherStyle.monochromeDrawerIcons },
) : Services by base {
    override fun appIcon(pkg: String) = base.appIcon(pkg, mono())

    override fun launcherIcon(key: String) = base.launcherIcon(key, mono())

    override suspend fun android(name: String): Value = base.android(name).let { if (name in ICON_SOURCES) withMonochrome(it, mono()) else it }

    override fun androidUpdates(name: String): Flow<Value>? {
        val updates = base.androidUpdates(name)
        return if (name in ICON_SOURCES) updates?.combine(snapshotFlow(mono), ::withMonochrome) else updates
    }

    private fun withMonochrome(
        value: Value,
        mono: Boolean,
    ): Value = if (value is Obj) Obj(value.fields + ("monochrome" to bool(mono))) else value

    private companion object {
        val ICON_SOURCES = setOf("drawer", "strip")
    }
}
