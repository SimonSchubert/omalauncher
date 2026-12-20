package dev.omalauncher.pp.linux

class OpenableApp(
    val id: String,
    val name: String,
    val linux: LinuxApp? = null,
)

internal fun appsCalled(
    target: String,
    apps: Collection<OpenableApp>,
): List<OpenableApp> {
    val (linux, android) = apps.partition { it.linux != null }
    val exact = listOf<(OpenableApp) -> Boolean>({ it.id.equals(target, true) }, { it.name.equals(target, true) })
    val partly = listOf<(OpenableApp) -> Boolean>({ it.name.contains(target, true) })
    for (matches in listOf(exact, partly)) {
        for (kind in listOf(android, linux)) {
            for (match in matches) kind.filter(match).distinctBy { it.id }.takeIf { it.isNotEmpty() }?.let { return it }
        }
    }
    return emptyList()
}
