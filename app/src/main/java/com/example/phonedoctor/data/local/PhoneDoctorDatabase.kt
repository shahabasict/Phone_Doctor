package com.example.phonedoctor.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        ChargerProfileEntity::class,
        ChargingSessionEntity::class,
        ChargeSampleEntity::class,
        BatteryEventEntity::class,
        CheckResultEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class PhoneDoctorDatabase : RoomDatabase() {
    abstract fun chargerProfileDao(): ChargerProfileDao
    abstract fun chargingSessionDao(): ChargingSessionDao
    abstract fun chargeSampleDao(): ChargeSampleDao
    abstract fun batteryEventDao(): BatteryEventDao
    abstract fun checkResultDao(): CheckResultDao

    companion object {
        const val NAME = "phonedoctor.db"
    }
}
