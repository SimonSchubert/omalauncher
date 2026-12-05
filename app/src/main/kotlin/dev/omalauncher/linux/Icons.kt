package dev.omalauncher.linux

import android.content.Context
import dev.omalauncher.upgrade.Managed
import dev.omalauncher.upgrade.Policy
import java.io.File

/** Prefixed so a package's own icon of the same name, which the drawer would find first, can't shadow it. */
fun bundledIcon(name: String) = "omalauncher-$name"

fun bundledIcons(
    context: Context,
    home: File,
): List<Managed> {
    val dir = File(home, ".local/share/icons/hicolor/256x256/apps")
    return context.assets.list("icons").orEmpty().filter { it.endsWith(".png") }.map { asset ->
        Managed.asset(context, "icons/$asset", File(dir, "${bundledIcon(asset.removeSuffix(".png"))}.png"), Policy.Owned)
    }
}
