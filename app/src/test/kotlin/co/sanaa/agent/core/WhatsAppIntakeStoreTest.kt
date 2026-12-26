package co.sanaa.agent.core

import android.app.Notification
import android.content.Context
import android.os.Bundle
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.modules.WhatsAppInbound
import co.sanaa.agent.modules.WhatsAppNotificationParser
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class WhatsAppIntakeStoreTest {
    @Test fun openingUnversionedIntakePreservesExistingReceipt() {
        val id = store().use { intake ->
            val receipt = intake.received(incoming(), "original", 1000)
            intake.writableDatabase.version = 0
            receipt
        }
        WhatsAppIntakeStore(ApplicationProvider.getApplicationContext<Context>()).use {
            assertEquals("RECEIVED", it.state(id))
            assertEquals(1, it.writableDatabase.version)
        }
    }

    @Test fun overlappingReadersAndWritersSharePoolAndClosingOneCannotCloseAnother() {
        val first = store()
        val second = WhatsAppIntakeStore(ApplicationProvider.getApplicationContext<Context>())
        try {
            assertSame(first.writableDatabase, second.writableDatabase)
            val id = first.received(incoming(), "overlap", 1000)
            first.close()
            first.close()
            second.disposition(id, "ANSWERED", "owner_replied", 2000)
            assertEquals("ANSWERED", second.state(id))
        } finally { first.close(); second.close() }
        WhatsAppIntakeStore(ApplicationProvider.getApplicationContext<Context>()).use {
            assertEquals(0, it.needsAttention())
        }
    }

    @Test fun concurrentNotificationAndDiagnosticOpensKeepEveryOriginalReceipt() {
        val anchor = store()
        val executor = java.util.concurrent.Executors.newFixedThreadPool(4)
        try {
            val tasks = (1..40).map { index -> executor.submit<String> {
                WhatsAppIntakeStore(ApplicationProvider.getApplicationContext<Context>()).use { intake ->
                    val id = intake.received(incoming(index.toLong()), "notice-$index", index.toLong())
                    intake.needsAttention()
                    id
                }
            } }
            val ids = tasks.map { it.get(30, java.util.concurrent.TimeUnit.SECONDS) }
            assertEquals(40, ids.distinct().size)
            assertEquals(40, anchor.needsAttention())
            ids.forEach { assertEquals("RECEIVED", anchor.state(it)) }
        } finally { executor.shutdownNow(); anchor.close() }
    }

    private fun store(): WhatsAppIntakeStore {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase("amara_whatsapp_intake.db")
        return WhatsAppIntakeStore(context)
    }
    private fun incoming(at: Long = 1000) = WhatsAppInbound("New buyer", "Photo", "New buyer", false,
        messageTimestamp=at, conversationIdentity="wa-origin:unknown-contact")
    @Test fun unfamiliarMediaIsSavedBeforeAdmissionAndSurvivesReopen() {
        val id = store().use { it.received(incoming(), "notice", 1000) }
        WhatsAppIntakeStore(ApplicationProvider.getApplicationContext<Context>()).use {
            assertEquals("RECEIVED", it.state(id)); assertEquals(1, it.needsAttention())
        }
    }
    @Test fun repeatedSnapshotCannotEraseQueueDispositionButSameWordsAtNewTimeAreNew() = store().use {
        val id=it.received(incoming(), "notice", 1000)
        it.disposition(id,"QUEUED","queue_accepted",1001)
        assertEquals(id,it.received(incoming(),"notice",2000))
        assertEquals("QUEUED",it.state(id))
        assertNotEquals(id,it.received(incoming(2000),"notice",2000))
    }
    @Test fun interruptedAdmissionIsRetainedWithoutSendingOrAssigningShop() = store().use {
        val id=it.received(incoming(),"notice",1000)
        assertEquals(0,it.reviewInterrupted(120999)); assertEquals(1,it.reviewInterrupted(121001))
        assertEquals("NEEDS_REVIEW",it.state(id)); assertEquals(1,it.needsAttention())
    }
    @Test fun policyHoldIsVisibleAndDoesNotClaimDelivery() = store().use {
        val id=it.received(incoming(),"notice",1000)
        it.disposition(id,"HELD_POLICY","group_listening_not_authorized",1001)
        assertEquals(1,it.needsAttention()); assertEquals("HELD_POLICY",it.state(id))
    }
    @Test fun summariesAndOwnerEchoesAreAccountedWithoutBecomingCustomerWork() = store().use {
        it.unparsed("summary",1000,"grouped_notification_snapshot",1000)
        it.unparsed("owner",1000,"owner_message_echo",1000)
        assertEquals(0,it.needsAttention())
        it.unparsed("unreadable",1000,"no_readable_incoming_message",1000)
        assertEquals(1,it.needsAttention())
    }
    @Test fun verifiedOutcomeAndUnresolvedReviewSurviveNotificationRescan() = store().use {
        val answered = it.received(incoming(), "notice", 1000)
        it.disposition(answered,"ANSWERED","owner_replied",1001)
        it.disposition(answered,"QUEUE_RECORDED","queue_deduped",2000)
        assertEquals("ANSWERED",it.state(answered))
        val review = it.received(incoming(3000),"notice",3000)
        it.disposition(review,"NEEDS_REVIEW","reply_preparation_failed",4000)
        it.disposition(review,"QUEUE_RECORDED","queue_deduped",5000)
        assertEquals("NEEDS_REVIEW",it.state(review))
    }
    @Test fun ownerArchivePreservesIdentityAndFreshOrAnsweredRecords() = store().use {
        val old=it.received(incoming(),"old",1000)
        val fresh=it.received(incoming(3000),"fresh",3000)
        val answered=it.received(incoming(1001),"answered",1001)
        it.disposition(answered,"ANSWERED","owner_replied",1002)
        assertEquals(1,it.archiveBefore(2000,4000))
        assertEquals("OWNER_ARCHIVED",it.state(old))
        assertEquals(old,it.received(incoming(),"old",5000))
        it.disposition(old,"NEEDS_REVIEW","rescan",5000)
        assertEquals("OWNER_ARCHIVED",it.state(old))
        assertEquals("RECEIVED",it.state(fresh))
        assertEquals("ANSWERED",it.state(answered))
        assertEquals(1,it.needsAttention())
        assertEquals(0,it.archiveBefore(2000,6000))
    }
    @Test fun groupContentIsNotPersistedBeforeListeningPermission() = store().use {
        val id=it.received(incoming().copy(isGroup=true,message="private group body"),"group",1000)
        it.readableDatabase.rawQuery("SELECT payload FROM intake WHERE id=?",arrayOf(id)).use { cursor ->
            assertTrue(cursor.moveToFirst());assertFalse(cursor.getString(0).contains("private group body"))
        }
    }
    @Test fun mixedStructuredSnapshotKeepsUnreadableEntryAlongsideReadableIncoming() {
        val readable=Bundle().apply { putCharSequence("sender","Buyer");putCharSequence("text","Is it available?");putLong("time",1000) }
        val unreadable=Bundle().apply { putCharSequence("sender","Second buyer");putLong("time",1001) }
        val owner=Bundle().apply { putCharSequence("text","Handled by owner");putLong("time",1002) }
        val notice=Notification().apply { extras=Bundle().apply {
            putCharSequence(Notification.EXTRA_TITLE,"Buyer")
            putCharSequence(Notification.EXTRA_TEXT,"Is it available?")
            putParcelableArray(Notification.EXTRA_MESSAGES,arrayOf(readable,unreadable,owner))
        } }
        assertEquals(1,WhatsAppNotificationParser.parseAll(notice).size)
        assertEquals(listOf("no_readable_incoming_message","owner_message_echo"),WhatsAppNotificationParser.discardedReasons(notice))
    }
}
