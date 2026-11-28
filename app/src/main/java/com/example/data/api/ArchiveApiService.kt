package com.example.data.api

import com.example.data.model.ArchiveFilesSubresourceResponse
import com.example.data.model.ArchiveMetadataResponse
import com.example.data.model.ArchiveSearchResponse
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

interface ArchiveApiService {

    @GET("metadata/{identifier}")
    suspend fun getMetadata(
        @Path("identifier") identifier: String
    ): ArchiveMetadataResponse

    companion object {
        private const val BASE_URL = "https://archive.org/"

        internal fun buildRetrofit(): Retrofit {
            val logging = HttpLoggingInterceptor().apply {
                level = HttpLoggingInterceptor.Level.BASIC
            }

            val okHttpClient = OkHttpClient.Builder()
                .addInterceptor { chain ->
                    val request = chain.request().newBuilder()
                        .header("User-Agent", "ArchiveDownloaderAndroid/1.0 (+https://archive.org)")
                        .header("Accept", "application/json, application/xml, text/html, */*")
                        .build()
                    chain.proceed(request)
                }
                .addInterceptor(logging)
                .connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .build()

            val moshi = Moshi.Builder()
                .addLast(KotlinJsonAdapterFactory())
                .build()

            return Retrofit.Builder()
                .baseUrl(BASE_URL)
                .client(okHttpClient)
                .addConverterFactory(MoshiConverterFactory.create(moshi))
                .build()
        }

        fun create(): ArchiveApiService {
            return buildRetrofit().create(ArchiveApiService::class.java)
        }

        fun createFilesFallback(): ArchiveFilesFallbackService {
            return buildRetrofit().create(ArchiveFilesFallbackService::class.java)
        }
    }
}

interface ArchiveFilesFallbackService {

    @GET("metadata/{identifier}/files")
    suspend fun getMetadataFiles(
        @Path("identifier") identifier: String
    ): ArchiveFilesSubresourceResponse

    @GET("download/{identifier}/{xmlFileName}")
    suspend fun getFilesXml(
        @Path("identifier") identifier: String,
        @Path("xmlFileName") xmlFileName: String
    ): ResponseBody

    @GET("download/{identifier}/")
    suspend fun getDownloadDirectoryHtml(
        @Path("identifier") identifier: String
    ): ResponseBody

    @GET("advancedsearch.php")
    suspend fun searchByIdentifier(
        @Query("q") query: String,
        @Query("fl[]") fields: List<String> = listOf("identifier", "title", "mediatype"),
        @Query("rows") rows: Int = 5,
        @Query("output") output: String = "json"
    ): ArchiveSearchResponse
}
