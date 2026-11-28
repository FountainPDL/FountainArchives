package com.fountainpdl.archives.core

import com.fountainpdl.archives.core.settings.Accent
import com.fountainpdl.archives.core.settings.AppSettings
import com.fountainpdl.archives.core.settings.DashboardSection
import com.fountainpdl.archives.core.settings.ThemeMode
import com.fountainpdl.archives.core.settings.ViewMode
import com.fountainpdl.archives.core.storage.ListingOptions
import com.fountainpdl.archives.core.storage.SortField
import kotlin.test.Test
import kotlin.test.assertEquals

class AppSettingsTest {
    @Test
    fun survivesRoundTrip() {
        val settings = AppSettings(
            theme = ThemeMode.AMOLED,
            accent = Accent.TEAL,
            viewMode = ViewMode.GRID,
            listing = ListingOptions(SortField.SIZE, ascending = false, foldersFirst = false, showHidden = true),
            showExtensions = false,
        ).moveDashboardSection(DashboardSection.ADDED_FOLDERS, -2)
            .setDashboardVisible(DashboardSection.STORAGE, false)
        assertEquals(settings, AppSettings.decode(settings.encode()))
    }

    @Test
    fun damagedValuesFallBackToDefaults() {
        val decoded = AppSettings.decode(mapOf("theme" to "PLAID", "ascending" to "maybe", "dashboard" to "x,,-"))
        assertEquals(AppSettings(), decoded)
    }

    @Test
    fun appendsSectionsMissingFromSavedData() {
        val decoded = AppSettings.decode(mapOf("dashboard" to "-QUICK_ACCESS,QUICK_ACCESS"))
        assertEquals(
            listOf(DashboardSection.QUICK_ACCESS, DashboardSection.STORAGE, DashboardSection.ADDED_FOLDERS),
            decoded.dashboard.map { it.section },
        )
        assertEquals(false, decoded.dashboard.first().visible)
    }

    @Test
    fun movingPastTheEndChangesNothing() {
        val settings = AppSettings()
        assertEquals(settings, settings.moveDashboardSection(DashboardSection.STORAGE, -1))
    }
}
