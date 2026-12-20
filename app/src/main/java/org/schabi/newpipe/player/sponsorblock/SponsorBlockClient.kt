package org.schabi.newpipe.player.sponsorblock

import android.util.Log
import io.reactivex.rxjava3.core.Single
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.schabi.newpipe.DownloaderImpl

class SponsorBlockClient internal constructor(
    private val httpClientProvider: () -> OkHttpClient?,
    private val cache: SponsorBlockCache
) {
    fun fetchSegments(
        videoId: String,
        baseUrl: String
    ): List<SponsorBlockSegment> {
        if (videoId.isBlank()) {
            return emptyList()
        }

        val normalizedBaseUrl = normalizeBaseUrl(baseUrl)
        cache.get(normalizedBaseUrl, videoId)?.let { cached ->
            return cached
        }

        val client = httpClientProvider() ?: return emptyList()
        val hashPrefix = sha256HashPrefix(videoId)
        val url = buildRequestUrl(normalizedBaseUrl, hashPrefix) ?: return emptyList()

        val request = Request.Builder()
            .url(url)
            .get()
            .header("Accept", "application/json")
            .build()

        return executeCall(client.newCall(request), normalizedBaseUrl, videoId)
    }

    fun fetchSegmentsSingle(
        videoId: String,
        baseUrl: String
    ): Single<List<SponsorBlockSegment>> = Single.create { emitter ->
        if (videoId.isBlank()) {
            emitter.onSuccess(emptyList())
            return@create
        }

        val normalizedBaseUrl = normalizeBaseUrl(baseUrl)
        cache.get(normalizedBaseUrl, videoId)?.let { cached ->
            emitter.onSuccess(cached)
            return@create
        }

        val client = httpClientProvider()
        if (client == null) {
            emitter.onSuccess(emptyList())
            return@create
        }

        val hashPrefix = sha256HashPrefix(videoId)
        val url = buildRequestUrl(normalizedBaseUrl, hashPrefix)
        if (url == null) {
            emitter.onSuccess(emptyList())
            return@create
        }

        val request = Request.Builder()
            .url(url)
            .get()
            .header("Accept", "application/json")
            .build()

        val call = client.newCall(request)
        emitter.setCancellable { call.cancel() }

        val segments = executeCall(call, normalizedBaseUrl, videoId)
        if (!emitter.isDisposed) {
            emitter.onSuccess(segments)
        }
    }

    private fun executeCall(
        call: okhttp3.Call,
        normalizedBaseUrl: String,
        videoId: String
    ): List<SponsorBlockSegment> = try {
        call.execute().use { response ->
            when (response.code) {
                HTTP_OK -> {
                    val body = response.body.string()
                    val parsed = SponsorBlockParser.parseHashPrefixResponse(body, videoId)
                    cache.put(normalizedBaseUrl, videoId, parsed)
                    parsed
                }

                HTTP_NOT_FOUND -> {
                    cache.put(normalizedBaseUrl, videoId, emptyList())
                    emptyList()
                }

                else -> {
                    logDebug("SponsorBlock API returned HTTP ${response.code}")
                    emptyList()
                }
            }
        }
    } catch (e: IOException) {
        if (!call.isCanceled()) {
            logDebug("SponsorBlock request failed: ${e.message}")
        }
        emptyList()
    } catch (e: RuntimeException) {
        logDebug("SponsorBlock unexpected failure: ${e.message}")
        emptyList()
    }

    private fun logDebug(message: String) {
        try {
            Log.d(TAG, message)
        } catch (_: RuntimeException) {
            // Android Log is not mocked in pure JVM unit tests.
        }
    }

    companion object {
        private const val TAG = "SponsorBlockClient"
        private const val HASH_PREFIX_LENGTH = 4
        private const val TIMEOUT_SECONDS = 5L
        private const val HTTP_OK = 200
        private const val HTTP_NOT_FOUND = 404
        const val DEFAULT_API_BASE_URL = "https://sponsor.ajay.app"

        @Volatile
        private var sharedShortTimeoutClient: OkHttpClient? = null

        private val INSTANCE = SponsorBlockClient(
            httpClientProvider = { getOrCreateHttpClient() },
            cache = SponsorBlockCache.getInstance()
        )

        @JvmStatic
        fun getInstance(): SponsorBlockClient = INSTANCE

        private fun getOrCreateHttpClient(): OkHttpClient? {
            sharedShortTimeoutClient?.let { return it }
            val downloader = DownloaderImpl.getInstance() ?: return null
            return synchronized(this) {
                sharedShortTimeoutClient ?: downloader.client
                    .newBuilder()
                    .connectTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
                    .readTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
                    .callTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
                    .build()
                    .also { sharedShortTimeoutClient = it }
            }
        }

        @JvmStatic
        fun sha256HashPrefix(videoId: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(videoId.toByteArray(StandardCharsets.UTF_8))
            val sb = StringBuilder(HASH_PREFIX_LENGTH)
            for (i in 0 until HASH_PREFIX_LENGTH / 2) {
                val b = digest[i].toInt() and 0xFF
                sb.append(HEX_CHARS[b ushr 4])
                sb.append(HEX_CHARS[b and 0x0F])
            }
            return sb.toString()
        }

        @JvmStatic
        fun normalizeBaseUrl(baseUrl: String): String = baseUrl.trim().trimEnd('/').ifEmpty { DEFAULT_API_BASE_URL }

        @JvmStatic
        fun buildRequestUrl(baseUrl: String, hashPrefix: String): HttpUrl? {
            if (hashPrefix.length != HASH_PREFIX_LENGTH) {
                return null
            }
            val parsedBase = normalizeBaseUrl(baseUrl).toHttpUrlOrNull() ?: return null
            val builder = parsedBase.newBuilder()
                .addPathSegment("api")
                .addPathSegment("skipSegments")
                .addPathSegment(hashPrefix)
                .addQueryParameter("actionType", "skip")
            for (category in SponsorBlockCategory.entries) {
                builder.addQueryParameter("category", category.apiName)
            }
            return builder.build()
        }

        private val HEX_CHARS = charArrayOf(
            '0', '1', '2', '3', '4', '5', '6', '7',
            '8', '9', 'a', 'b', 'c', 'd', 'e', 'f'
        )
    }
}
