package com.bowlof.lightchecker.domain.usecase

import com.bowlof.lightchecker.domain.model.CatalogCity
import javax.inject.Inject

class ResolveCityUseCase @Inject constructor() {
    fun resolveIndex(catalog: List<CatalogCity>, locality: String?): Int? {
        val loc = normalize(locality.orEmpty())
        if (loc.isEmpty()) return null

        val exactIdx = catalog.indexOfFirst { city ->
            val name = normalize(city.displayName)
            val id = normalize(city.cityId)
            loc == name || loc == id
        }
        if (exactIdx >= 0) return exactIdx

        val partialIdx = catalog.indexOfFirst { city -> matchesPartial(loc, city) }
        return partialIdx.takeIf { it >= 0 }
    }

    private fun matchesPartial(loc: String, city: CatalogCity): Boolean {
        val name = normalize(city.displayName)
        val id = normalize(city.cityId)
        if (loc.contains(name) || loc.contains(id)) return true
        return loc.length >= MIN_PREFIX_LEN && name.contains(loc)
    }

    private fun normalize(raw: String): String =
        raw.lowercase()
            .replace('_', ' ')
            .replace('-', ' ')
            .replace(CITY_PREFIX_RE, " ")
            .replace(MULTI_SPACE_RE, " ")
            .trim()

    private companion object {
        const val MIN_PREFIX_LEN = 3
        val CITY_PREFIX_RE = Regex("""(?:^|\s)(?:м\.|місто|city)(?=\s|$)""")
        val MULTI_SPACE_RE = Regex("""\s+""")
    }
}
