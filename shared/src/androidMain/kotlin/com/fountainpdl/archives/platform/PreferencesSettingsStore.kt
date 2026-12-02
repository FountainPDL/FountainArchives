package com.fountainpdl.archives.platform

import android.content.Context
import com.fountainpdl.archives.core.library.Library
import com.fountainpdl.archives.core.library.LibraryStore
import com.fountainpdl.archives.core.settings.AppSettings
import com.fountainpdl.archives.core.settings.SettingsStore

class PreferencesSettingsStore(context: Context) : SettingsStore {
    private val preferences = StringPreferences(context, "settings")

    override fun load(): AppSettings = AppSettings.decode(preferences.read())

    override fun save(settings: AppSettings) = preferences.write(settings.encode())
}

class PreferencesLibraryStore(context: Context) : LibraryStore {
    private val preferences = StringPreferences(context, "library")

    override fun load(): Library = Library.decode(preferences.read())

    override fun save(library: Library) = preferences.write(library.encode())
}

private class StringPreferences(context: Context, name: String) {
    private val preferences = context.applicationContext.getSharedPreferences(name, Context.MODE_PRIVATE)

    fun read(): Map<String, String> =
        preferences.all.mapNotNull { (key, value) -> (value as? String)?.let { key to it } }.toMap()

    fun write(values: Map<String, String>) {
        val editor = preferences.edit()
        values.forEach { (key, value) -> editor.putString(key, value) }
        editor.apply()
    }
}
