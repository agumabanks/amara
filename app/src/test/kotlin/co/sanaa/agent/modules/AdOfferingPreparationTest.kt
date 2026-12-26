package co.sanaa.agent.modules

import co.sanaa.agent.api.SokoListing
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class AdOfferingPreparationTest {
    @Test fun failedPhotoDownloadIsAReversibleRejectionAndOwnerCancellationStillStopsWork() = runBlocking {
        assertFalse(AdOfferingPreparation.photoReady { throw java.io.IOException("synthetic HTTP failure") })
        assertFalse(AdOfferingPreparation.photoReady { throw IllegalStateException("synthetic decode failure") })
        assertTrue(AdOfferingPreparation.photoReady { })
        try {
            AdOfferingPreparation.photoReady { throw CancellationException("Owner stopped") }
            fail("Cancellation must propagate")
        } catch (_: CancellationException) { }
    }
    private fun listing(id: String, title: String) = SokoListing(id, title, "", 1000, "", 1, 0, 0,
        "https://example.com/ad.jpg", JSONObject().put("slug", id))

    @Test fun threeMissingPhotosDoNotPreventTheNextUsableOfferingFromGettingAModelHeadline() = runBlocking {
        val rows = (1..3).map { listing("bad-$it", "Office Chair") } +
            listing("good", "Sanaa SACCO Management System - Complete Multi-Branch Loan & Savings Solution")
        val rejectedMedia = mutableListOf<String>()
        val modelCalls = mutableListOf<String>()
        val result = AdOfferingPreparation.choose(rows, select = { it.firstOrNull() },
            headline = { modelCalls += it.id; "SACCO Management System" }, rejected = { fail("No copy rejected") },
            mediaReady = { it.id == "good" }, mediaRejected = { rejectedMedia += it.id })
        assertEquals("good", result!!.listing.id)
        assertEquals(listOf("good"), modelCalls)
        assertEquals(listOf("bad-1", "bad-2", "bad-3"), rejectedMedia)
    }

    @Test fun allBadMediaRemainsBoundedWithoutSpendingAnyModelRequests() = runBlocking {
        var checks = 0
        var rejected = 0
        assertNull(AdOfferingPreparation.choose((1..20).map { listing("$it", "Office Chair") },
            select = { it.firstOrNull() }, headline = { error("Media must be usable first") }, rejected = {},
            mediaReady = { checks++; false }, mediaRejected = { rejected++ }))
        assertEquals(8, checks)
        assertEquals(8, rejected)
    }

    @Test fun fourMissingPhotoSetsAndTwoRejectedHeadlinesLeaveRoomForGroundedRecovery() = runBlocking {
        val unavailable = (1..4).map { listing("no-photo-$it", "Office Chair") }
        val noHeadline = (1..2).map { listing("no-headline-$it", "Unknown Catalogue Offering") }
        val recovery = listing("recovery", "Office Chair")
        val modelCalls = mutableListOf<String>()
        val result = AdOfferingPreparation.choose(
            unavailable + noHeadline + recovery,
            select = { it.firstOrNull() },
            headline = { modelCalls += it.id; throw AdHeadlineUnavailable() },
            rejected = {},
            mediaReady = { !it.id.startsWith("no-photo") },
        )
        assertEquals("recovery", result!!.listing.id)
        assertEquals("Office Chair", result.headline)
        assertEquals(noHeadline.map { it.id }, modelCalls)
    }

    @Test fun providerFailureStillFindsGroundedCopyWithoutFourthModelCall() = runBlocking {
        val unknown = (1..3).map { listing("$it", "An unfamiliar long catalogue title ".repeat(6)) }
        val cards = listing("cards", "Sanaa Smart Business Cards")
        val chair = listing("chair", "Office Chair")
        var attempts = 0
        var selections = 0
        val result = AdOfferingPreparation.choose(unknown + listOf(cards, chair),
            select = { rows -> selections++; if (selections <= 3) rows.first() else rows.lastOrNull() },
            headline = { attempts++; throw AdHeadlineUnavailable() }, rejected = {})
        assertEquals(3, attempts)
        assertEquals("chair", result!!.listing.id)
        assertEquals("Office Chair", result.headline)
    }

    @Test fun groundedFallbackStillHonorsAudienceSelectionAndMissingCandidates() = runBlocking {
        val rows = (1..3).map { listing("$it", "An unfamiliar long catalogue title ".repeat(6)) } +
            listing("cards", "Business Cards")
        var calls = 0
        assertNull(AdOfferingPreparation.choose(rows,
            select = { pool -> calls++; if (calls <= 3) pool.first() else null },
            headline = { throw AdHeadlineUnavailable() }, rejected = {}))
        assertEquals(4, calls)
    }

    @Test fun rejectedCopyRotatesBeforeAnyDispatch() = runBlocking {
        val bad = listing("bad", "An unfamiliar long catalogue title ".repeat(6))
        val good = listing("good", "Sanaa Smart Business Cards")
        val rejected = mutableListOf<String>()
        val result = AdOfferingPreparation.choose(listOf(bad, good), select = { it.firstOrNull() },
            headline = { AdHeadline.fallback(it.title) }, rejected = { rejected += it.id })
        assertEquals(listOf("bad"), rejected)
        assertEquals("good", result!!.listing.id)
        assertEquals("Smart Business Cards", result.headline)
    }

    @Test fun pinnedOfferingNeverSubstitutesAndMissingPinNeverSelects() = runBlocking {
        val rows = listOf(listing("bad", "An unfamiliar long catalogue title ".repeat(6)), listing("good", "Office Chair"))
        val rejected = mutableListOf<String>()
        assertNull(AdOfferingPreparation.choose(rows, "bad", { error("must not rotate") },
            { AdHeadline.fallback(it.title) }, { rejected += it.id }))
        assertEquals(listOf("bad"), rejected)
        assertNull(AdOfferingPreparation.choose(rows, "missing", { error("must not rotate") },
            { error("must not generate") }, { error("must not reject") }))
    }

    @Test fun exhaustedPreparationIsBoundedAndCancellationPropagates() = runBlocking {
        val rows = (1..5).map { listing("$it", "An unfamiliar long catalogue title ".repeat(6)) }
        var attempts = 0
        assertNull(AdOfferingPreparation.choose(rows, select = { it.firstOrNull() },
            headline = { attempts++; throw AdHeadlineUnavailable() }, rejected = {}))
        assertEquals(3, attempts)
        try {
            AdOfferingPreparation.choose(rows, select = { it.firstOrNull() },
                headline = { throw CancellationException("owner stopped") }, rejected = { fail("Not a copy failure") })
            fail("Cancellation must propagate")
        } catch (_: CancellationException) { }
    }
    @Test fun missingPhotoRotatesBeforeCopyOrDispatchWhilePinnedProductCannotSubstitute() = runBlocking {
        val bad=listing("bad-photo","Office Chair");val good=listing("good-photo","Office Chair")
        val rejected=mutableListOf<String>();val copied=mutableListOf<String>()
        val result=AdOfferingPreparation.choose(listOf(bad,good),select={it.firstOrNull()},
            headline={copied+=it.id;AdHeadline.fallback(it.title)},rejected={fail("Not a headline failure")},
            mediaReady={it.id==good.id},mediaRejected={rejected+=it.id})
        assertEquals(good.id,result!!.listing.id);assertEquals(listOf(bad.id),rejected);assertEquals(listOf(good.id),copied)
        assertNull(AdOfferingPreparation.choose(listOf(bad,good),pinnedId=bad.id,select={error("Pinned cannot rotate")},
            headline={error("Photo must be checked first")},rejected={},mediaReady={it.id==good.id}))
    }
    @Test fun groundedFallbackStillRejectsUnusablePhotosAndPropagatesCancellation() = runBlocking {
        val rows=(1..5).map { listing("$it","Office Chair") };var checks=0
        val result=AdOfferingPreparation.choose(rows,select={it.firstOrNull()},
            headline={throw AdHeadlineUnavailable()},rejected={},
            mediaReady={checks++;it.id!="4"},mediaRejected={})
        assertEquals("5",result!!.listing.id);assertEquals(5,checks)
        try {
            AdOfferingPreparation.choose(rows,select={it.firstOrNull()},headline={"Office Chair"},rejected={},
                mediaReady={throw CancellationException("Stopped before rendering")})
            fail("Cancellation must propagate")
        } catch (_: CancellationException) { }
    }

    @Test fun unfamiliarLongCatalogueIdentityWaitsForShortModelHeadline()=runBlocking {
        val title="Sanaa SACCO Management System - Complete Multi-Branch Loan & Savings Solution"
        val row=listing("sacco",title)
        val rejected=mutableListOf<String>()
        val result=AdOfferingPreparation.choose(listOf(row),"sacco",{error("Never substitute")},
            {AdHeadline.fallback(it.title)},{rejected+=it.id})
        assertNull(result)
        assertEquals(listOf(row.id),rejected)
        assertEquals("SACCO Management System",AdHeadline.validated(title,"SACCO Management System"))
    }
}
