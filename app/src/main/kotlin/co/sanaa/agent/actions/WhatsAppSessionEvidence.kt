package co.sanaa.agent.actions

/** Only a known registration activity on the matching active window may
 * raise an incident. A missing Search control or logout text in a chat cannot. */
internal object WhatsAppSessionEvidence {
    const val PACKAGE = "com.whatsapp"
    val registration = setOf(
        "com.whatsapp.companionmode.registration.ui.CompanionPostLogoutActivity",
        "com.whatsapp.registration.app.EULA",
        "com.whatsapp.registration.app.phonenumberentry.RegisterPhone"
    )

    fun registrationWindow(pkg: String?, activity: String?, eventWindow: Int, activePackage: String?, activeWindow: Int): Boolean =
        pkg == PACKAGE && activePackage == PACKAGE && eventWindow >= 0 && activeWindow == eventWindow &&
            activity in registration

    /** Known Chats controls permit asking the owner. Never authorize dispatch from this. */
    fun chatsHome(visible: (String) -> Boolean): Boolean =
        visible("fab") && (visible("conversation_list_view_host") || visible("conversations_row_contact_name")) &&
            !visible("entry") && !visible("contact_picker_layout") && !registrationControls(visible)

    fun registrationControls(visible: (String) -> Boolean): Boolean =
        visible("eula_accept") || (visible("registration_phone") && visible("registration_country_code"))
}
