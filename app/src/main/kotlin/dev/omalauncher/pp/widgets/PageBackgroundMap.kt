package dev.omalauncher.pp.widgets

import java.io.File

fun renumbered(
    backgrounds: Map<Int, String>,
    oldToNew: Map<Int, Int>,
): Map<Int, String> {
    val out = LinkedHashMap<Int, String>()
    for ((page, name) in backgrounds) oldToNew[page]?.let { out[it] = name }
    return out
}

fun seededFor(
    screen: Screen,
    main: Map<Int, String>,
): Map<Int, String> {
    val out = LinkedHashMap<Int, String>()
    for (page in main.keys.sorted()) out.getOrPut(screen.fromMain(page)) { main.getValue(page) }
    return out
}

fun pruned(
    backgrounds: Map<Int, String>,
    pages: Collection<Int>,
): Map<Int, String> = backgrounds.filterKeys { it in pages }

fun withoutImage(
    backgrounds: Map<Int, String>,
    name: String,
): Map<Int, String> = backgrounds.filterValues { it != name }

fun pageImage(
    name: String?,
    named: (String) -> File?,
): File? = name?.let(named)

fun writtenBackgrounds(
    pages: List<PageEntry>,
    writtenFrom: List<Int>,
): Map<Int, String> {
    if (writtenFrom.size != pages.size) return HomeFile.backgrounds(pages)
    val out = LinkedHashMap<Int, String>()
    pages.forEachIndexed { i, entry -> entry.background?.let { out.getOrPut(writtenFrom[i]) { it } } }
    return out
}
