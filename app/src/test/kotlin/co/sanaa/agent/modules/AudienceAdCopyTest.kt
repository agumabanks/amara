package co.sanaa.agent.modules

import co.sanaa.agent.api.SokoListing
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class AudienceAdCopyTest {
    private fun item(title: String, description: String="")=SokoListing("x",title,description,10000,"",1,0,null,"https://soko24.co/image.jpg",JSONObject().put("slug","item"))
    @Test fun differentBuyersGetRelevantQuestionsWithoutInventedBenefits() {
        val receipt=AudienceAdCopy.angle(item("Custom receipt books"))
        val ink=AudienceAdCopy.angle(item("Stamp ink refill"))
        assertTrue(receipt.opening.contains("receipt"))
        assertTrue(receipt.question.contains("business details"))
        assertTrue(ink.question.contains("stamp model"))
        assertFalse(ink.opening.contains("fits all"))
        assertNotEquals(receipt,ink)
    }
    @Test fun evidenceExcludesUnsupportedTrustAndUrgencyClaims() {
        assertEquals("Blue fabric.",AudienceAdCopy.fact(item("Chair","The best chair, trusted by everyone. Blue fabric.")))
        assertEquals("",AudienceAdCopy.fact(item("Chair","Guaranteed to cure back pain.")))
        assertEquals("",AudienceAdCopy.fact(item("Chair")))
    }
    @Test fun unknownOfferDoesNotAcquireInventedAudienceOrExperience() {
        val angle=AudienceAdCopy.angle(item("Model Q accessory"))
        assertTrue(angle.question.isNotBlank())
        assertFalse(angle.opening.contains("discount",true))
        assertFalse(angle.opening.contains("guarantee",true))
        assertFalse(angle.opening.contains("I use"))
        assertFalse(angle.opening.contains("parents"))
    }
    @Test fun selfInkingStampWithBlackInkIsNotAnInkRefillAdvert() {
        val stamp=AudienceAdCopy.angle(item("Self-Inking Stamp - COPY - Black Ink"))
        assertFalse(stamp.opening.contains("getting faint"))
        assertFalse(stamp.question.contains("ink colour"))
        assertTrue(stamp.question.contains("stamp"))
        assertTrue(AudienceAdCopy.angle(item("Stamp ink refill")).question.contains("ink colour"))
    }
    @Test fun socialFactDoesNotRepeatTitleOrCopyCatalogueHype() {
        val title="Self-Inking Stamp - COPY - Black Ink"
        assertEquals("Pre-inked COPY stamp in black ink.",AudienceAdCopy.fact(item(title,"$title Pre-inked COPY stamp in black ink.")))
        assertEquals("Black ink.",AudienceAdCopy.fact(item("Stamp","Picture this: transform your paperwork. Black ink.")))
        assertEquals("",AudienceAdCopy.fact(item("Stamp","Stamp.")))
    }

    @Test fun actualGiftSetCaptionDoesNotLoseItsSubjectAfterTitleRemoval() {
        val title="Bamboo Gift Set MB03"
        assertEquals("",AudienceAdCopy.fact(item(title,"$title should keep your brand visible long after the event or meeting ends.")))
        assertEquals("Bamboo finish.",AudienceAdCopy.fact(item(title,"$title is a gift for clients. Bamboo finish.")))
        assertEquals("",AudienceAdCopy.fact(item(title,"should keep your brand visible.")))
    }
    @Test fun giftSetQuestionIsRelevantEvenWhenCatalogueLabelsItAsService() {
        val listing=item("Bamboo Gift Set MB03").copy(raw=JSONObject().put("offering_type","SERVICE"))
        val angle=AudienceAdCopy.angle(listing)
        assertTrue(angle.opening.contains("gift"));assertTrue(angle.question.contains("sets"))
        assertFalse(angle.question.contains("brief"));assertFalse(angle.opening.contains("guarantee"))
    }
    @Test fun titlePrefixCannotStripPartOfAnotherWord() {
        assertEquals("Stamping documents keeps records clear.",AudienceAdCopy.fact(item("Stamp","Stamping documents keeps records clear.")))
    }

    @Test fun faqOnlyCatalogueCannotSupplyAnAdFact() {
        assertEquals("",AudienceAdCopy.catalogueBody("<h2>FAQs</h2><p>Do you help with sizing before production?</p><p>Yes, ask us.</p>"))
        assertEquals("",AudienceAdCopy.catalogueBody("Frequently asked questions. Do you write from scratch?"))
    }
    @Test fun factsBeforeFaqAreKeptAndQuestionsAreExcluded() {
        assertEquals("Blue ink.",AudienceAdCopy.catalogueBody("<p>Blue ink.</p><h2>FAQ</h2><p>Do you deliver?</p>"))
        val listing=co.sanaa.agent.api.SokoListing("1","Office chair","Do you need a chair? Blue fabric.",120000,"Furniture",1,0,1,"https://soko24.co/chair.jpg",org.json.JSONObject())
        assertEquals("Blue fabric.",AudienceAdCopy.fact(listing))
    }
}
