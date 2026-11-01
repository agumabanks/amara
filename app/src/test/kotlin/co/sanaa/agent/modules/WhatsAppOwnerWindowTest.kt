package co.sanaa.agent.modules

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.actions.AccessibilityActions
import co.sanaa.agent.actions.WhatsAppChatContext
import co.sanaa.agent.api.GroqClient
import co.sanaa.agent.core.*
import co.sanaa.agent.notifications.NotificationReporter
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class WhatsAppOwnerWindowTest {
    @Test fun ownerAnswerDuringWindowSuppressesPreparedGreetingWithoutCreatingSendEffect() = checkWindow(true)
    @Test fun greetingWithoutModelKeyOrCatalogueStillWaitsAndHonorsOwnerAnswer() = checkWindow(false)

    private fun checkWindow(modelAvailable:Boolean) = runBlocking {
        val context=ApplicationProvider.getApplicationContext<Context>()
        context.databaseList().forEach { context.deleteDatabase(it) }
        OwnerPower(context).setOn(true)
        val config=SecureConfig(context,useEncryptedPrefs=false).apply {
            groqApiKey=if(modelAvailable)"synthetic-key" else "";groqApiKey2="";groqApiKeys=""
            whatsAppAutomationEnabled=true;whatsAppInboundEnabled=true
        }
        val store=ContactDirectoryStore(context)
        val directory=ContactDirectory(store)
        val entry=directory.upsert(DirectoryEntry("window-test","Synthetic buyer",null,emptySet(),false,
            EntrySource.OWNER_CREATED,1L,Ambiguity.UNIQUE,Classification.UNKNOWN,CommercialConsent.UNKNOWN,
            ContactDirectoryStore.operationsForLevel(ContactPermission.REPLY),null,null))
        ContactDirectoryProvider.instance=directory
        val memory=AmaraMemory(context);val chats=ChatStore(context)
        var waiting=false
        var lastReadAt=0L
        val initial=WhatsAppChatContext(entry.displayName,listOf("Hello"),false,null,
            latestMessageText="Hello",latestMessageOutgoing=false,latestMessageComplete=true,threadEvidence="greeting")
        val surface=object:WhatsAppReplyOriginSurface {
            override suspend fun open(identity:String,target:String,incoming:String)=true
            override fun verified(target:String,incoming:String)=true
            override suspend fun read(target:String,incoming:String):WhatsAppChatContext {
                lastReadAt=System.currentTimeMillis()
                return initial.copy(alreadyAnswered=waiting)
            }
        }
        try {
            val engine=HumanConversationEngine(config,GroqClient(config),memory,chats,AccessibilityActions(context),
                SideEffectRunner(SideEffectLedger.from(memory)),NotificationReporter(context),
                shopIdentity={TerminalShopIdentity(12,34,"Synthetic shop",Long.MAX_VALUE,"")},
                catalogue={error("A greeting must not depend on catalogue retrieval")},
                preparationObservation={_,stage,_->if(stage=="waiting_for_owner")waiting=true},originSurface=surface)
            val sendAt=System.currentTimeMillis()+2_000L
            val result=engine.processMessage(entry.displayName,"Buyer","Hello",inboundWorkKey="window-inbound",
                conversationIdentity=entry.id,expectedShopScope="12:34",originRouteFromScreen=true,
                originalMessageAt=System.currentTimeMillis(),ownerTakeoverAt=sendAt)
            assertTrue("Prepared reply should wait for the owner",waiting)
            assertTrue(lastReadAt>=sendAt)
            assertTrue(result.toString(),result is ReplyResult.AlreadyAnswered)
            assertTrue(memory.allSideEffectTransactions().isEmpty())
            assertFalse(chats.getRecentTurns("12:34:${entry.id}",40).any { it.direction=="sent" })
        } finally {
            ContactDirectoryProvider.instance=null
            chats.close();memory.close();store.close()
        }
    }
}
