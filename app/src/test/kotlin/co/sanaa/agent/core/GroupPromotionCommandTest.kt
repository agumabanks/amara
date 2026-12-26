package co.sanaa.agent.core

import org.junit.Assert.*
import org.junit.Test

class GroupPromotionCommandTest {
    @Test fun resetAndPostAllUsesSavedIntervalsByDefault() {
        assertEquals(GroupPromotionCommand.Request(true), GroupPromotionCommand.parse("Reset now and post in all the allowed groups"))
        assertEquals(GroupPromotionCommand.Request(false), GroupPromotionCommand.parse("Please post ads to all approved WhatsApp groups now."))
    }
    @Test fun explicitOwnerIntervalIsParsedExactly() {
        assertEquals(GroupPromotionCommand.Request(false,30), GroupPromotionCommand.parse("Post to all allowed groups every 30 minutes"))
        assertEquals(GroupPromotionCommand.Request(true,120), GroupPromotionCommand.parse("Reset group promotions and post to all enabled groups every 2 hours"))
    }
    @Test fun questionsNegationsUnboundedIntervalsAndExtraActionsDoNotAuthorize() {
        for(text in listOf("Don't post to all allowed groups", "Can you post to all allowed groups?",
            "Post to all groups", "Post to all allowed groups every 0 minutes", "Post to all allowed groups every 9 minutes",
            "Post to all allowed groups every 100000000000000 days", "Post to all allowed groups and delete their history"))
            assertNull(text,GroupPromotionCommand.parse(text))
    }
}
