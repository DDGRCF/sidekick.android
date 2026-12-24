package dev.ddgrcf.sidekick

import dev.ddgrcf.sidekick.core.store.SecretPrefs
import dev.ddgrcf.sidekick.nav.AppRoute
import dev.ddgrcf.sidekick.vm.workstationName
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class WorkstationTitleTest {
    @Test fun titleTracksLateNamesRenamesAndRemoval() = runBlocking {
        val id = "fixture-bridge"
        val labels = flowOf(
            SecretPrefs(),
            SecretPrefs(bridgeNames = mapOf("other" to "Other")),
            SecretPrefs(bridgeNames = mapOf(id to " $id ")),
            SecretPrefs(bridgeNames = mapOf(id to "  Desk  ")),
            SecretPrefs(bridgeNames = mapOf(id to "Laptop")),
            SecretPrefs(bridgeNames = mapOf(id to " ")),
        ).workstationName(id).toList()
        assertEquals(listOf(null, "Desk", "Laptop", null), labels)
    }

    @Test fun restoredRoutesCarryIdentityWithoutCachingATitle() {
        val route = AppRoute.BridgeRoute("fixture-bridge", rigKey = "job", rigVisit = 7)
        val encoded = Json.encodeToString(AppRoute.serializer(), route)
        assertFalse(encoded.contains("bridgeName"))
        assertEquals(route, Json.decodeFromString(AppRoute.serializer(), encoded))
    }
}
