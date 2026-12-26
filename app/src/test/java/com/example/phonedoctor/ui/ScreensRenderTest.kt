package com.example.phonedoctor.ui

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.phonedoctor.domain.model.BatteryReading
import com.example.phonedoctor.domain.model.ChargeStatus
import com.example.phonedoctor.domain.model.PlugType
import com.example.phonedoctor.ui.charging.ChargingContent
import com.example.phonedoctor.ui.charging.ChargingUiState
import com.example.phonedoctor.ui.checks.ChecksContent
import com.example.phonedoctor.ui.home.HomeContent
import com.example.phonedoctor.ui.home.HomeUiState
import com.example.phonedoctor.ui.theme.PhoneDoctorTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Renders the stateless screen contents with fake state (no Hilt, no database). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class ScreensRenderTest {
    @get:Rule val compose = createComposeRule()

    @Test fun homeShowsSetupCardWhenMonitorOff() {
        var enabled = false
        compose.setContent {
            PhoneDoctorTheme {
                HomeContent(
                    state = HomeUiState(
                        monitorEnabled = false,
                        live = BatteryReading(0, 64, ChargeStatus.CHARGING, PlugType.AC, 4100, 2500.0, null, 33.5),
                    ),
                    onEnableMonitor = { enabled = true }, onOpenSettings = {}, onOpenSession = {}, onOpenModule = {}, onOpenCharging = {},
                )
            }
        }
        compose.onNodeWithText("64%").assertIsDisplayed()
        compose.onNodeWithText("Charging · Wall (AC)").assertIsDisplayed()
        compose.onNodeWithTag("enable_monitor").performClick()
        assertTrue(enabled)
    }

    @Test fun chargingShowsEmptyState() {
        compose.setContent {
            PhoneDoctorTheme {
                ChargingContent(ChargingUiState(loaded = true), {}, {}, { _, _ -> }, { _, _, _ -> }, {})
            }
        }
        compose.onNodeWithText("No charging sessions yet").assertIsDisplayed()
    }

    @Test fun checksGridListsModules() {
        compose.setContent { PhoneDoctorTheme { ChecksContent(emptyMap(), {}, {}) } }
        compose.onNodeWithText("Charger benchmark").assertIsDisplayed()
        compose.onNodeWithTag("module_drain").assertIsDisplayed()
    }
}
