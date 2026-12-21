package com.smarttvremote.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppCatalogTest {

    @Test
    fun `catalog entries are complete and unique`() {
        val apps = AppCatalog.apps
        assertTrue(apps.size >= 6)
        assertEquals(apps.size, apps.map { it.id }.distinct().size)
        assertEquals(apps.size, apps.map { it.packageName }.distinct().size)
        apps.forEach { app ->
            assertTrue("id", app.id.isNotBlank())
            assertTrue("name", app.name.isNotBlank())
            assertTrue("package", app.packageName.contains('.'))
            assertTrue("link", app.deepLink.isNotBlank())
            assertTrue("category", app.category in AppCategory.entries)
        }
    }

    @Test
    fun `store fallback is a market launch link for the package`() {
        AppCatalog.apps.forEach { app ->
            assertEquals("market://launch?id=${app.packageName}", app.marketLaunchLink)
        }
    }

    @Test
    fun `links use the schemes expected by Android TV launchers`() {
        val byId = AppCatalog.apps.associateBy { it.id }
        assertEquals("https://www.youtube.com", byId.getValue("youtube").deepLink)
        assertEquals("netflix://", byId.getValue("netflix").deepLink)
        assertEquals("https://app.primevideo.com", byId.getValue("prime_video").deepLink)
        assertEquals("https://www.disneyplus.com", byId.getValue("disney_plus").deepLink)
        assertEquals("plex://", byId.getValue("plex").deepLink)
        assertEquals("twitch://home", byId.getValue("twitch").deepLink)
    }

    @Test
    fun `every category has at least one app`() {
        AppCategory.entries.forEach { category ->
            assertTrue(category.label, AppCatalog.apps.any { it.category == category })
        }
    }
}
