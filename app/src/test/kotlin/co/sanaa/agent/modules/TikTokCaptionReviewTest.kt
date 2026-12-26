package co.sanaa.agent.modules

import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class TikTokCaptionReviewTest {
    private val caption = "How do you store cotton thread?"
    private fun draft(quote:String, action:String="comment", relevance:Double=0.9) =
        JSONObject().put("action",action).put("relevance",relevance).put("evidence",quote)
    @Test fun currentQuoteAndDeliberateSkipNeedNoSecondRequest() = runBlocking {
        val review=TikTokCaptionReview()
        for (value in listOf(draft("cotton thread"),draft("","skip"))) {
            assertSame(value,review.check(value,caption,{error("unexpected check")}) { error("unexpected request") })
        }
        assertNull(review.observation)
    }
    @Test fun exactQuoteCanRecoverOnlyOncePerCycle() = runBlocking {
        val review=TikTokCaptionReview()
        val second=draft("cotton thread")
        assertSame(second,review.check(draft("from a different post"),caption,{true}) { second })
        assertEquals("caption_quote_matched",review.observation)
        assertFalse(review.held)
        assertNull(review.check(draft("from elsewhere"),caption,{true}) { error("second retry") })
        assertTrue(review.held)
    }
    @Test fun secondMismatchCannotCreateASkipOrComment() = runBlocking {
        for (bad in listOf("cotton","Cotton thread"," from elsewhere ","       a","")) {
            val review=TikTokCaptionReview()
            assertNull(review.check(draft(bad),caption,{true}) { draft(bad) })
            assertTrue(review.held)
            assertEquals("caption_quote_missing",review.observation)
        }
    }
    @Test fun priorityAndLowRelevancePreventExtraRequests() = runBlocking {
        val review=TikTokCaptionReview()
        assertNull(review.check(draft("unrelated"),caption,{false}) { error("priority") })
        assertNull(review.check(draft("unrelated",relevance=0.6),caption,{true}) { error("low relevance") })
        val skip=draft("","skip")
        assertSame(skip,review.check(draft("unrelated"),caption,{true}) { skip })
        assertEquals("caption_review_skipped",review.observation)
    }
    @Test fun onlyExplicitPreDispatchFailuresCanReportAComposerHold() {
        val hold="comment_composer_not_bound"
        assertEquals(hold,TikTokCaptionReview.holdCode("FAILED",hold))
        for (outcome in listOf("VERIFIED","UNCERTAIN","DISCOVERY_STALLED",null))
            assertNull(TikTokCaptionReview.holdCode(outcome,hold))
        assertNull(TikTokCaptionReview.holdCode("FAILED","comment_"+caption))
    }
    @Test fun interruptedReviewLeavesNoDraftAndOnlyFixedCodesCanBeExported() = runBlocking {
        val review=TikTokCaptionReview()
        assertTrue(runCatching { review.check(draft("not a match"),caption,{true}) { error("timeout") } }.isFailure)
        assertTrue(review.held)
        assertEquals("caption_review_interrupted",TikTokCaptionReview.reportCode(review.observation))
        assertNull(TikTokCaptionReview.reportCode("caption_review_" + caption))
        assertNull(TikTokCaptionReview.reportCode("arbitrary"))
        assertNull(TikTokCaptionReview.reportCode(null))
    }
}
