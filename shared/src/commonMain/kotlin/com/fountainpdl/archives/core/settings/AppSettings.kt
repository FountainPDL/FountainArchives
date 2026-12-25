package com.fountainpdl.archives.core.settings

import com.fountainpdl.archives.core.storage.ListingOptions
import com.fountainpdl.archives.core.storage.SortField

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark"),
    AMOLED("AMOLED");

    fun isDark(systemDark: Boolean): Boolean = when (this) {
        SYSTEM -> systemDark
        LIGHT -> false
        DARK, AMOLED -> true
    }
}

enum class Accent(val label: String) {
    VIOLET("Violet"),
    MAGENTA("Magenta"),
    BLUE("Blue"),
    TEAL("Teal"),
    AMBER("Amber"),
}

enum class ViewMode(val label: String) {
    LIST("List"),
    COMPACT("Compact"),
    GRID("Grid"),
}

enum class DashboardSection(val label: String) {
    STORAGE("Storage"),
    CATEGORIES("Categories"),
    QUICK_ACCESS("Quick access"),
    FAVORITES("Favourites"),
    RECENT("Recently opened"),
    ADDED_FOLDERS("Added folders"),
}

data class DashboardEntry(val section: DashboardSection, val visible: Boolean = true)

private fun defaultDashboard() = DashboardSection.entries.map { DashboardEntry(it) }

data class AppSettings(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val accent: Accent = Accent.VIOLET,
    val viewMode: ViewMode = ViewMode.LIST,
    val listing: ListingOptions = ListingOptions(),
    val showExtensions: Boolean = true,
    val showThumbnails: Boolean = true,
    /** Open files in the built-in viewers. When off, files go to other apps. */
    val openInApp: Boolean = true,
    val dashboard: List<DashboardEntry> = defaultDashboard(),
) {
    fun moveDashboardSection(section: DashboardSection, offset: Int): AppSettings {
        val from = dashboard.indexOfFirst { it.section == section }
        if (from < 0) return this
        val to = (from + offset).coerceIn(0, dashboard.lastIndex)
        if (to == from) return this
        val reordered = dashboard.toMutableList()
        reordered.add(to, reordered.removeAt(from))
        return copy(dashboard = reordered)
    }

    fun setDashboardVisible(section: DashboardSection, visible: Boolean): AppSettings =
        copy(dashboard = dashboard.map { if (it.section == section) it.copy(visible = visible) else it })

    fun encode(): Map<String, String> = mapOf(
        "theme" to theme.name,
        "accent" to accent.name,
        "viewMode" to viewMode.name,
        "sortField" to listing.sortField.name,
        "ascending" to listing.ascending.toString(),
        "foldersFirst" to listing.foldersFirst.toString(),
        "showHidden" to listing.showHidden.toString(),
        "showExtensions" to showExtensions.toString(),
        "showThumbnails" to showThumbnails.toString(),
        "openInApp" to openInApp.toString(),
        // "-" marks a hidden section.
        "dashboard" to dashboard.joinToString(",") { (if (it.visible) "" else "-") + it.section.name },
    )

    companion object {
        /** Missing or unrecognised values fall back to defaults, so old or damaged data still loads. */
        fun decode(values: Map<String, String>): AppSettings {
            val defaults = AppSettings()
            fun flag(key: String, fallback: Boolean) = values[key]?.toBooleanStrictOrNull() ?: fallback
            return AppSettings(
                theme = enumOr(values["theme"], defaults.theme),
                accent = enumOr(values["accent"], defaults.accent),
                viewMode = enumOr(values["viewMode"], defaults.viewMode),
                listing = ListingOptions(
                    sortField = enumOr<SortField>(values["sortField"], defaults.listing.sortField),
                    ascending = flag("ascending", defaults.listing.ascending),
                    foldersFirst = flag("foldersFirst", defaults.listing.foldersFirst),
                    showHidden = flag("showHidden", defaults.listing.showHidden),
                ),
                showExtensions = flag("showExtensions", defaults.showExtensions),
                showThumbnails = flag("showThumbnails", defaults.showThumbnails),
                openInApp = flag("openInApp", defaults.openInApp),
                dashboard = decodeDashboard(values["dashboard"]),
            )
        }

        private fun decodeDashboard(text: String?): List<DashboardEntry> {
            val saved = text.orEmpty().split(',').mapNotNull { token ->
                val name = token.removePrefix("-")
                DashboardSection.entries.firstOrNull { it.name == name }
                    ?.let { DashboardEntry(it, visible = !token.startsWith("-")) }
            }.distinctBy { it.section }
            // Sections added in later versions go after their default predecessor.
            val merged = saved.toMutableList()
            defaultDashboard().forEachIndexed { index, entry ->
                if (merged.none { it.section == entry.section }) {
                    val previous = DashboardSection.entries.getOrNull(index - 1)
                    val position = merged.indexOfFirst { it.section == previous } + 1
                    merged.add(position, entry)
                }
            }
            return merged
        }

        private inline fun <reified T : Enum<T>> enumOr(name: String?, fallback: T): T =
            enumValues<T>().firstOrNull { it.name == name } ?: fallback
    }
}

interface SettingsStore {
    fun load(): AppSettings

    fun save(settings: AppSettings)
}
