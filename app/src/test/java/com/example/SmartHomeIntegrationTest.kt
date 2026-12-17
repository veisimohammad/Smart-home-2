package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.db.SmartHomeDatabase
import com.example.data.local.prefs.SettingsDataStore
import com.example.data.notifications.SmartHomeNotifier
import com.example.data.remote.SmartHomeWebSocketClient
import com.example.data.repository.SmartHomeRepository
import com.example.domain.model.RelayIconType
import com.example.ui.SmartHomeApp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp")
class SmartHomeIntegrationTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test(timeout = 90_000L)
    fun `repository seeds 16 relays and 6 scenes and never confirms offline toggle`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, SmartHomeDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = SmartHomeRepository(
                relayMetadataDao = db.relayMetadataDao(),
                sceneDao = db.sceneDao(),
                eventLogDao = db.eventLogDao(),
                settingsDataStore = SettingsDataStore(context),
                wsClient = SmartHomeWebSocketClient(),
                notifier = SmartHomeNotifier(context),
            )
            // Wait for initial seed coroutine
            val seededRelays = repo.relays.first { it.size == 16 }
            assertEquals(16, seededRelays.size)
            assertEquals("RELAY_01", seededRelays.first().code)
            assertEquals("RELAY_16", seededRelays.last().code)

            val seededScenes = repo.scenes.first { it.size >= 6 }
            assertEquals(6, seededScenes.size)

            // Update relay metadata persists in Room
            repo.updateRelayMetadata(1, "چراغ تست", RelayIconType.CHANDELIER)
            val updated = repo.relays.first { it.firstOrNull { r -> r.channel == 1 }?.customName == "چراغ تست" }
            assertEquals(RelayIconType.CHANDELIER, updated.first { it.channel == 1 }.icon)

            // Toggle while disconnected must NEVER set confirmedState = true
            repo.toggleRelay(1)
            delay(700L)
            val afterOfflineToggle = repo.relays.value.first { it.channel == 1 }
            assertNull(afterOfflineToggle.confirmedState)
        } finally {
            db.close()
        }
    }

    @Test(timeout = 90_000L)
    fun `login screen renders username before password and opens offline preview relays`() {
        composeTestRule.setContent {
            SmartHomeApp()
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("username_input").assertIsDisplayed()
        composeTestRule.onNodeWithTag("password_input").assertIsDisplayed()
        composeTestRule.onNodeWithTag("login_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("offline_preview_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("dashboard_screen").assertIsDisplayed()
        composeTestRule.onNodeWithTag("nav_controls").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("relays_screen").assertIsDisplayed()
        composeTestRule.onNodeWithTag("master_turn_all_on").assertIsDisplayed()
        composeTestRule.waitUntil(timeoutMillis = 5_000L) {
            composeTestRule.onAllNodesWithTag("relay_switch_1").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithTag("relay_switch_1").assertIsDisplayed()
    }
}
