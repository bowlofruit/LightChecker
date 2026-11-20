package com.bowlof.lightchecker.domain.usecase

import com.bowlof.lightchecker.domain.model.CatalogCity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ResolveCityUseCaseTest {

    private val useCase = ResolveCityUseCase()

    private val catalog = listOf(
        CatalogCity("kyiv", "Київ", emptyList()),
        CatalogCity("lviv", "Львів", emptyList()),
        CatalogCity("kharkiv", "Харків", emptyList()),
        CatalogCity("ivano_frankivsk", "Івано-Франківськ", emptyList()),
    )

    @Test
    fun `matches display name substring`() {
        assertEquals(0, useCase.resolveIndex(catalog, "київ"))
    }

    @Test
    fun `matches city id in locality`() {
        assertEquals(1, useCase.resolveIndex(catalog, "near lviv center"))
    }

    @Test
    fun `matches kharkiv with prefix or district`() {
        assertEquals(2, useCase.resolveIndex(catalog, "м. Харків"))
        assertEquals(2, useCase.resolveIndex(catalog, "Харківський район"))
        assertEquals(2, useCase.resolveIndex(catalog, "Kharkiv"))
    }

    @Test
    fun `matches dynamically added hyphenated city`() {
        assertEquals(3, useCase.resolveIndex(catalog, "Ivano-Frankivsk"))
        assertEquals(3, useCase.resolveIndex(catalog, "місто Івано-Франківськ"))
    }

    @Test
    fun `null for blank or too short locality`() {
        assertNull(useCase.resolveIndex(catalog, "   "))
        assertNull(useCase.resolveIndex(catalog, "к"))
    }
}
