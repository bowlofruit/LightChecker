package com.bowlof.lightchecker.data.catalog

import android.content.Context
import com.bowlof.lightchecker.domain.catalog.CityCatalogProvider
import com.bowlof.lightchecker.domain.model.CatalogCity
import com.bowlof.lightchecker.domain.model.CatalogQueue
import com.bowlof.lightchecker.domain.model.CityCatalog
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import timber.log.Timber
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CitiesCatalogLoader internal constructor(
    private val context: Context,
    private val remoteFetcher: (String) -> String,
    private val catalogUrl: String = DEFAULT_CATALOG_URL,
) : CityCatalogProvider {

    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) : this(context, ::fetchCatalogJson, DEFAULT_CATALOG_URL)

    private val mutex = Mutex()

    @Volatile
    private var cachedCatalog: CityCatalog? = null

    @Volatile
    private var loadedFromNetwork: Boolean = false

    override suspend fun load(): Result<CityCatalog> {
        if (loadedFromNetwork) {
            cachedCatalog?.let { return Result.success(it) }
        }
        return mutex.withLock {
            if (loadedFromNetwork) {
                cachedCatalog?.let { return@withLock Result.success(it) }
            }
            withContext(Dispatchers.IO) {
                val remoteResult = runCatching {
                    val json = remoteFetcher(catalogUrl)
                    val catalog = parseAndValidateCatalog(json)
                    writeCachedFile(json)
                    catalog
                }

                remoteResult.onSuccess { catalog ->
                    cachedCatalog = catalog
                    loadedFromNetwork = true
                    return@withContext Result.success(catalog)
                }.onFailure { err ->
                    Timber.d(err, "Remote city catalog fetch failed, using local fallback")
                }

                cachedCatalog?.let { return@withContext Result.success(it) }
                loadLocalFallback().also { res ->
                    res.onSuccess { cachedCatalog = it }
                }
            }
        }
    }

    private fun loadLocalFallback(): Result<CityCatalog> = runCatching {
        val diskCatalog = readDiskCacheOrNull()
        val assetCatalog = readAssetCatalogOrNull()
        val chosen = when {
            diskCatalog != null && assetCatalog != null -> {
                if (diskCatalog.catalogVersion >= assetCatalog.catalogVersion) diskCatalog else assetCatalog
            }
            diskCatalog != null -> diskCatalog
            assetCatalog != null -> assetCatalog
            else -> error("No valid city catalog available locally")
        }
        chosen
    }

    private fun readDiskCacheOrNull(): CityCatalog? {
        val cacheFile = File(context.filesDir, CACHE_FILE_NAME)
        if (!cacheFile.exists()) return null
        return runCatching {
            parseAndValidateCatalog(cacheFile.readText(Charsets.UTF_8))
        }.onFailure { err ->
            Timber.w(err, "Invalid cached city catalog on disk, ignoring")
        }.getOrNull()
    }

    private fun readAssetCatalogOrNull(): CityCatalog? {
        return runCatching {
            val json = context.assets.open(ASSET_NAME).bufferedReader().use { it.readText() }
            parseAndValidateCatalog(json)
        }.getOrNull()
    }

    private fun writeCachedFile(json: String) {
        val target = File(context.filesDir, CACHE_FILE_NAME)
        val temp = File(context.filesDir, "$CACHE_FILE_NAME.tmp")
        temp.writeText(json, Charsets.UTF_8)
        if (!temp.renameTo(target)) {
            target.writeText(json, Charsets.UTF_8)
            temp.delete()
        }
    }

    internal fun parseAndValidateCatalog(json: String): CityCatalog {
        val root = JSONObject(json)
        val version = root.getInt("catalogVersion")
        require(version >= 1) { "Invalid catalogVersion=$version" }

        val citiesJson = root.getJSONArray("cities")
        require(citiesJson.length() > 0) { "Catalog cities list must not be empty" }

        val cities = buildList {
            for (i in 0 until citiesJson.length()) {
                val c = citiesJson.getJSONObject(i)
                val cityId = c.getString("cityId").trim()
                val displayName = c.getString("displayName").trim()
                require(cityId.isNotEmpty() && displayName.isNotEmpty()) {
                    "City entry at index $i has empty id or name"
                }

                val queuesJson = c.getJSONArray("queues")
                require(queuesJson.length() > 0) { "City $cityId has empty queues list" }

                val queues = buildList {
                    for (j in 0 until queuesJson.length()) {
                        val q = queuesJson.getJSONObject(j)
                        val queueId = q.getString("queueId").trim()
                        val queueName = q.getString("displayName").trim()
                        val regionId = q.getString("regionId").trim()
                        require(queueId.isNotEmpty() && queueName.isNotEmpty() && regionId.isNotEmpty()) {
                            "Queue entry at index $j for city $cityId has empty fields"
                        }
                        add(CatalogQueue(queueId = queueId, displayName = queueName, regionId = regionId))
                    }
                }
                add(CatalogCity(cityId = cityId, displayName = displayName, queues = queues))
            }
        }
        return CityCatalog(catalogVersion = version, cities = cities)
    }

    companion object {
        private const val ASSET_NAME = "cities_queues.json"
        private const val CACHE_FILE_NAME = "cities_queues_cache.json"
        private const val NETWORK_TIMEOUT_MS = 3_000
        const val DEFAULT_CATALOG_URL = "https://lightchecker-ebe94.web.app/api/v1/cities_queues.json"

        private fun fetchCatalogJson(urlString: String): String {
            val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = NETWORK_TIMEOUT_MS
                readTimeout = NETWORK_TIMEOUT_MS
                instanceFollowRedirects = true
                setRequestProperty("Accept", "application/json")
            }
            return try {
                val code = conn.responseCode
                check(code == HttpURLConnection.HTTP_OK) { "HTTP $code fetching $urlString" }
                conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } finally {
                conn.disconnect()
            }
        }
    }
}
