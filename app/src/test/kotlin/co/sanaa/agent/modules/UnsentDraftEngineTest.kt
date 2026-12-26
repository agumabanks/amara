package co.sanaa.agent.modules

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.actions.AccessibilityActions
import co.sanaa.agent.actions.WhatsAppChatContext
import co.sanaa.agent.api.GroqClient
import co.sanaa.agent.core.*
import co.sanaa.agent.notifications.NotificationReporter
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Exercises processMessage through durable revision. The synthetic surface
 * intentionally denies the final origin check: no native send is simulated. */
@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class UnsentDraftEngineTest {
    private val context=ApplicationProvider.getApplicationContext<Context>()
    @Before fun reset() {
        context.databaseList().forEach { context.deleteDatabase(it) }
        OwnerPower(context).setOn(true)
    }
    private fun runCase(change:String,expectRevision:Boolean) = runBlocking {
        val config=SecureConfig(context,useEncryptedPrefs=false).apply {
            whatsAppAutomationEnabled=true;whatsAppInboundEnabled=true
        }
        val store=ContactDirectoryStore(context)
        val directory=ContactDirectory(store)
        val entry=directory.upsert(DirectoryEntry("synthetic-id","Synthetic buyer",null,emptySet(),false,
            EntrySource.OWNER_CREATED,1L,Ambiguity.UNIQUE,Classification.UNKNOWN,CommercialConsent.UNKNOWN,
            ContactDirectoryStore.operationsForLevel(ContactPermission.REPLY),null,null))
        ContactDirectoryProvider.instance=directory
        val memory=AmaraMemory(context);val chats=ChatStore(context);val drafts=WhatsAppReplyStore(context)
        val original=JSONObject().put("messages",org.json.JSONArray().put("Old unposted answer"))
            .put("draft_context_hash","previous-context")
        drafts.bind("12:34:inquiry",original)
        var shop=TerminalShopIdentity(12,34,"Synthetic shop",Long.MAX_VALUE,"")
        val incoming="What is the delivery policy?"
        val initial=WhatsAppChatContext(entry.displayName,listOf(incoming),false,null,
            latestMessageText=incoming,latestMessageOutgoing=false,latestMessageComplete=true,threadEvidence="thread-one")
        var reads=0
        val surface=object:WhatsAppReplyOriginSurface {
            override suspend fun open(identity:String,target:String,incoming:String)=true
            override fun verified(target:String,incoming:String)=false
            override suspend fun read(target:String,incoming:String):WhatsAppChatContext? {
                reads++
                if(reads==2) {
                    when(change) {
                        "owner_stop" -> OwnerPower(context).setOn(false)
                        "permission" -> directory.upsert(entry.copy(permissions=emptyMap(),revocationEvidence="Synthetic revocation"))
                        "shop" -> shop=TerminalShopIdentity(56,78,"Other shop",Long.MAX_VALUE,"")
                        "effect" -> memory.upsertSideEffectTransaction(SideEffectTransaction(
                            "human-reply:Previous name:12:34:inquiry:draft",CapabilityIds.REPLY_WHATSAPP,
                            "Previous name","hash",null,SideEffectState.UNCERTAIN,100,100,"synthetic"))
                    }
                    if(change=="owner_answer")return initial.copy(alreadyAnswered=true)
                    if(change=="new_incoming")return initial.copy(latestMessageText="Actually two items",threadEvidence="thread-two")
                    if(change=="missing_screen")return null
                }
                return initial
            }
        }
        try {
            val engine=HumanConversationEngine(config,GroqClient(config),memory,chats,AccessibilityActions(context),
                SideEffectRunner(SideEffectLedger.from(memory)),NotificationReporter(context),replyDrafts=drafts,
                commerceReply={ _,_-> "Delivery cost needs confirmation for your destination." },
                shopIdentity={shop},originSurface=surface)
            val result=engine.processMessage(entry.displayName,"Buyer",incoming,false,
                inboundWorkKey="inquiry",conversationIdentity=entry.id,expectedShopScope="12:34",
                originRouteFromScreen=true,originalMessageAt=1000)
            assertEquals("reads for "+change,2,reads)
            val revised=drafts.get("12:34:inquiry")!!.optString("draft_context_hash")!="previous-context"
            assertEquals("revision for "+change,expectRevision,revised)
            val archiveExists=drafts.readableDatabase.rawQuery(
                "SELECT COUNT(*) FROM sqlite_master WHERE type='table' AND name='draft_revisions'",null).use {
                it.moveToFirst();it.getInt(0)>0
            }
            val archiveCount=if(archiveExists) drafts.readableDatabase.rawQuery(
                "SELECT COUNT(*) FROM draft_revisions",null).use { it.moveToFirst();it.getInt(0) } else 0
            assertEquals(if(expectRevision)1 else 0,archiveCount)
            if(expectRevision) {
                assertTrue(result is ReplyResult.Failed)
                drafts.readableDatabase.rawQuery("SELECT payload FROM draft_revisions",null).use {
                    assertTrue(it.moveToFirst());assertEquals(original.toString(),it.getString(0))
                }
            } else {
                assertTrue("result for "+change+": "+result,result is ReplyResult.Escalate)
                assertEquals(original.toString(),drafts.get("12:34:inquiry").toString())
            }
            assertEquals(if(change=="effect")1 else 0,memory.allSideEffectTransactions().size)
        } finally {
            ContactDirectoryProvider.instance=null
            drafts.close();chats.close();memory.close();store.close()
        }
    }
    @Test fun freshUnsentContextRevisesAndArchivesWithoutCreatingAnEffect()=runCase("none",true)
    @Test fun ownerReplyDuringPreparationKeepsOriginal()=runCase("owner_answer",false)
    @Test fun newBuyerTurnDuringPreparationKeepsOriginal()=runCase("new_incoming",false)
    @Test fun ownerStopDuringPreparationKeepsOriginal()=runCase("owner_stop",false)
    @Test fun revokedPermissionDuringPreparationKeepsOriginal()=runCase("permission",false)
    @Test fun changedShopDuringPreparationKeepsOriginal()=runCase("shop",false)
    @Test fun renamedPriorEffectDuringPreparationKeepsOriginal()=runCase("effect",false)
    @Test fun missingFreshScreenKeepsOriginal()=runCase("missing_screen",false)
}
