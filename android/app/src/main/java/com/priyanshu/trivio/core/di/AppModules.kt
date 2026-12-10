package com.priyanshu.trivio.core.di

import android.content.Context
import androidx.room.Room
import com.priyanshu.trivio.BuildConfig
import com.priyanshu.trivio.core.database.InterviewDao
import com.priyanshu.trivio.core.database.TrivioDatabase
import com.priyanshu.trivio.core.network.TrivioApi
import com.priyanshu.trivio.data.repository.FakeInterviewRepository
import com.priyanshu.trivio.data.repository.InterviewRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides
    @Singleton
    fun json(): Json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    @Provides
    @Singleton
    fun okHttp(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .apply {
            if (BuildConfig.DEBUG) {
                addInterceptor(HttpLoggingInterceptor().setLevel(HttpLoggingInterceptor.Level.BASIC))
            }
        }
        .build()

    @Provides
    @Singleton
    fun api(client: OkHttpClient, json: Json): TrivioApi = Retrofit.Builder()
        .baseUrl(BuildConfig.BASE_URL)
        .client(client)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()
        .create(TrivioApi::class.java)
}

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): TrivioDatabase =
        Room.databaseBuilder(context, TrivioDatabase::class.java, "trivio.db").build()

    @Provides
    fun interviewDao(db: TrivioDatabase): InterviewDao = db.interviewDao()
}

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    /** Swap FakeInterviewRepository for the real one in Phase 2+. */
    @Binds
    @Singleton
    abstract fun interviewRepository(impl: FakeInterviewRepository): InterviewRepository
}
