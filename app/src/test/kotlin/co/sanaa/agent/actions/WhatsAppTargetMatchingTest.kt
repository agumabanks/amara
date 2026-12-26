package co.sanaa.agent.actions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WhatsAppTargetMatchingTest {
    @Test fun viewedStatusRequiresFullPhotoAndMatchingTruncatedRowInSearch() {
        val group="Market day traders"
        val photo="$group's status. 0 new updates"
        assertTrue(WhatsAppTargetMatching.seenStatusRow(photo,"Market day…",group))
        for(title in listOf("Different…","M…","Market day","Market day traders…"))
            assertFalse(WhatsAppTargetMatching.seenStatusRow(photo,title,group))
        assertFalse(WhatsAppTargetMatching.seenStatusRow(photo,"Market day…","Market day traders 2"))
        assertFalse(WhatsAppTargetMatching.seenStatusRow(photo+" other","Market day…",group))
        assertFalse(WhatsAppTargetMatching.statusThumbnailMatches(photo,group))
    }

    @Test fun statusThumbnailLocatesOnlyTheExactChatAndNeverEstablishesGroupIdentity() {
        val name="Artisan's trade circle"
        val status="$name's status. 1 new update"
        assertTrue(WhatsAppTargetMatching.searchThumbnailMatches(status,name))
        assertTrue(WhatsAppTargetMatching.searchThumbnailMatches("$name's status. 2 new updates",name))
        for(label in listOf("$name Sales's status. 1 new update","Artisan's trade…'s status. 1 new update",
            "$name's status. 0 new updates","$name's status. 1 new updates","$name's status. 2 new update",
            "$status. Tap to view","Message from $status"))
            assertFalse(WhatsAppTargetMatching.searchThumbnailMatches(label,name))
        org.junit.Assert.assertNull(WhatsAppTargetMatching.fullGroupName(status))
        assertFalse(WhatsAppTargetMatching.groupIconMatches(status,name))
        assertFalse(WhatsAppTargetMatching.matches(status,name))
    }

    @Test fun pictureThumbnailIsAnExactLocatorNotGroupDiscoveryEvidence() {
        assertTrue(WhatsAppTargetMatching.searchThumbnailMatches("WORLD NEWS FORUM 2025 picture", "WORLD NEWS FORUM 2025"))
        assertFalse(WhatsAppTargetMatching.searchThumbnailMatches("WORLD NEWS FORUM… picture", "WORLD NEWS FORUM 2025"))
        assertFalse(WhatsAppTargetMatching.searchThumbnailMatches("WORLD NEWS FORUM 2025 Sales picture", "WORLD NEWS FORUM 2025"))
        org.junit.Assert.assertNull(WhatsAppTargetMatching.fullGroupName("WORLD NEWS FORUM 2025 picture"))
    }
    @Test fun discoveryRequiresAnExplicitCompleteGroupIcon() {
        org.junit.Assert.assertEquals("Long group name", WhatsAppTargetMatching.fullGroupName("Long group name, group profile icon"))
        org.junit.Assert.assertNull(WhatsAppTargetMatching.fullGroupName("Long group…, group profile icon"))
        org.junit.Assert.assertNull(WhatsAppTargetMatching.fullGroupName("Personal contact picture"))
        org.junit.Assert.assertNull(WhatsAppTargetMatching.fullGroupName(", group profile icon"))
    }
    @Test fun searchReadbackIgnoresWhatsAppsInvisiblePrefixWithoutAcceptingPartialText() {
        assertTrue(WhatsAppPickerSearch.matches("\u200bNaalya Community Neighborhood", "Naalya Community Neighborhood"))
        assertFalse(WhatsAppPickerSearch.matches("\u200bNaalya Community", "Naalya Community Neighborhood"))
        assertFalse(WhatsAppPickerSearch.matches(null, "Naalya Community Neighborhood"))
    }
    @Test fun fullGroupIconLocatesOnlyTheExactGroupDespiteAnEllipsizedRow() {
        assertTrue(WhatsAppTargetMatching.groupIconMatches("Naalya Community Neighborhood, group profile icon", "Naalya Community Neighborhood"))
        assertFalse(WhatsAppTargetMatching.groupIconMatches("Naalya Community Neig…, group profile icon", "Naalya Community Neighborhood"))
        assertFalse(WhatsAppTargetMatching.groupIconMatches("Naalya Community Neighborhood Sales, group profile icon", "Naalya Community Neighborhood"))
        assertFalse(WhatsAppTargetMatching.groupIconMatches("Naalya Community Neighborhood", "Naalya Community Neighborhood"))
    }
    @Test fun phoneIdentityRejectsNamesAndSuffixes() {
        org.junit.Assert.assertEquals("256700123456",WhatsAppTargetMatching.phone("0700 123 456"))
        org.junit.Assert.assertEquals("256700123456",WhatsAppTargetMatching.phone("+256 700-123-456"))
        org.junit.Assert.assertNull(WhatsAppTargetMatching.phone("Manager 0700123456"))
        org.junit.Assert.assertNull(WhatsAppTargetMatching.phone("123456"))
        org.junit.Assert.assertNotEquals(WhatsAppTargetMatching.phone("+256700123456"),WhatsAppTargetMatching.phone("+256700123457"))
    }

    @Test fun ellipsisIsOnlyRemovedForSearchNeverIdentity() {
        assertTrue(WhatsAppTargetMatching.isTruncated("Naalya Community…"))
        assertTrue(WhatsAppTargetMatching.isTruncated("Naalya Community..."))
        assertTrue(WhatsAppTargetMatching.searchQuery("Naalya Community…") == "Naalya Community")
        assertFalse(WhatsAppTargetMatching.matches("Naalya Community…", "Naalya Community Neighborhood"))
        assertFalse(WhatsAppTargetMatching.matches("Naalya Community Neighborhood", "Naalya Community…"))
        assertFalse(WhatsAppTargetMatching.matches("Naalya Community…", "Naalya Community…"))
        assertTrue(WhatsAppTargetMatching.searchQuery("Sanaa Office") == "Sanaa Office")
    }
    @Test fun exactNamesIgnoreCaseAndOuterWhitespace() {
        assertTrue(WhatsAppTargetMatching.matches(" Sanaa Office ", "sanaa office"))
    }
    @Test fun invisibleDirectionMarksAndNonbreakingSpacesDoNotChangeIdentity() {
        assertTrue(WhatsAppTargetMatching.matches("\u200eSanaa\u00a0 Office\u200f", "Sanaa Office"))
        assertFalse(WhatsAppTargetMatching.matches("Sanaa Office Sales", "Sanaa Office"))
    }
    @Test fun partialNamesAndMessageSnippetsAreNotTargets() {
        assertFalse(WhatsAppTargetMatching.matches("Sanaa Office Sales", "Sanaa Office"))
        assertFalse(WhatsAppTargetMatching.matches("Ask Sanaa Office tomorrow", "Sanaa Office"))
        assertFalse(WhatsAppTargetMatching.matches("", ""))
    }
    @Test fun fullPhoneNumbersAllowDisplayFormattingButNotSuffixMatching() {
        assertTrue(WhatsAppTargetMatching.matches("+256 700-123-456", "+256700123456"))
        assertTrue(WhatsAppTargetMatching.matches("0700 123456", "+256700123456"))
        assertFalse(WhatsAppTargetMatching.matches("+256700123456", "700123456"))
    }

    @Test fun longOriginPrefixCanOnlyLocateExpansionAndNeverAuthorizesSend() {
        val prefix = "This is a long customer message with enough exact content to identify its row safely in the verified chat"
        val full = "$prefix and this is the remaining detail that WhatsApp collapsed on screen."
        assertTrue(WhatsAppOriginText.expandablePrefix("$prefix… Read more", full))
        assertFalse(WhatsAppOriginText.matches("$prefix… Read more", full))
        assertTrue(WhatsAppOriginText.matches(full, full))
        assertFalse(WhatsAppOriginText.matches(prefix, full))
        assertFalse(WhatsAppOriginText.expandablePrefix("${prefix.dropLast(1)}X… Read more", full))
        assertFalse(WhatsAppOriginText.expandablePrefix("Short… Read more", "Short message with more text"))
        // Two messages can share a collapsed prefix; neither is a delivery proof.
        assertTrue(WhatsAppOriginText.expandablePrefix("$prefix… Read more", "$prefix other details"))
        assertFalse(WhatsAppOriginText.matches("$prefix… Read more", "$prefix other details"))
    }
    @Test fun longGroupSearchCanUseShortLocatorButNeverShortDeliveryIdentity() {
        val group="THE GREAT STAHIZA OBs & OGs 1994-date 👩🏻‍🎓"
        val queries=WhatsAppTargetMatching.searchQueries(group)
        assertEquals(group,queries.first())
        assertTrue(queries.size<=2 && queries.last().length<group.length)
        assertFalse(WhatsAppTargetMatching.matches(queries.last(),group))
        assertFalse(WhatsAppTargetMatching.matches("THE GREAT STAHIZA…",group))
        assertTrue(WhatsAppTargetMatching.matches(group,group))
        assertTrue(WhatsAppTargetMatching.searchQueries("  ").isEmpty())
    }


    @Test fun punctuatedAndLongNamesGetOneContiguousSearchTermAndKeepTheirFullIdentity() {
        for(name in listOf("A&B Industrial Services Group","The Big Town Industrial")) {
            assertEquals(listOf(name,"Industrial"),WhatsAppTargetMatching.searchQueries(name))
            assertFalse(WhatsAppTargetMatching.matches("Industrial",name))
            assertFalse(WhatsAppTargetMatching.matches(name+" 2",name))
        }
        assertEquals(listOf("1234 5678"),WhatsAppTargetMatching.searchQueries("1234 5678"))
        assertEquals(listOf("Industrial"),WhatsAppTargetMatching.searchQueries("Industrial"))
    }
}
