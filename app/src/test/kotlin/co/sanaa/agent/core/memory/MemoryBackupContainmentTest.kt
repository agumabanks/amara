package co.sanaa.agent.core.memory

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.api.BackendSync
import co.sanaa.agent.core.ChatStore
import co.sanaa.agent.core.SecureConfig
import co.sanaa.agent.core.knowledge.LearningDatabase
import co.sanaa.agent.core.knowledge.LearningLoop
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class MemoryBackupContainmentTest {
    @Test fun enabledLegacyTransfersNeitherUploadNorImportNorClaimSuccess() = runBlocking {
        val c = ApplicationProvider.getApplicationContext<Context>()
        val config = SecureConfig(c, useEncryptedPrefs = false)
        MockWebServer().use { server ->
            server.start()
            config.backendUrl = server.url("/").toString()
            config.memoryBackupEnabled = true
            config.lastMemoryBackupAt = 1234
            ChatStore(c).use { chats ->
                LearningDatabase(c).use { db ->
                    val loop = LearningLoop(c, db)
                    loop.recordPattern("TIMING_V2", "LOCAL@10", "Local retained evidence", 0.8)
                    val before = loop.exportMemory().toString()
                    val manager = MemoryBackupManager(config, BackendSync(c, config), chats, loop)
                    val backup = manager.backupNow()
                    val restore = manager.restoreLatest()
                    for (result in listOf(backup, restore)) {
                        assertFalse(result.success)
                        assertEquals(0, result.mergedItems)
                        assertTrue(result.message.contains("paused"))
                        assertFalse(result.message.contains("Encrypted"))
                    }
                    assertEquals(0, server.requestCount)
                    assertEquals(1234L, config.lastMemoryBackupAt)
                    assertEquals(before, loop.exportMemory().toString())
                }
            }
        }
    }
    @Test fun disabledBackupKeepsExistingOffStatus() = runBlocking {
        val c = ApplicationProvider.getApplicationContext<Context>()
        val config = SecureConfig(c, useEncryptedPrefs = false)
        config.memoryBackupEnabled = false
        ChatStore(c).use { chats -> LearningDatabase(c).use { db ->
            val manager = MemoryBackupManager(config, BackendSync(c, config), chats, LearningLoop(c, db))
            assertEquals("Cloud memory backup is off", manager.backupNow().message)
            assertEquals("Cloud memory backup is off", manager.restoreLatest().message)
        } }
    }
}
