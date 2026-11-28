package com.fountainpdl.archives.platform

import com.fountainpdl.archives.core.settings.AppSettings
import com.fountainpdl.archives.core.settings.SettingsStore
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Properties

/** Desktop settings in a properties file, replaced through a temporary file. */
class FileSettingsStore(private val file: File) : SettingsStore {
    override fun load(): AppSettings {
        val properties = Properties()
        try {
            if (file.isFile) file.inputStream().use(properties::load)
        } catch (_: IOException) {
            return AppSettings()
        } catch (_: IllegalArgumentException) {
            return AppSettings()
        }
        return AppSettings.decode(properties.stringPropertyNames().associateWith { properties.getProperty(it) })
    }

    override fun save(settings: AppSettings) {
        try {
            val directory = file.absoluteFile.parentFile
            directory.mkdirs()
            val temporary = File.createTempFile("settings", ".tmp", directory)
            val properties = Properties().apply { putAll(settings.encode()) }
            temporary.outputStream().use { properties.store(it, "Fountain Archives settings") }
            Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } catch (error: IOException) {
            // The choice still applies for this session.
            System.err.println("Settings could not be saved: ${error.message}")
        }
    }
}
