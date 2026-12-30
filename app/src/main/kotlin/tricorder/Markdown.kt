package tricorder

/** The part of Markdown that notes and rule texts use. Anything unknown stays as it was written. */
sealed interface Block {
    data class Head(val level: Int, val text: String) : Block
    data class Para(val text: String) : Block
    data class Item(val depth: Int, val mark: String, val text: String, val done: Boolean? = null) : Block
    data class Quote(val text: String) : Block
    data class Code(val text: String) : Block
    data class Table(val rows: List<List<String>>) : Block
    data object Rule : Block
}
data class Span(val text: String, val bold: Boolean = false, val italic: Boolean = false, val code: Boolean = false, val link: String? = null)

private val HEAD = Regex("""^(#{1,6})\s+(.*?)\s*#*$""")
private val ITEM = Regex("""^(\s*)([-*+]|\d{1,4}[.)])\s+(\[[ xX]]\s+)?(.*)$""")
private val RULE = Regex("""^\s*([-*_])(\s*\1){2,}\s*$""")
private val DIVIDER = Regex("""^\s*\|?\s*:?-+:?\s*(\|\s*:?-+:?\s*)*\|?\s*$""")

fun markdown(source: String): List<Block> {
    val lines = source.replace("\r\n", "\n").replace('\r', '\n').split('\n'); val out = mutableListOf<Block>(); val para = StringBuilder()
    fun flush() { if (para.isNotBlank()) out += Block.Para(para.toString().trim()); para.clear() }
    var i = 0
    // Properties at the top of Obsidian notes.
    if (lines.first().trim() == "---") { val end = (1 until minOf(lines.size, 80)).firstOrNull { lines[it].trim() == "---" }; if (end != null) i = end + 1 }
    while (i < lines.size) {
        val line = lines[i]; val head = HEAD.find(line); val item = ITEM.find(line)
        when {
            line.trimStart().startsWith("```") -> { flush(); val code = mutableListOf<String>(); i++; while (i < lines.size && !lines[i].trimStart().startsWith("```")) code += lines[i++]; out += Block.Code(code.joinToString("\n")) }
            line.isBlank() -> flush()
            head != null -> { flush(); out += Block.Head(head.groupValues[1].length, head.groupValues[2]) }
            RULE.matches(line) -> { flush(); out += Block.Rule }
            item != null -> { flush(); val (gap, mark, box, text) = item.destructured; out += Block.Item(gap.replace("\t", "    ").length / 2, if (mark[0].isDigit()) mark else "•", text, if (box.isEmpty()) null else box[1] != ' ') }
            line.trimStart().startsWith(">") -> { flush(); val q = mutableListOf<String>(); while (i < lines.size && lines[i].trimStart().startsWith(">")) q += lines[i++].trimStart().drop(1).trim(); i--; out += Block.Quote(q.joinToString("\n")) }
            line.contains('|') && i + 1 < lines.size && lines[i + 1].contains('-') && DIVIDER.matches(lines[i + 1]) -> {
                flush(); val rows = mutableListOf(cells(line)); i += 2
                while (i < lines.size && lines[i].contains('|') && lines[i].isNotBlank()) rows += cells(lines[i++])
                i--; out += Block.Table(rows)
            }
            else -> { if (para.isNotEmpty()) para.append(if (line.startsWith("  ") || para.endsWith("  ")) "\n" else " "); para.append(line) }
        }
        i++
    }
    flush(); return out
}
private fun cells(line: String) = line.trim().removePrefix("|").removeSuffix("|").split(Regex("""(?<!\\)\|""")).map { it.trim().replace("\\|", "|") }

private val INLINE = Regex("""\\([\\`*_\[\]#|])|`([^`]+)`|!?\[\[([^\]|]+)(?:\|([^\]]+))?]]|!?\[([^\]]*)]\(\s*<?([^)\s>]+)>?[^)]*\)|\*\*(.+?)\*\*|__(.+?)__|\*([^*\s][^*]*?)\*|(?<![\p{L}\p{N}])_([^_\s][^_]*?)_(?![\p{L}\p{N}])|~~(.+?)~~|(https?://[^\s<>)]+)""")

fun spans(text: String, base: Span = Span("")): List<Span> {
    val out = mutableListOf<Span>(); var at = 0
    for (m in INLINE.findAll(text)) {
        if (m.range.first > at) out += base.copy(text = text.substring(at, m.range.first))
        val g = m.groupValues; at = m.range.last + 1
        when {
            g[1].isNotEmpty() -> out += base.copy(text = g[1])
            g[2].isNotEmpty() -> out += base.copy(text = g[2], code = true)
            g[3].isNotEmpty() -> out += base.copy(text = g[4].ifEmpty { g[3] }, link = "note:" + g[3])
            g[6].isNotEmpty() -> out += base.copy(text = g[5].ifEmpty { g[6] }, link = g[6])
            g[7].isNotEmpty() || g[8].isNotEmpty() -> out += spans(g[7] + g[8], base.copy(bold = true))
            g[9].isNotEmpty() || g[10].isNotEmpty() -> out += spans(g[9] + g[10], base.copy(italic = true))
            g[11].isNotEmpty() -> out += base.copy(text = g[11])
            else -> out += base.copy(text = g[12], link = g[12])
        }
    }
    if (at < text.length) out += base.copy(text = text.substring(at))
    return out
}
