package com.lightningkite.kiteui

import androidx.compose.ui.test.ExperimentalTestApi
import com.lightningkite.kiteui.views.runKiteUiTest
import com.lightningkite.kiteui.views.showKiteUi
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

@OptIn(ExperimentalTestApi::class)
class PlatformStorageTest {
    @Test
    fun storesPerApp() = runKiteUiTest {
        showKiteUi {}
        assertNull(PlatformStorage.get("key"))
        PlatformStorage.set("key", "value")
        assertEquals("value", PlatformStorage.get("key"))
        PlatformStorage.remove("key")
        assertNull(PlatformStorage.get("key"))
    }

    // PersistentProperty stores whole JSON documents under descriptive keys.
    @Test
    fun storesLongKeysAndValues() = runKiteUiTest {
        showKiteUi {}
        val key = "k".repeat(200)
        val value = "v".repeat(100_000)
        PlatformStorage.set(key, value)
        assertEquals(value, PlatformStorage.get(key))
    }

    @Test
    fun survivesRestart() {
        val file = createTempDirectory().resolve("storage.json").toFile()
        JsonFileStorage(file).apply {
            set("kept", "value")
            set("removed", "value")
            remove("removed")
            save()
        }
        val restarted = JsonFileStorage(file)
        assertEquals("value", restarted.get("kept"))
        assertNull(restarted.get("removed"))
    }

    @Test
    fun savesInTheBackground() {
        val file = createTempDirectory().resolve("storage.json").toFile()
        JsonFileStorage(file).set("key", "value")
        val deadline = System.currentTimeMillis() + 5_000
        while (!file.exists() && System.currentTimeMillis() < deadline) Thread.sleep(10)
        assertEquals("value", JsonFileStorage(file).get("key"))
    }

    // Whichever thread's save failed, the next one must not take the change for saved.
    @Test
    fun aFailedSaveIsTriedAgain() {
        val folder = createTempDirectory().resolve("data").toFile()
        folder.writeText("in the way")
        val storage = JsonFileStorage(folder.resolve("storage.json"))
        storage.set("key", "value")
        repeat(3) { assertFails { storage.save() } }
        folder.delete()
        storage.save()
        assertEquals("value", JsonFileStorage(folder.resolve("storage.json")).get("key"))
    }

    @Test
    fun aChangeAfterAFailedSaveIsSavedInTheBackground() {
        val folder = createTempDirectory().resolve("data").toFile()
        folder.writeText("in the way")
        val storage = JsonFileStorage(folder.resolve("storage.json"))
        storage.set("one", "value")
        assertFails { storage.save() }
        folder.delete()
        storage.set("two", "value")
        val file = folder.resolve("storage.json")
        val deadline = System.currentTimeMillis() + 5_000
        while (!file.exists() && System.currentTimeMillis() < deadline) Thread.sleep(10)
        assertEquals("value", JsonFileStorage(file).get("one"))
        assertEquals("value", JsonFileStorage(file).get("two"))
    }

    @Test
    fun ensureOnDiskSavesBeforeReturning() = runKiteUiTest {
        showKiteUi {}
        PlatformStorage.set("key", "value", ensureOnDisk = true)
        val file = java.io.File(System.getProperty("kiteui.dataDirectory")).resolve("${PlatformStorage.appId}/storage.json")
        assertEquals("value", JsonFileStorage(file).get("key"))
    }

    @Test
    fun refusesToSwitchApps() = runKiteUiTest {
        showKiteUi {}
        assertFailsWith<IllegalStateException> { PlatformStorage.appId = "some-other-app" }
    }
}
