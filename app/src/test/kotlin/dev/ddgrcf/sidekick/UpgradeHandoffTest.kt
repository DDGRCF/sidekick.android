package dev.ddgrcf.sidekick.nav

import androidx.room3.Room
import androidx.test.core.app.ApplicationProvider
import dev.ddgrcf.sidekick.core.store.HistoryEntity
import dev.ddgrcf.sidekick.core.store.SessionEntity
import dev.ddgrcf.sidekick.core.store.SidekickDatabase
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class UpgradeHandoffTest {
    private val digest = MessageDigest.getInstance("SHA-256").digest("b/target".toByteArray()).toHexString()

    @Test fun onlyAnExactPairedThreadCanResume() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(), SidekickDatabase::class.java,
        ).allowMainThreadQueries().build()
        try {
            val row = SessionEntity("b", "old", "codex", "/demo", "title", "target", true, 10, 10)
            db.sessionDao().upsertAll(listOf(row, row.copy(sid = "newer", convId = "other", lastActivityMs = 20)))
            assertNull(findHandoff(db, setOf("other"), digest))
            assertNull(findHandoff(db, setOf("b"), ""))
            val route = requireNotNull(findHandoff(db, setOf("b"), digest))
            assertEquals("_resume_target", route.sid)
            assertTrue(route.pendingResume)
            assertEquals("/demo", route.resumeCwd)
            db.sessionDao().deleteByBridge("b")
            val history = HistoryEntity("b", "target", "pi", "/demo", null, null, 10, null)
            db.historyDao().upsertAll(listOf(history))
            assertNull(findHandoff(db, setOf("b"), digest))
            db.historyDao().upsertAll(listOf(history.copy(tool = "codex")))
            assertEquals("target", findHandoff(db, setOf("b"), digest)?.convId)
        } finally {
            db.close()
        }
    }
}
