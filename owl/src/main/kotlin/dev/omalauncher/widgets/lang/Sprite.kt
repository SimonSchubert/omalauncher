package dev.omalauncher.widgets.lang

class Sprite private constructor(
    val runs: IntArray,
    val letters: CharArray,
) {
    val size get() = letters.size

    companion object {
        fun parse(rows: Value): Sprite {
            val lines =
                when (rows) {
                    is Lst -> rows.items.map { it.text() }
                    is Str -> rows.v.lines().map { it.trim() }.dropWhile { it.isEmpty() }.dropLastWhile { it.isEmpty() }
                    else -> emptyList()
                }
            val runs = ArrayList<Int>()
            val letters = StringBuilder()
            lines.forEachIndexed { j, line ->
                var i = 0
                while (i < line.length) {
                    val c = line[i]
                    var k = i + 1
                    while (k < line.length && line[k] == c) k++
                    if (c != '.' && c != ' ') {
                        runs += i
                        runs += j
                        runs += k - i
                        letters.append(c)
                    }
                    i = k
                }
            }
            return Sprite(runs.toIntArray(), letters.toString().toCharArray())
        }
    }
}
