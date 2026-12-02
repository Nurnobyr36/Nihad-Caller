package com.example.di

import android.content.Context
import androidx.room.Room
import androidx.work.WorkManager
import com.example.data.local.dao.BlockedNumberDao
import com.example.data.local.dao.CallLogDao
import com.example.data.local.dao.MessageDao
import com.example.data.local.dao.RoutingRuleDao
import com.example.data.local.dao.SipAccountDao
import com.example.data.local.dao.SpeedDialDao
import com.example.data.local.dao.VaultRecordingDao
import com.example.data.local.db.NihadDatabase
import com.example.data.remote.GoogleDriveApi
import com.example.data.remote.RemoteUpdateApi
import com.example.data.remote.SipBalanceApi
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): NihadDatabase {
        return Room.databaseBuilder(
            context,
            NihadDatabase::class.java,
            "nihad_caller.db"
        ).fallbackToDestructiveMigration(dropAllTables = true).build()
    }

    @Provides fun provideCallLogDao(db: NihadDatabase): CallLogDao = db.callLogDao()
    @Provides fun provideSipAccountDao(db: NihadDatabase): SipAccountDao = db.sipAccountDao()
    @Provides fun provideRoutingRuleDao(db: NihadDatabase): RoutingRuleDao = db.routingRuleDao()
    @Provides fun provideMessageDao(db: NihadDatabase): MessageDao = db.messageDao()
    @Provides fun provideVaultRecordingDao(db: NihadDatabase): VaultRecordingDao = db.vaultRecordingDao()
    @Provides fun provideBlockedNumberDao(db: NihadDatabase): BlockedNumberDao = db.blockedNumberDao()
    @Provides fun provideSpeedDialDao(db: NihadDatabase): SpeedDialDao = db.speedDialDao()

    @Provides
    @Singleton
    fun provideMoshi(): Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    @Provides
    @Singleton
    fun provideOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .build()

    @Provides
    @Singleton
    fun provideSipBalanceApi(client: OkHttpClient, moshi: Moshi): SipBalanceApi =
        Retrofit.Builder()
            .baseUrl("https://localhost/")
            .client(client)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(SipBalanceApi::class.java)

    @Provides
    @Singleton
    fun provideGoogleDriveApi(client: OkHttpClient, moshi: Moshi): GoogleDriveApi =
        Retrofit.Builder()
            .baseUrl("https://www.googleapis.com/")
            .client(client)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(GoogleDriveApi::class.java)

    @Provides
    @Singleton
    fun provideRemoteUpdateApi(client: OkHttpClient, moshi: Moshi): RemoteUpdateApi =
        Retrofit.Builder()
            .baseUrl("https://localhost/")
            .client(client)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(RemoteUpdateApi::class.java)

    @Provides
    @Singleton
    fun provideWorkManager(@ApplicationContext context: Context): WorkManager =
        WorkManager.getInstance(context)
}
