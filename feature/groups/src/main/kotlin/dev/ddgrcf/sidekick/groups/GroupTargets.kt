package dev.ddgrcf.sidekick.groups

// 只解析用户输入。正文中普通名称、邮箱与其他成员的输出不会改变目标。
internal fun groupTargets(text: String, selected: Set<String>, members: List<String>): List<String>? {
    val targets = selected.toMutableSet()
    Regex("""(?:^|[\s,，。、:：;；!?！？])[@＠]([a-zA-Z0-9_-]*)""").findAll(text).forEach {
        targets += it.groupValues[1].lowercase()
    }
    return if (members.containsAll(targets)) members.filter { it in targets } else null
}
