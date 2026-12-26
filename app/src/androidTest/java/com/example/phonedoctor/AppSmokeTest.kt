package com.example.phonedoctor

import android.content.Context
import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.phonedoctor.diagnostics.battery.AndroidBatteryReader
import com.example.phonedoctor.core.SystemClock
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * On-device smoke test (run with ./gradlew connectedDebugAndroidTest).
 * NOTE: the Gradle task uninstalls the app afterwards, which deletes its data.
 */
@RunWith(AndroidJUnit4::class)
class AppSmokeTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun allTabsOpen() {
        rule.onNodeWithTag("live_card").assertExists()
        rule.onNodeWithTag("nav_charging").performClick()
        rule.onNodeWithText("Sessions are recorded automatically").assertExists()
        rule.onNodeWithTag("nav_checks").performClick()
        rule.onNodeWithText("Guided hardware tests, saved as history").assertExists()
        rule.onNodeWithTag("module_system").performClick()
        rule.onNodeWithText("Storage benchmark").assertExists()
        rule.onNodeWithTag("back").performClick()
        rule.onNodeWithTag("nav_history").performClick()
        rule.onNodeWithText("Every check run, with trends").assertExists()
        rule.onNodeWithTag("nav_home").performClick()
        rule.onNodeWithTag("open_settings").performClick()
        rule.onNodeWithText("Record charging sessions").assertExists()
    }

    /** Logs what this phone's battery APIs report, and checks the basics are sane. */
    @Test fun batteryApisReportPlausibleValues() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val raw = AndroidBatteryReader(ctx, SystemClock).readRaw()
        Log.i("PDTEST", "device_battery_raw $raw")
        assertTrue("level ${raw.levelPct}", raw.levelPct in 0..100)
        raw.voltageRaw?.let { assertTrue("voltage $it", it in 1..5_000_000) }
        raw.tempTenths?.let { assertTrue("temp $it", it in -200..900) }
    }
}
