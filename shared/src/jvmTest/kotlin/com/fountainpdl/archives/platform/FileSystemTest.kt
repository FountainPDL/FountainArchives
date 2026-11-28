package com.fountainpdl.archives.platform

import com.fountainpdl.archives.core.settings.AppSettings
import com.fountainpdl.archives.core.settings.ThemeMode
import com.fountainpdl.archives.core.storage.ListResult
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlinx.coroutines.runBlocking

class FileSystemTest {
    private val root: File = Files.createTempDirectory("fountain-test").toFile()

    @AfterTest
    fun cleanUp() {
        root.deleteRecursively()
    }

    @Test
    fun listsFilesAndFoldersWithDetails() = runBlocking {
        File(root, "folder").mkdir()
        File(root, "note.txt").writeText("hello")
        File(root, ".hidden").writeText("")

        val result = assertIs<ListResult.Success>(FileSystemLister.list(root.path))
        val byName = result.items.associateBy { it.name }

        assertEquals(setOf("folder", "note.txt", ".hidden"), byName.keys)
        assertEquals(true, byName.getValue("folder").isDirectory)
        assertEquals(null, byName.getValue("folder").sizeBytes)
        assertEquals(5L, byName.getValue("note.txt").sizeBytes)
        assertEquals(true, byName.getValue(".hidden").isHidden)
    }

    @Test
    fun reportsMissingFolderAndNonFolder() = runBlocking {
        assertEquals(ListResult.NotFound, FileSystemLister.list(File(root, "missing").path))
        val file = File(root, "a").apply { writeText("a") }
        assertIs<ListResult.Failed>(FileSystemLister.list(file.path))
        Unit
    }

    @Test
    fun settingsPersistAcrossStoreInstances() {
        val file = File(root, "config/settings.properties")
        assertEquals(AppSettings(), FileSettingsStore(file).load())
        val changed = AppSettings(theme = ThemeMode.DARK, showExtensions = false)
        FileSettingsStore(file).save(changed)
        FileSettingsStore(file).save(changed)
        assertEquals(changed, FileSettingsStore(file).load())
        assertEquals(listOf("settings.properties"), file.parentFile.list()?.toList())
    }
}
