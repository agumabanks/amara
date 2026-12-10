package co.sanaa.agent.modules

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Older SQLiteOpenHelper is not AutoCloseable; helpers must implement it themselves. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class LegacyDatabaseClosingTest {
    @Test fun allAmaraDatabaseHelpersAreCloseableOnOlderAndroid() {
        val helpers=listOf(
            ConversationKnowledge::class.java,WhatsAppReplyStore::class.java,TikTokCommentInbox::class.java,
            co.sanaa.agent.core.CommitmentStore::class.java,co.sanaa.agent.core.ChatStore::class.java,
            co.sanaa.agent.core.ContactDirectoryStore::class.java,co.sanaa.agent.core.AmaraMemory::class.java,
            co.sanaa.agent.core.ModuleActivityStore::class.java,co.sanaa.agent.core.growth.GrowthStore::class.java,
            co.sanaa.agent.core.social.TikTokSocialStore::class.java,co.sanaa.agent.core.knowledge.LearningDatabase::class.java,
            co.sanaa.agent.core.market.MarketDatabase::class.java,co.sanaa.agent.core.work.SafetyGovernor::class.java,
            co.sanaa.agent.core.work.WorkQueue::class.java,co.sanaa.agent.core.work.AgentEventOutbox::class.java,
            co.sanaa.agent.core.work.HealthSnapshotOutbox::class.java,co.sanaa.agent.core.shorts.ShortsQueue::class.java,
        )
        for(helper in helpers) assertTrue(helper.simpleName,java.io.Closeable::class.java.isAssignableFrom(helper))
    }
}
