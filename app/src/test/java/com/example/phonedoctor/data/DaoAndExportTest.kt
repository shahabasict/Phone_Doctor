package com.example.phonedoctor.data

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.phonedoctor.data.export.ExportManager
import com.example.phonedoctor.data.local.PhoneDoctorDatabase
import com.example.phonedoctor.data.repository.ChargingRepository
import com.example.phonedoctor.data.repository.CheckRepository
import com.example.phonedoctor.domain.checks.CheckMetrics
import com.example.phonedoctor.domain.checks.CheckStatus
import com.example.phonedoctor.domain.checks.CheckType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class DaoAndExportTest {
    private lateinit var db: PhoneDoctorDatabase
    private var now = 1_000L

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), PhoneDoctorDatabase::class.java)
            .allowMainThreadQueries().build()
    }

    @After fun tearDown() = db.close()

    @Test fun latestPerTypeReturnsNewestRunOfEachType() = runBlocking {
        val checks = CheckRepository(db) { now }
        checks.save(CheckType.WIFI, CheckStatus.FAIL, "old", CheckMetrics(mapOf("rssi_dbm" to -85.0)))
        now = 2_000
        checks.save(CheckType.WIFI, CheckStatus.PASS, "new", CheckMetrics(mapOf("rssi_dbm" to -55.0)))
        checks.save(CheckType.GPS, CheckStatus.WARN, "gps", CheckMetrics())
        val latest = checks.observeLatestPerType().first()
        assertEquals(2, latest.size)
        assertEquals("new", latest[CheckType.WIFI]!!.summary)
        assertEquals(-55.0, CheckRepository.decode(latest[CheckType.WIFI]!!).values["rssi_dbm"]!!, 1e-9)
    }

    @Test fun recentProfilesOrderByLastUse() = runBlocking {
        val repo = ChargingRepository(db) { now }
        val a = repo.addProfile("A")
        val b = repo.addProfile("B")
        val c = repo.addProfile("C")
        now = 5_000
        db.chargerProfileDao().touch(b, now)
        now = 6_000
        db.chargerProfileDao().touch(c, now)
        assertEquals(listOf(c, b, a), repo.recentProfiles(3).map { it.id })
    }

    @Test fun csvCellsAreEscaped() {
        assertEquals("plain", ExportManager.csvCell("plain"))
        assertEquals("\"a,b\"", ExportManager.csvCell("a,b"))
        assertEquals("\"say \"\"hi\"\"\"", ExportManager.csvCell("say \"hi\""))
        assertEquals("", ExportManager.csvCell(null))
    }
}
