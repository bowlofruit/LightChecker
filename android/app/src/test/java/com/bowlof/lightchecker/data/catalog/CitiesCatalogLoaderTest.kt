package com.bowlof.lightchecker.data.catalog

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CitiesCatalogLoaderTest {

    private lateinit var context: Context
    private lateinit var cacheFile: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        cacheFile = File(context.filesDir, "cities_queues_cache.json")
        cacheFile.delete()
    }

    @Test
    fun `loads from network, validates, and caches to filesDir`() = runTest {
        val loader = CitiesCatalogLoader(
            context = context,
            remoteFetcher = { validCatalogJson(version = 99, cityId = "poltava", cityName = "Полтава") },
        )

        val res = loader.load()
        assertTrue(res.isSuccess)
        val catalog = res.getOrThrow()
        assertEquals(99, catalog.catalogVersion)
        assertEquals("poltava", catalog.cities.single().cityId)
        assertTrue(cacheFile.exists())
    }

    @Test
    fun `falls back to cached filesDir when offline and cache version is newer`() = runTest {
        cacheFile.writeText(validCatalogJson(version = 99, cityId = "sumy", cityName = "Суми"))
        val loader = CitiesCatalogLoader(
            context = context,
            remoteFetcher = { throw IOException("offline") },
        )

        val res = loader.load()
        assertTrue(res.isSuccess)
        assertEquals("sumy", res.getOrThrow().cities.single().cityId)
    }

    @Test
    fun `falls back to bundled assets when offline and no cache exists`() = runTest {
        val loader = CitiesCatalogLoader(
            context = context,
            remoteFetcher = { throw IOException("offline") },
        )

        val res = loader.load()
        assertTrue(res.isSuccess)
        val cities = res.getOrThrow().cities
        assertTrue(cities.any { it.cityId == "kyiv" })
        assertTrue(cities.any { it.cityId == "kharkiv" })
    }

    @Test
    fun `invalid remote json does not overwrite existing disk cache`() = runTest {
        cacheFile.writeText(validCatalogJson(version = 50, cityId = "vinnytsia", cityName = "Вінниця"))
        val loader = CitiesCatalogLoader(
            context = context,
            remoteFetcher = { """{"catalogVersion":100,"cities":[]}""" },
        )

        val res = loader.load()
        assertTrue(res.isSuccess)
        assertEquals("vinnytsia", res.getOrThrow().cities.single().cityId)
    }

    @Test
    fun `retries network on subsequent load if first load was offline`() = runTest {
        var online = false
        val loader = CitiesCatalogLoader(
            context = context,
            remoteFetcher = {
                if (!online) throw IOException("offline")
                validCatalogJson(version = 101, cityId = "poltava", cityName = "Полтава")
            },
        )

        val offlineRes = loader.load()
        assertTrue(offlineRes.isSuccess)
        assertTrue(offlineRes.getOrThrow().cities.any { it.cityId == "kyiv" })

        online = true
        val onlineRes = loader.load()
        assertTrue(onlineRes.isSuccess)
        assertEquals(101, onlineRes.getOrThrow().catalogVersion)
        assertEquals("poltava", onlineRes.getOrThrow().cities.single().cityId)
    }

    private fun validCatalogJson(version: Int, cityId: String, cityName: String): String =
        """
        {
          "catalogVersion": $version,
          "cities": [
            {
              "cityId": "$cityId",
              "displayName": "$cityName",
              "queues": [
                { "queueId": "1.1", "displayName": "Черга 1.1", "regionId": "$cityId" }
              ]
            }
          ]
        }
        """.trimIndent()
}
