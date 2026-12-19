package co.sanaa.agent.actions

import org.junit.Assert.*
import org.junit.Test

class WhatsAppSessionEvidenceTest {
    private val pkg = "com.whatsapp"
    private val logout = "com.whatsapp.companionmode.registration.ui.CompanionPostLogoutActivity"

    @Test fun oppoLogoutThenRegistration() {
        for (activity in listOf(logout, "com.whatsapp.registration.app.EULA",
            "com.whatsapp.registration.app.phonenumberentry.RegisterPhone")) {
            assertTrue(WhatsAppSessionEvidence.registrationWindow(pkg, activity, 3, pkg, 3))
        }
    }

    @Test fun noIncidentFromStaleOrOtherPackage() {
        assertFalse(WhatsAppSessionEvidence.registrationWindow(pkg, logout, 3, pkg, 4))
        assertFalse(WhatsAppSessionEvidence.registrationWindow(pkg, logout, -1, pkg, -1))
        assertFalse(WhatsAppSessionEvidence.registrationWindow(pkg, logout, 3, "$pkg.w4b", 3))
        assertFalse(WhatsAppSessionEvidence.registrationWindow("$pkg.w4b", logout, 3, pkg, 3))
        for (value in listOf(null, "com.whatsapp.Main", "com.whatsapp.Conversation", "You were logged out", "Search")) {
            assertFalse(WhatsAppSessionEvidence.registrationWindow(pkg, value, 3, pkg, 3))
        }
    }

    @Test fun coldBindNeedsSpecificRegistrationRoles() {
        assertTrue(WhatsAppSessionEvidence.registrationControls(setOf("eula_accept")::contains))
        assertTrue(WhatsAppSessionEvidence.registrationControls(setOf("registration_phone","registration_country_code")::contains))
        for (role in listOf("entry", "registration_phone", "search_input", "registration_country_code", "logout")) {
            assertFalse(WhatsAppSessionEvidence.registrationControls(setOf(role)::contains))
        }
    }

    @Test fun loadingPickerAndConversationCannotCountAsChatsHome() {
        val home = setOf("fab", "conversation_list_view_host")
        assertTrue(WhatsAppSessionEvidence.chatsHome(home::contains))
        assertTrue(WhatsAppSessionEvidence.chatsHome(setOf("fab", "conversations_row_contact_name")::contains))
        assertFalse(WhatsAppSessionEvidence.chatsHome(setOf("fab")::contains))
        for (role in listOf("entry", "contact_picker_layout", "eula_accept")) {
            assertFalse(WhatsAppSessionEvidence.chatsHome((home + role)::contains))
        }
    }
}
