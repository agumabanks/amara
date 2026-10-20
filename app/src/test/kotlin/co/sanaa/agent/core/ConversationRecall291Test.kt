package co.sanaa.agent.core

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class ConversationRecall291Test {
    @Test fun retryingAScreenObservedIncomingCannotInflateItsOwnContext() {
        val key="291:8:wa-origin:screen-clock"
        ChatStore(ApplicationProvider.getApplicationContext()).use { store ->
            for(now in listOf(1000L,2000L,3000L))store.storeMessage(key,"Synthetic person","received","New visible incoming",
                originalAt=co.sanaa.agent.modules.HumanConversationEngine.incomingMemoryAt(0,900,now))
            assertEquals(1,store.eventCount(key))
            assertEquals(1,store.getRecentTurns(key).size)
            assertEquals(900L,store.getRecentTurns(key).single().timestamp)
        }
    }
    @Test fun knownOriginTimeTakesPrecedenceOverScreenObservation() {
        assertEquals(500L,co.sanaa.agent.modules.HumanConversationEngine.incomingMemoryAt(500,900,1000))
        assertEquals(1000L,co.sanaa.agent.modules.HumanConversationEngine.incomingMemoryAt(0,0,1000))
    }
    @Test fun midThreadCorrectionSurvivesHundredsOfMatchingTurnsAndRestart() {
        val key="291:1:wa-origin:correction"
        ChatStore(ApplicationProvider.getApplicationContext()).use { store ->
            for(i in 1..150) store.storeMessage(key,"Customer","received",when(i) {
                1 -> "Original request: blue scarf, pickup Friday"
                90 -> "Correction: blue scarf must be green instead, pickup Monday"
                else -> "Scarf discussion turn $i"
            },originalAt=i*60_000L)
        }
        ChatStore(ApplicationProvider.getApplicationContext()).use { store ->
            val recent=store.getRecentTurns(key,16)
            val before=store.eventCount(key)
            val recall=store.recallOlderEvidence(key,"Original blue scarf request",recent)
            assertTrue(recall.contains("Original request: blue scarf"))
            assertTrue(recall.contains("must be green instead"))
            assertTrue(recall.indexOf("Original request")<recall.indexOf("Correction:"))
            assertEquals(before,store.eventCount(key))
        }
    }
    @Test fun latestTopicIsNotDisplacedByAWordyStaleSummary() {
        val key="291:1:wa-origin:topic"
        ChatStore(ApplicationProvider.getApplicationContext()).use { store ->
            store.storeMessage(key,"Customer","received","Engraving reference is ART-ALPHA",originalAt=1)
            repeat(25) { store.storeMessage(key,"Customer","received","Routine note $it",originalAt=10L+it) }
            store.storeMessage(key,"Customer","received","Please use the engraving reference",originalAt=100)
            val recall=store.recallOlderEvidence(key,"Earlier curtains furniture pricing delivery packaging location budget warranty discussion",store.getRecentTurns(key,16))
            assertTrue(recall.contains("ART-ALPHA"))
        }
    }
    @Test fun correctionRecallStaysScopedAndBoundsTheWholeSection() {
        val key="291:1:wa-origin:scoped"
        ChatStore(ApplicationProvider.getApplicationContext()).use { store ->
            store.storeMessage(key,"Customer","received","Correction: scarf green "+"detail ".repeat(300),originalAt=1)
            store.storeMessage("291:2:wa-origin:scoped","Other","received","Correction: scarf PRIVATE-OTHER-SHOP",originalAt=2)
            repeat(20) { store.storeMessage(key,"Customer","received","Scarf turn $it",originalAt=10L+it) }
            val recall=store.recallOlderEvidence(key,"Scarf",store.getRecentTurns(key,16),500)
            assertTrue(recall.length<=500)
            assertFalse(recall.contains("PRIVATE-OTHER-SHOP"))
        }
    }
}
