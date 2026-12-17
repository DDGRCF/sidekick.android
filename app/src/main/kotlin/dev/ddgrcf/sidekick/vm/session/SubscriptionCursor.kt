package dev.ddgrcf.sidekick.vm.session

import dev.ddgrcf.sidekick.vm.hasSessionEventGap

/** 每次订阅各自维护事件序号与草稿版本。拒绝旧帧时不能修改当前游标。 */
internal class SubscriptionCursor {
    enum class Event { ACCEPT, GAP, STALE }

    var sequence = 0L
        private set
    var revision = 0L
        private set
    var turn = ""
        private set

    fun event(incoming: Long): Event {
        if (incoming <= sequence) return Event.STALE
        val gap = hasSessionEventGap(sequence, incoming)
        sequence = incoming
        return if (gap) Event.GAP else Event.ACCEPT
    }

    fun draft(id: String, version: Long, latestUserSeq: Long): Boolean {
        if (id.isBlank() || version <= 0 || (turn == id && version <= revision)) return false
        val seq = id.toLongOrNull()
        if (seq != null && seq > 0 && seq < maxOf(latestUserSeq, turn.toLongOrNull() ?: 0L)) return false
        turn = id
        revision = version
        return true
    }

    fun resetDraft() {
        turn = ""
        revision = 0L
    }

    fun reset() {
        sequence = 0L
        resetDraft()
    }
}
