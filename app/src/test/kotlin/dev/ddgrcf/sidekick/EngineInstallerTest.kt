package dev.ddgrcf.sidekick.ui

import java.io.ByteArrayOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineInstallerTest {
    @Test fun exactPackRequiredBeforeCommit() = runBlocking {
        val sha = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
        val output = ByteArrayOutputStream()
        copyEngine("abc".byteInputStream(), output, sha) {}
        assertArrayEquals("abc".toByteArray(), output.toByteArray())
        for (invalid in listOf("", "ab", "abd", "abcd")) {
            assertTrue(runCatching { copyEngine(invalid.byteInputStream(), output, sha) {} }.isFailure)
        }
    }
}
