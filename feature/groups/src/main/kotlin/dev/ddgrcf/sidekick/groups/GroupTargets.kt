package dev.ddgrcf.sidekick.groups

private val mention = Regex("""[@＠]([a-zA-Z0-9_-]*)""")
private val domain = Regex("""[a-zA-Z0-9-]+(?:\.[a-zA-Z0-9-]+)+""")

// 只解析用户输入。正文中普通名称、邮箱与其他成员的输出不会改变目标。
internal fun groupTargets(text: String, selected: Set<String>, members: List<String>, aliases: Map<String, String> = emptyMap()): List<String>? {
    val targets = selected.toMutableSet()
    var next = 0
    mention.findAll(text).forEach {
        val at = it.range.first
        // 中英文标点、中文正文、相邻点名都能直接接 @，跳过邮箱的本地部分。
        if (at != next && text[at] == '@' && domain.matchesAt(text, at + 1) &&
            text[at - 1].let { c -> c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c in "_%+-" }) {
            return@forEach
        }
        val alias = aliases.keys.filter { name ->
            name.isNotBlank() && text.startsWith(name, at + 1, ignoreCase = true) &&
                text.getOrNull(at + 1 + name.length)?.let { c -> c in 'a'..'z' || c in 'A'..'Z' || c.isDigit() || c in "_-" } != true
        }.maxByOrNull { name -> name.length }
        targets += aliases[alias] ?: it.groupValues[1].lowercase()
        next = if (alias == null) it.range.last + 1 else at + 1 + alias.length
    }
    return if (members.containsAll(targets)) members.filter { it in targets } else null
}
