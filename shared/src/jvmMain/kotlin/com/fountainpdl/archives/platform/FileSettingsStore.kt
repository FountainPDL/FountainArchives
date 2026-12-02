package com.fountainpdl.archives.platform

import com.fountainpdl.archives.core.library.Library
import com.fountainpdl.archives.core.library.LibraryStore
import com.fountainpdl.archives.core.settings.AppSettings
import com.fountainpdl.archives.core.settings.SettingsStore
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Properties

/** Desktop settings in a properties file. */
class FileSettingsStore(private val file: File) : SettingsStore {
    override fun load(): AppSettings = AppSettings.decode(readProperties(file))

    override fun save(settings: AppSettings) = writeProperties(file, settings.encode())
}

/** Desktop favourites and history in a properties file. */
class FileLibraryStore(private val file: File) : LibraryStore {
    override fun load(): Library = Library.decode(readProperties(file))

    override fun save(library: Library) = writeProperties(file, library.encode())
}

private fun readProperties(file: File): Map<String, String> {
    val properties = Properties()
    try {
        if (file.isFile) file.inputStream().use(properties::load)
    } catch (_: IOException) {
        return emptyMap()
    } catch (_: IllegalArgumentException) {
        return emptyMap()
    }
    return properties.stringPropertyNames().associateWith { properties.getProperty(it) }
}

/** Replaces the file through a temporary file, so a failed write cannot truncate it. */
private fun writeProperties(file: File, values: Map<String, String>) {
    try {
        val directory = file.absoluteFile.parentFile
        directory.mkdirs()
        val temporary = File.createTempFile("write", ".tmp", directory)
        val properties = Properties().apply { putAll(values) }
        temporary.outputStream().use { properties.store(it, "Fountain Archives") }
        Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
    } catch (error: IOException) {
        // The change still applies for this session.
        System.err.println("Could not save ${file.name}: ${error.message}")
    }
}
