package io.github.abdelrahmanzaher74.karbona.di

import android.content.Context
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.github.abdelrahmanzaher74.karbona.data.KarbonaDao
import io.github.abdelrahmanzaher74.karbona.data.KarbonaDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient
import java.time.Clock
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): KarbonaDatabase =
        Room.databaseBuilder(context, KarbonaDatabase::class.java, "karbona.db").build()

    @Provides fun dao(database: KarbonaDatabase): KarbonaDao = database.dao()

    @Provides fun clock(): Clock = Clock.systemDefaultZone()

    /** Lives as long as the app, so leaving a screen never cuts off a save. One at a time, so saves keep their order. */
    @Provides
    @Singleton
    fun scope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1))

    @Provides
    @Singleton
    fun client(): OkHttpClient = officeClient()
}

/** Patient with weak connections. It never follows a redirect, so the token goes only to the office. */
fun officeClient(): OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(15, TimeUnit.SECONDS).readTimeout(40, TimeUnit.SECONDS).writeTimeout(40, TimeUnit.SECONDS)
    .followRedirects(false).followSslRedirects(false)
    .build()
