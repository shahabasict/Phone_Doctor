package com.example.phonedoctor.di

import android.content.Context
import androidx.room.Room
import com.example.phonedoctor.core.Clock
import com.example.phonedoctor.core.SystemClock
import com.example.phonedoctor.data.local.PhoneDoctorDatabase
import com.example.phonedoctor.diagnostics.battery.AndroidBatteryReader
import com.example.phonedoctor.diagnostics.battery.RawBatteryReader
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides
    @Singleton
    fun provideClock(): Clock = SystemClock

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): PhoneDoctorDatabase =
        Room.databaseBuilder(context, PhoneDoctorDatabase::class.java, PhoneDoctorDatabase.NAME)
            .fallbackToDestructiveMigrationOnDowngrade()
            .build()
}

@Module
@InstallIn(SingletonComponent::class)
abstract class HardwareModule {
    @Binds
    abstract fun bindBatteryReader(impl: AndroidBatteryReader): RawBatteryReader
}
