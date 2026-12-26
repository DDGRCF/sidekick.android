package dev.ddgrcf.sidekick.core.store

import androidx.room3.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DatabaseTest {
    @Test
    fun replayedCompactionProgressCannotUndoAnOutcome() = runTest {
        val dao = db.messageDao()
        for (outcome in listOf("compact_completed", "compact_failed")) {
            fun event(kind: String) = MessageEntity(
                "b", outcome, 1, "ROLE_SYSTEM", """[{"kind":"$kind"}]""",
                messageId = "compact-1", createdMs = 7L, model = null,
            )
            val start = event("compact_started")
            val done = event(outcome)
            assertEquals(1, dao.saveChanged("b", outcome, listOf(start)))
            assertEquals(1, dao.saveChanged("b", outcome, listOf(done, start)))
            assertEquals(0, dao.saveChanged("b", outcome, listOf(start)))
            for (reset in listOf(true, false)) {
                dao.mergeHistoryPage("b", outcome, 1, listOf(start), reset, null)
                assertEquals(done, dao.latestMessages("b", outcome, 1).single())
            }
            assertEquals(1, dao.saveChanged("b", outcome, listOf(start.copy(messageId = "compact-2"))))
        }
    }

    @Test
    fun transcriptWindowKeepsWholeTurnsAndRestoresOldAnchors() = runTest {
        val dao = db.messageDao()
        val rows = (1L..1000L).map { i ->
            MessageEntity("b", "c", i, if (i % 12 == 1L) "ROLE_USER" else "ROLE_ASSISTANT", "[]", createdMs = i, model = null)
        }
        dao.upsertAll(rows)
        val sizes = dao.recentSizes("b", "c", 900L)
        assertEquals(201, sizes.size)
        assertEquals(MessageSize(900L, 2L), sizes.first())
        assertEquals(MessageSize(700L, 2L), sizes.last())
        val start = dao.windowStart("b", "c", Long.MAX_VALUE, 99)
        assertEquals(901L, start)
        assertEquals(rows.takeLast(100), dao.observeWindow("b", "c", start).first())
        assertEquals(793L, dao.windowStart("b", "c", start - 1, 99))
        assertEquals(0L, dao.windowStart("b", "c", 75, 99))
        assertEquals(rows, dao.observeWindow("b", "c", 1001).first())
    }

    private lateinit var db: SidekickDatabase

    @Before
    fun setup() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            SidekickDatabase::class.java,
        ).allowMainThreadQueries().build()
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun upgradeGoDatabaseKeepsCachedMessages() = runTest {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val name = "sidekick.db"
        context.deleteDatabase(name)
        try {
            // The other tables are unchanged between versions 4 and 5.
            val original = SidekickDatabase.create(context)
            try {
                original.messageDao().maxSeq("b", "c")
            } finally {
                original.close()
            }
            context.openOrCreateDatabase(name, 0, null).use { sqlite ->
                sqlite.execSQL("ALTER TABLE history DROP COLUMN parentId")
                sqlite.execSQL("ALTER TABLE history DROP COLUMN relation")
                sqlite.execSQL("ALTER TABLE history DROP COLUMN resumable")
                sqlite.execSQL("CREATE TABLE session_ai_meta (sessionKey TEXT)")
                sqlite.execSQL("ALTER TABLE sessions DROP COLUMN lastReplyPreview")
                sqlite.execSQL("DROP TABLE IF EXISTS cache_entries")
                sqlite.execSQL("DROP TABLE messages")
                sqlite.execSQL(
                    """CREATE TABLE messages (
                        bridgeId TEXT NOT NULL, convId TEXT NOT NULL, seq INTEGER NOT NULL,
                        role TEXT NOT NULL, partsJson TEXT NOT NULL, createdMs INTEGER NOT NULL,
                        model TEXT, sid TEXT NOT NULL, PRIMARY KEY(bridgeId, convId, seq))"""
                )
                sqlite.execSQL("CREATE INDEX index_messages_bridgeId_sid ON messages(bridgeId, sid)")
                sqlite.execSQL("INSERT INTO messages VALUES ('b','c',42,'USER','[]',10,NULL,'s')")
                sqlite.version = 4
            }
            val upgraded = SidekickDatabase.create(context)
            try {
                val row = upgraded.messageDao().latestMessagesBySid("b", "s", 1).single()
                assertEquals(42L, row.seq)
                assertEquals("", row.messageId)
                assertEquals("c", row.convId)
            } finally {
                upgraded.close()
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test
    fun historyRefreshAppliesOnlyCurrentBridgeSnapshot() = runTest {
        val dao = db.historyDao()
        val one = HistoryEntity("b", "1", "pi", "/", "first", null, 1L, null)
        val other = one.copy(bridgeId = "other")
        dao.upsertAll(listOf(one, other, one.copy(convId = "2")))
        val changed = one.copy(title = "updated", parentId = "p", relation = "fork", resumable = true)
        dao.replaceByBridge("b", listOf(changed))
        assertEquals(listOf(changed), dao.listByBridge("b"))
        assertEquals(changed, dao.observeEntry("b", "pi", "1").first())
        assertEquals(null, dao.observeEntry("b", "codex", "1").first())
        dao.replaceByBridge("b", emptyList())
        assertEquals(emptyList<HistoryEntity>(), dao.listByBridge("b"))
        assertEquals(listOf(other), dao.listByBridge("other"))
    }

    @Test
    fun messagesResetClearsConversationAtomically() = runTest {
        val dao = db.messageDao()
        dao.upsertAll(
            listOf(
                MessageEntity("b1", "c1", 1, "USER", "[]", createdMs = 100L, model = null, sid = "s1"),
                MessageEntity("b1", "c1", 2, "ASSISTANT", "[]", createdMs = 200L, model = "gpt-5", sid = "s1"),
                MessageEntity("b1", "c2", 1, "USER", "[]", createdMs = 300L, model = null, sid = "s2"),
            ),
        )
        assertEquals(2L, dao.maxSeq("b1", "c1"))
        dao.resetMessages("b1", "c1")
        assertEquals(0, dao.observeMessages("b1", "c1").first().size)
        assertEquals(1, dao.observeMessages("b1", "c2").first().size)
    }

    @Test
    fun messagesAreReadableBySessionBeforeTheConversationIdIsKnown() = runTest {
        val dao = db.messageDao()
        // A resumed session is attached with a sid and no conversation id; the screen must still
        // be able to paint the transcript instead of waiting for the bridge to name the
        // conversation.
        dao.upsertAll(
            listOf(
                MessageEntity("b1", "_pending_s1", 1, "USER", "[]", createdMs = 100L, model = null, sid = "s1"),
                MessageEntity("b1", "_pending_s1", 2, "ASSISTANT", "[]", createdMs = 200L, model = null, sid = "s1"),
                MessageEntity("b1", "other", 1, "USER", "[]", createdMs = 300L, model = null, sid = "s9"),
            ),
        )
        assertEquals(2, dao.observeMessagesBySid("b1", "s1").first().size)

        val tail = dao.latestMessagesBySid("b1", "s1", 1)
        assertEquals(listOf(2L), tail.map { it.seq })
        assertEquals(0, dao.saveChanged("b1", "_pending_s1", tail))
        val revised = tail.single().copy(partsJson = "updated")
        assertEquals(1, dao.saveChanged("b1", "_pending_s1", tail + revised))
        assertEquals(revised, dao.latestMessagesBySid("b1", "s1", 1).single())

        // Once the real id arrives the cached rows move with it, so nothing is fetched twice.
        dao.rebindConversation("b1", "s1", "_pending_s1", "conv-real")
        assertEquals(2, dao.observeMessages("b1", "conv-real").first().size)
        assertEquals(0, dao.observeMessages("b1", "_pending_s1").first().size)
        assertEquals(1L, dao.minSeq("b1", "conv-real"))

        // Overlapping seq values in destination conversation must upsert safely rather than crash.
        dao.upsertAll(listOf(MessageEntity("b1", "_pending_s1", 2, "ASSISTANT", """[{"type":"text","text":"new"}]""", createdMs = 250L, model = null, sid = "s1")))
        dao.rebindConversation("b1", "s1", "_pending_s1", "conv-real")
        val merged = dao.observeMessages("b1", "conv-real").first()
        assertEquals(2, merged.size)
        assertEquals(0, dao.observeMessages("b1", "_pending_s1").first().size)
    }

    @Test
    fun replaceByBridgeAndReplaceMessagesSkipNoOpsAndSwapAtomically() = runTest {
        val sessDao = db.sessionDao()
        val s1 = SessionEntity("b1", "s1", "codex", "/repo", "T1", "c1", true, 100L, 10L)
        sessDao.replaceByBridge("b1", listOf(s1))
        assertEquals(1, sessDao.listByBridge("b1").size)
        // Updating only updatedMs should be skipped by replaceByBridge diff check.
        sessDao.replaceByBridge("b1", listOf(s1.copy(updatedMs = 999L)))
        assertEquals(10L, sessDao.getOne("b1", "s1")?.updatedMs)

        // Removing stale sessions and adding a new one swaps atomically.
        val s2 = SessionEntity("b1", "s2", "claude", "/repo", "T2", "c2", true, 200L, 20L)
        sessDao.replaceByBridge("b1", listOf(s1.copy(updatedMs = 999L), s2))
        assertEquals(10L, sessDao.getOne("b1", "s1")?.updatedMs)
        sessDao.replaceByBridge("b1", listOf(s2))
        val afterSess = sessDao.listByBridge("b1")
        assertEquals(listOf("s2"), afterSess.map { it.sid })

        val msgDao = db.messageDao()
        msgDao.upsertAll(
            listOf(
                MessageEntity("b1", "c1", 1L, "USER", "[]", createdMs = 100L, model = null, sid = "s1"),
                MessageEntity("b1", "c1", 2L, "ASSISTANT", "[]", createdMs = 101L, model = null, sid = "s1"),
            ),
        )
        msgDao.replaceMessages(
            "b1",
            "c1",
            listOf(MessageEntity("b1", "c1", 10L, "ASSISTANT", "[]", createdMs = 200L, model = null, sid = "s1")),
        )
        assertEquals(listOf(10L), msgDao.observeMessages("b1", "c1").first().map { it.seq })

    }

    @Test
    fun historyCannotOverwriteLiveTailAndGapsIgnoreOlderPages() = runTest {
        val dao = db.messageDao()
        fun row(seq: Long, text: String = "live") = MessageEntity("b", "c", seq, "USER", text, createdMs = 1, model = null)
        dao.upsertAll(listOf(row(70), row(72), row(73)))
        assertEquals(70L, dao.firstTailGap("b", "c", 73))
        assertEquals(false, dao.mergeHistoryPage("b", "c", 70, listOf(row(71), row(72, "stale")), false, 71))
        assertEquals(null, dao.firstTailGap("b", "c", 73))
        val rows = dao.observeMessages("b", "c").first()
        assertEquals(listOf(70L, 71L, 72L, 73L), rows.map { it.seq })
        assertEquals("live", rows.first { it.seq == 72L }.partsJson)
        assertEquals(false, dao.mergeHistoryPage("b", "c", 72, listOf(row(1)), true, null))
        assertEquals(73L, dao.maxSeq("b", "c"))
        dao.upsertAll(listOf(row(73, "completed")))
        assertEquals(false, dao.mergeHistoryPage("b", "c", 73, listOf(row(73, "running")), false, null, row(73)))
        assertEquals("completed", dao.latestMessages("b", "c", 1).single().partsJson)
        assertEquals(true, dao.mergeHistoryPage("b", "c", 73, listOf(row(1)), true, null))
        assertEquals(listOf(1L), dao.observeMessages("b", "c").first().map { it.seq })
    }

    @Test
    fun reopeningWithStaleTailKeepsCommittedAnswer() = runTest {
        val dao = db.messageDao()
        fun row(seq: Long) = MessageEntity("b", "c", seq, "ROLE_ASSISTANT", "text-$seq", messageId = "m-$seq", createdMs = seq, model = null)
        dao.upsertAll(listOf(row(1), row(2), row(3)))
        assertEquals(false, dao.mergeHistoryPage("b", "c", 3, emptyList(), true, null, row(3)))
        assertEquals(false, dao.mergeHistoryPage("b", "c", 3, listOf(row(1), row(2)), true, null, row(3)))
        assertEquals(false, dao.mergeHistoryPage("b", "c", 3, listOf(row(2)), false, 2, row(3)))
        assertEquals(row(3), dao.latestMessages("b", "c", 1).single())
        assertEquals(true, dao.mergeHistoryPage("b", "c", 3, listOf(row(2), row(3), row(4)), true, null, row(3)))
        assertEquals(listOf(1L, 2L, 3L, 4L), dao.observeMessages("b", "c").first().map { it.seq })
        val rewritten = row(1).copy(messageId = "rewritten", partsJson = "new")
        assertEquals(true, dao.mergeHistoryPage("b", "c", 4, listOf(rewritten), true, null, row(4)))
        assertEquals(listOf(rewritten), dao.observeMessages("b", "c").first())
    }

    @Test
    fun latePendingMigrationMustNotReplaceCommittedAnswer() = runTest {
        val dao = db.messageDao()
        val answer = MessageEntity("b", "real", 2, "ROLE_ASSISTANT", "complete", messageId = "a", createdMs = 5, model = null, sid = "s")
        val pending = answer.copy(convId = "_pending_s", partsJson = "partial")
        dao.upsertAll(listOf(answer, pending, pending.copy(seq = 1, messageId = "first")))
        dao.rebindConversation("b", "s", "_pending_s", "real")
        assertEquals(answer, dao.latestMessages("b", "real", 1).single())
        assertEquals(1L, dao.minSeq("b", "real"))
        assertEquals(null, dao.minSeq("b", "_pending_s"))
    }

    @Test
    fun cacheEntriesRoundTripAndPrune() = runTest {
        val cache = db.cacheDao()
        cache.upsertAll(
            listOf(
                CacheEntryEntity("b", "quota", "codex", byteArrayOf(1, 2, 3), 100L),
                CacheEntryEntity("b", "session_config", "s1", byteArrayOf(4), 10L),
                CacheEntryEntity("b", "session_config", "s2", byteArrayOf(5), 20L),
                CacheEntryEntity("b", "session_config", "s3", byteArrayOf(6), 30L),
            ),
        )
        assertEquals(listOf<Byte>(1, 2, 3), cache.get("b", "quota", "codex")?.payload?.toList())
        cache.pruneKind("b", "session_config", keep = 2)
        assertEquals(listOf("s3", "s2"), cache.listByKind("b", "session_config").map { it.scopeKey })
        cache.deleteByBridge("b")
        assertEquals(emptyList<CacheEntryEntity>(), cache.listByKind("b", "quota"))
    }

    @Test
    fun replaceByBridgePreservesNonEmptyTitlesAndPreviews() = runTest {
        val sessions = db.sessionDao()
        sessions.upsertAll(
            listOf(
                SessionEntity("b", "s1", "pi", "/p", "Real Title", "c1", true, 100L, 100L, lastReplyPreview = "Last reply"),
            ),
        )
        sessions.replaceByBridge(
            "b",
            listOf(SessionEntity("b", "s1", "pi", "/p", null, "c1", true, 200L, 200L, lastReplyPreview = "")),
        )
        val kept = sessions.getOne("b", "s1")!!
        assertEquals("Real Title", kept.title)
        assertEquals("Last reply", kept.lastReplyPreview)
        sessions.replaceByBridge("b", listOf(kept.copy(sid = "s2", title = "pi · p")))
        assertEquals("Real Title", sessions.getOne("b", "s2")?.title)
        sessions.replaceByBridge("b", listOf(kept.copy(sid = "s2", title = "New name")))
        assertEquals("New name", sessions.getOne("b", "s2")?.title)
        sessions.replaceByBridge("b", listOf(kept.copy(sid = "s2", convId = "different", title = null)))
        assertEquals(null, sessions.getOne("b", "s2")?.title)

        val history = db.historyDao()
        history.upsertAll(listOf(HistoryEntity("b", "c1", "pi", "/p", "History Title", "History preview", 10L, null)))
        history.replaceByBridge("b", listOf(HistoryEntity("b", "c1", "pi", "/p", null, null, 20L, null)))
        val hKept = history.listByBridge("b").single()
        assertEquals("History Title", hKept.title)
        assertEquals("History preview", hKept.preview)
    }
}
