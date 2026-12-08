package dev.ddgrcf.sidekick.core.store

import androidx.datastore.core.DataStoreFactory
import androidx.datastore.tink.AeadSerializer
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.aead.AeadConfig
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SecretStoreTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun tinkAeadSerializerEncryptsOnDiskAndRoundTripsSecrets() = runTest {
        AeadConfig.register()
        val handle = KeysetHandle.generateNew(KeyTemplates.get("AES256_GCM"))
        val aead = handle.getPrimitive(Aead::class.java)
        val file = File(tempFolder.root, "secrets.pb")
        val ds = DataStoreFactory.create(
            serializer = AeadSerializer(aead, SecretPrefsSerializer),
            scope = backgroundScope,
            produceFile = { file },
        )
        val store = SecretStore(ds)
        assertEquals("system", store.current().themeMode)

        store.updateRelayUrl("https://relay.example.com/")
        store.updateTokens("acc-secret-123", 999999L, "ref-secret-456", "u1", "d1")
        store.updateThemeMode("light")
        store.updateLastBridgeId("bridge-1")
        val kp = store.ensureNoiseKeyPair()
        store.pinPeer("bridge-1", kp.publicKey)
        store.pinPeer("bridge-2", kp.publicKey)

        val prefs = store.prefs.first()
        assertEquals("https://relay.example.com", prefs.relayUrl)
        assertEquals("ref-secret-456", prefs.refreshToken)
        assertEquals("light", prefs.themeMode)
        assertNotNull(store.getPeerPin("bridge-1"))
        assertNotNull(store.getPeerPin("bridge-2"))

        store.removePeerPin("bridge-1")
        val afterRemove = store.current()
        assertEquals(null, afterRemove.peerPins["bridge-1"])
        assertNotNull(afterRemove.peerPins["bridge-2"])
        assertEquals("", afterRemove.lastBridgeId)

        val rawBytes = file.readBytes().toString(Charsets.ISO_8859_1)
        assertFalse("plaintext token must not appear on disk", rawBytes.contains("ref-secret-456"))

        store.updateNotificationPrefs(
            notifyTurnCompleted = false,
            notifyTurnSilent = true,
            notifyMinTurnSeconds = 30,
        )
        store.updateLocalLlmPrefs(
            enabled = true,
            modelId = "lfm3-1.7b",
            backend = "cpu",
            idleUnloadSec = 300,
            autoTitle = false,
            pauseLowBattery = false,
            customUrlModelId = "lfm3-1.7b",
            customUrlValue = "https://mirror.example.com/lfm3.litertlm",
            maxTokens = 8192,
        )
        store.cacheBridgeNames(mapOf("bridge-2" to "fedora"))
        val notifPrefs = store.current()
        assertFalse(notifPrefs.notifyTurnCompleted)
        assertEquals(true, notifPrefs.notifyTurnSilent)
        assertEquals(30, notifPrefs.notifyMinTurnSeconds)
        assertEquals("fedora", notifPrefs.bridgeNames["bridge-2"])
        assertEquals(true, notifPrefs.localLlmEnabled)
        assertEquals("lfm3-1.7b", notifPrefs.localLlmModelId)
        assertEquals("cpu", notifPrefs.localLlmBackend)
        assertEquals(300, notifPrefs.localLlmIdleUnloadSec)
        assertFalse(notifPrefs.localLlmAutoTitle)
        assertFalse(notifPrefs.localLlmPauseLowBattery)
        assertEquals("https://mirror.example.com/lfm3.litertlm", notifPrefs.localLlmCustomUrls["lfm3-1.7b"])
        assertEquals(8192, notifPrefs.localLlmMaxTokens)

        store.clearAuth()
        val afterClear = store.current()
        assertEquals("", afterClear.refreshToken)
        assertEquals(emptyMap<String, String>(), afterClear.peerPins)
        assertEquals("light", afterClear.themeMode)
        assertFalse(afterClear.notifyTurnCompleted)
        assertEquals(30, afterClear.notifyMinTurnSeconds)
        assertEquals(emptyMap<String, String>(), afterClear.bridgeNames)
        assertEquals(true, afterClear.localLlmEnabled)
        assertEquals("lfm3-1.7b", afterClear.localLlmModelId)
        assertEquals(8192, afterClear.localLlmMaxTokens)
    }
}
