package dev.ddgrcf.sidekick.core.llm

import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancel
import org.junit.Assert.*
import org.junit.Test

class ModelImportTest {
    @Test fun cancellationLeavesNoImportedFile() = runBlocking {
        val dir = Files.createTempDirectory("model-cancel").toFile()
        try {
            val job = launch {
                importModelFile(dir, LocalModelCatalog.specs.first(), "LITERTLMtest".byteInputStream(), 12L) { bytes, _ ->
                    if (bytes > 0) cancel()
                }
            }
            job.join()
            assertTrue(job.isCancelled)
            assertTrue(dir.listFiles()!!.isEmpty())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun importedModelReplacesOnlyAfterCompleteCopy() = runBlocking {
        val dir = Files.createTempDirectory("model-import").toFile()
        try {
            val spec = LocalModelCatalog.specs.first()
            val target = File(dir, spec.filename).apply { writeText("old") }
            val partial = File(dir, "${spec.filename}.part").apply { writeText("partial") }
            for (invalid in listOf("invalid file", "LITERTLM", "LITERTLMshort")) {
                val result = runCatching {
                    importModelFile(dir, spec, invalid.byteInputStream(), 20L) { _, _ -> }
                }
                assertTrue(result.isFailure)
                assertEquals("old", target.readText())
                assertEquals("partial", partial.readText())
                assertEquals(2, dir.listFiles()!!.size)
            }
            val data = "LITERTLMtest".toByteArray()
            val reports = mutableListOf<Pair<Long, Long>>()
            val model = importModelFile(dir, spec, data.inputStream(), 0L) { bytes, size -> reports.add(bytes to size) }
            assertEquals(data.size.toLong() to 0L, reports.last())
            assertArrayEquals(data, model.file.readBytes())
            assertFalse(partial.exists())
        } finally {
            dir.deleteRecursively()
        }
    }
}
