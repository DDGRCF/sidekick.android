package dev.ddgrcf.sidekick.data

import dev.ddgrcf.sidekick.core.store.MessageDao
import dev.ddgrcf.sidekick.core.store.MessageSize
import dev.ddgrcf.sidekick.core.store.MessageEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

/** One observer owns one conversation. Keep a stable lower bound as new rows arrive. */
internal class TranscriptWindow(
    private val dao: MessageDao,
    val bridge: String,
    val conversation: String,
    private val bookmark: () -> Long?,
) {
    private val through = MutableStateFlow<Long?>(null)
    @Volatile private var start = 0L

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observe(): Flow<List<MessageEntity>> = through.flatMapLatest { request ->
        flow {
            val bound = request ?: bookmark() ?: Long.MAX_VALUE
            val first = if (bound == 0L) 0L else {
                val latest = if (request == null) Long.MAX_VALUE else bound
                val floor = pageFloor(dao.recentSizes(bridge, conversation, latest))
                if (bound < floor) floor else maxOf(floor, dao.windowStart(bridge, conversation, bound, 99))
            }
            start = first
            emitAll(dao.observeWindow(bridge, conversation, first))
        }
    }.flowOn(Dispatchers.IO)

    fun expandAll(): Boolean {
        if (through.value == 0L || start == 0L) return false
        through.value = 0L
        return start > 0L
    }

    suspend fun expandOlder(): Boolean {
        val before = start
        if (before <= 0L || through.value == 0L) return false
        val oldest = dao.minSeq(bridge, conversation) ?: return false
        if (through.value == 0L || start == 0L) return false
        if (oldest >= before) {
            expandAll()
            return false
        }
        through.value = before - 1
        return true
    }
}

// Keep at least the newest row, even when a single tool result exceeds the page budget.
internal fun pageFloor(rows: List<MessageSize>): Long {
    var remaining = 4L * 1024 * 1024
    for ((index, row) in rows.withIndex()) {
        if (index > 0 && (index >= 200 || row.bytes > remaining)) return rows[index - 1].seq
        remaining -= row.bytes
    }
    return 0L
}
