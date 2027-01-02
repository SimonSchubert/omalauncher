package dev.omalauncher.ui

class WaylandKeys(
    private val wm: WindowManager,
) : WindowKeys {
    override val focused get() = wm.focused != null

    override fun key(
        code: Int,
        pressed: Boolean,
    ) = wm.server.postInput { key(code, pressed) }

    override fun capsLock(on: Boolean) = wm.server.postInput { capsLock(on) }

    override fun typeCodePoint(cp: Int) = wm.server.postInput { typeCodePoint(cp) }

    override fun insertText(text: String) = wm.server.insertText(text)

    override fun composing(text: String) = wm.server.postInput { compose(text) }
}
