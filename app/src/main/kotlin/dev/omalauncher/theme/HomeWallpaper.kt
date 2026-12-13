package dev.omalauncher.theme

internal object HomeWallpaper {
    enum class Kind { Static, OwnLive, OtherLive }

    enum class Hint { OtherCovered, OtherShown, StaticStays }

    data class Decision(
        val drawTheme: Boolean,
        val forwardOffsets: Boolean,
        val frost: Boolean,
        val hint: Hint?,
    )

    fun kind(
        wallpaperPackage: String?,
        ownPackage: String,
    ): Kind =
        when (wallpaperPackage) {
            null -> Kind.Static
            ownPackage -> Kind.OwnLive
            else -> Kind.OtherLive
        }

    fun decide(
        kind: Kind,
        followSystem: Boolean,
    ): Decision {
        val showSystem = kind == Kind.OwnLive || kind == Kind.OtherLive && followSystem
        return Decision(
            drawTheme = !showSystem,
            forwardOffsets = showSystem,
            frost = !(kind == Kind.OtherLive && followSystem),
            hint =
                when {
                    kind == Kind.OtherLive && followSystem -> Hint.OtherShown
                    kind == Kind.OtherLive -> Hint.OtherCovered
                    kind == Kind.Static && followSystem -> Hint.StaticStays
                    else -> null
                },
        )
    }
}
