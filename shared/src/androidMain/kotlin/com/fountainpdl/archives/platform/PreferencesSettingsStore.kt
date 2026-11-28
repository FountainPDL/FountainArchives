package com.fountainpdl.archives.platform

import android.content.Context
import com.fountainpdl.archives.core.settings.AppSettings
import com.fountainpdl.archives.core.settings.SettingsStore

class PreferencesSettingsStore(context: Context) : SettingsStore {
    private val preferences = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    override fun load(): AppSettings = AppSettings.decode(
        preferences.all.mapNotNull { (key, value) -> (value as? String)?.let { key to it } }.toMap(),
    )

    override fun save(settings: AppSettings) {
        val editor = preferences.edit()
        settings.encode().forEach { (key, value) -> editor.putString(key, value) }
        editor.apply()
    }
}
