package co.sanaa.agent.core

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ContactDirectoryTest {

    @Test fun confirmedGroupDigestSurvivesScrubbingAndExactLegacyMappingRepairsOnReopen() {
        val duplicate = "wa-origin:" + "a".repeat(16) + "256700123456" + "b".repeat(36)
        val canonical = "dir-12345678-abcd-abcd-abcd-123456789abc"
        store.upsert(entry("Saved group", id=duplicate, isGroup=true))
        store.upsert(entry("Saved group", id=canonical, isGroup=true))
        val key = "owner_group_duplicate:$duplicate"
        val scrubbedKey = "owner_group_duplicate:${Redactor.redact(duplicate)}"
        assertNotEquals(key, scrubbedKey)
        store.writableDatabase.execSQL("INSERT INTO meta(key,value) VALUES(?,?)", arrayOf(key, canonical))
        store.scrubSecrets()
        assertEquals(canonical, store.readableDatabase.rawQuery("SELECT value FROM meta WHERE key=?", arrayOf(key)).use {
            assertTrue(it.moveToFirst()); it.getString(0)
        })
        store.writableDatabase.execSQL("UPDATE meta SET key=? WHERE key=?", arrayOf(scrubbedKey, key))
        store.close()
        store = ContactDirectoryStore(context)
        assertEquals(canonical, store.readableDatabase.rawQuery("SELECT value FROM meta WHERE key=?", arrayOf(key)).use {
            assertTrue(it.moveToFirst()); it.getString(0)
        })
    }

    @Test fun ownerClassificationPersistsWithoutGrantingReplyOrMarketingAuthority() {
        val saved = store.upsert(entry("Pilot contact", id="pilot-contact"))
        assertTrue(directory.classifyByOwner(saved.id, Classification.CUSTOMER))
        val classified = directory.byId(saved.id)!!
        assertEquals(Classification.CUSTOMER, classified.classification)
        assertEquals(CommercialConsent.UNKNOWN, classified.commercialConsent)
        assertFalse(classified.canReply)
        assertFalse(classified.canSend)
        assertTrue(directory.classifyByOwner(saved.id, Classification.TEST))
        assertFalse(directory.byId(saved.id)!!.isRevenueEligible())
        val group = store.upsert(entry("Pilot group", isGroup=true, id="pilot-group"))
        assertFalse(directory.classifyByOwner(group.id, Classification.CUSTOMER))
    }

    @Test fun shortGroupNamesRequireAnExactUniqueGroup() {
        store.upsert(entry("AB", isGroup = true, id = "short-group"))
        store.upsert(entry("AB", isGroup = false, id = "short-person"))
        val result = directory.resolve(ContactQuery(name = "AB", isGroup = true))
        assertTrue(result is Resolution.Unique)
        assertEquals("short-group", (result as Resolution.Unique).entry.id)
        assertEquals(Resolution.NotFound, directory.resolve(ContactQuery(name = "A", isGroup = true)))
        assertEquals(Resolution.NotFound, directory.resolve(ContactQuery(name = "AB")))
        store.upsert(entry("AB", isGroup = true, id = "second-short-group"))
        assertTrue(directory.resolve(ContactQuery(name = "AB", isGroup = true)) is Resolution.Ambiguous)
    }

    private lateinit var context: Context
    private lateinit var config: SecureConfig
    private lateinit var store: ContactDirectoryStore
    private lateinit var directory: ContactDirectory

    private fun entry(
        name: String,
        phone: String? = null,
        isGroup: Boolean = false,
        level: ContactPermission = ContactPermission.NONE,
        classification: Classification = Classification.UNKNOWN,
        consent: CommercialConsent = CommercialConsent.UNKNOWN,
        source: EntrySource = EntrySource.OWNER_CREATED,
        id: String = "",
        aliases: Set<String> = emptySet(),
    ) = DirectoryEntry(
        id = id, displayName = name, normalizedPhone = phone, aliases = aliases, isGroup = isGroup,
        source = source, lastVerifiedAt = System.currentTimeMillis(), ambiguity = Ambiguity.UNIQUE,
        classification = classification, commercialConsent = consent,
        permissions = ContactDirectoryStore.operationsForLevel(level),
        whatsappSurfaceEvidence = null, revocationEvidence = null,
    )

    @Test fun groupPhoneDigitsSurviveScrubAndExactLegacyRestorationPreservesAuthority() {
        val original = "Electronics 0700123456/0700654321"
        val saved = store.upsert(entry(original, isGroup = true, level = ContactPermission.MONITOR, id = "wa-origin:123456789012"))
        store.scrubSecrets()
        assertEquals(original, store.byId(saved.id)?.displayName)
        store.upsert(saved.copy(displayName = Redactor.redact(original)))
        assertEquals(0, store.restoreScrubbedGroupNames(org.json.JSONArray(listOf("Other 0700123456")).toString()))
        assertEquals(1, store.restoreScrubbedGroupNames(org.json.JSONArray(listOf(original)).toString()))
        assertEquals(original, store.byId(saved.id)?.displayName)
        assertFalse(store.byId(saved.id)!!.canSend)
        assertEquals(0, store.restoreScrubbedGroupNames(org.json.JSONArray(listOf(original)).toString()))
        val secret = store.upsert(entry("Group PIN 123456", isGroup = true))
        store.scrubSecrets()
        assertFalse(store.byId(secret.id)!!.displayName.contains("123456"))
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(ContactDirectoryStore.DATABASE_NAME)
        context.deleteDatabase(AmaraMemory.DATABASE_NAME)
        config = SecureConfig(context, useEncryptedPrefs = false)
        store = ContactDirectoryStore(context)
        directory = ContactDirectory(store)
        ContactDirectoryProvider.instance = directory
    }

    @After
    fun tearDown() {
        ContactDirectoryProvider.instance = null
        store.close()
    }

    @Test
    fun `every dial form resolves to the one durable identity`() {
        val saved = store.upsert(entry("Nakato", "+256772123456", level = ContactPermission.SEND))
        listOf("0772123456", "256772123456", "772123456").forEach { form ->
            val resolution = directory.resolve(ContactQuery(phone = form))
            assertTrue(resolution is Resolution.Unique)
            assertEquals(saved.id, (resolution as Resolution.Unique).entry.id)
            assertEquals("+256772123456", resolution.entry.normalizedPhone)
        }
    }

    @Test
    fun `duplicate display names with different numbers stay distinct and name lookup fails closed`() {
        store.upsert(entry("Sarah", "0772000001", level = ContactPermission.SEND))
        store.upsert(entry("Sarah", "0772000002"))
        val byPhone1 = directory.resolve(ContactQuery(phone = "0772000001"))
        val byPhone2 = directory.resolve(ContactQuery(phone = "0772000002"))
        assertTrue(byPhone1 is Resolution.Unique)
        assertTrue(byPhone2 is Resolution.Unique)
        assertNotEquals((byPhone1 as Resolution.Unique).entry.id, (byPhone2 as Resolution.Unique).entry.id)
        val byName = directory.resolve(ContactQuery(name = "Sarah"))
        assertTrue(byName is Resolution.Ambiguous)
        assertEquals(2, (byName as Resolution.Ambiguous).entries.size)
        // Permission lookups fail closed on the ambiguous name even though legacy prefs might grant.
        config.contactPermissionsJson = """[{"name":"Sarah","number":"","isGroup":false,"permission":"FULL"}]"""
        assertEquals(ContactPermission.NONE, ContactPermissions.permissionFor(config, "Sarah", null, false))
    }

    @Test
    fun `short queries never match by name`() {
        store.upsert(entry("Joan", "0772000003"))
        assertEquals(Resolution.NotFound, directory.resolve(ContactQuery(name = "Jo")))
        assertTrue(directory.resolve(ContactQuery(name = "Joan")) is Resolution.Unique)
    }

    @Test
    fun `group and contact surfaces stay separate`() {
        store.upsert(entry("Family", isGroup = true, level = ContactPermission.SEND))
        store.upsert(entry("Family", "0772000004"))
        assertTrue(directory.resolve(ContactQuery(name = "Family", isGroup = true)) is Resolution.Unique)
        assertTrue(directory.resolve(ContactQuery(name = "Family", isGroup = false)) is Resolution.Unique)
        assertTrue(directory.resolve(ContactQuery(name = "Family")) is Resolution.Ambiguous)
        val groupResolution = directory.resolve(ContactQuery(name = "Family", isGroup = true))
        assertTrue(groupResolution is Resolution.Unique)
        assertTrue((groupResolution as Resolution.Unique).entry.isGroup)
    }

    @Test
    fun `group name flags clear only after all competing names and aliases disappear`() {
        val group = entry("Trade group", isGroup = true, id = "trade-group", level = ContactPermission.SEND)
        val competing = entry("Other group", isGroup = true, id = "other-group")
        store.upsert(group.copy(ambiguity = Ambiguity.AMBIGUOUS_NAME, aliases = setOf("Trade old")))
        assertEquals(Ambiguity.UNIQUE, store.byId(group.id)?.ambiguity)
        assertEquals(Ambiguity.UNIQUE, store.listAll().single().ambiguity)
        assertTrue(store.byId(group.id)!!.canSend)

        store.upsert(competing.copy(aliases = setOf("Trade old")))
        assertEquals(Ambiguity.AMBIGUOUS_NAME, store.byId(group.id)?.ambiguity)
        assertEquals(Ambiguity.AMBIGUOUS_NAME, store.exactNameMatches("Trade group", true).single().ambiguity)
        assertTrue(store.listAmbiguous().any { it.id == group.id })
    }

    @Test
    fun `second claimant of the same number flags both entries and fails closed on that number`() {
        store.upsert(entry("Auntie Mary", "0772000005"))
        store.upsert(entry("Mukwano Shop", "0772000005"))
        val ambiguous = store.listAmbiguous()
        assertEquals(2, ambiguous.size)
        assertTrue(ambiguous.all { it.ambiguity == Ambiguity.AMBIGUOUS_NUMBER })
        val byPhone = directory.resolve(ContactQuery(phone = "0772000005"))
        assertTrue(byPhone is Resolution.Ambiguous)
    }

    @Test
    fun `revocation flips every path immediately and survives reopen`() {
        val saved = store.upsert(entry("Trusted Hand", "0772000006", level = ContactPermission.FULL))
        assertTrue(ContactPermissions.canMonitor(config, "Trusted Hand", "0772000006", false))
        assertTrue(ContactPermissions.canSend(config, "Trusted Hand", "0772000006", false))
        assertTrue(ContactPermissions.canWrite(config, "Trusted Hand", "0772000006", false))

        store.revokeAll(saved.id, "owner said stop contacting this person")

        assertFalse(ContactPermissions.canMonitor(config, "Trusted Hand", "0772000006", false))
        assertFalse(ContactPermissions.canReply(config, "Trusted Hand", "0772000006", false))
        assertFalse(ContactPermissions.canSend(config, "Trusted Hand", "0772000006", false))
        assertFalse(ContactPermissions.canWrite(config, "Trusted Hand", "0772000006", false))

        store.close()
        store = ContactDirectoryStore(context)
        directory = ContactDirectory(store)
        ContactDirectoryProvider.instance = directory

        val reopened = requireNotNull(store.byId(saved.id)) { "revoked entry must survive reopen" }
        assertEquals("owner said stop contacting this person", reopened.revocationEvidence)
        assertEquals(ContactPermission.NONE, ContactPermissions.permissionFor(config, "Trusted Hand", "0772000006", false))
        assertFalse(ContactPermissions.canSend(config, "Trusted Hand", "0772000006", false))
        assertFalse(reopened.isRevenueEligible())
    }

    @Test
    fun `explicit owner reauthorization clears contact revocation and replaces rather than widens the level`() {
        val saved = store.upsert(entry("Reauthorized Customer", "0772000016", level = ContactPermission.FULL))
        store.revokeAll(saved.id, "owner revoked")
        assertFalse(requireNotNull(store.byId(saved.id)).canSend)

        assertTrue(store.authorizeLevel(saved.id, ContactPermission.REPLY))
        val replyOnly = requireNotNull(store.byId(saved.id))
        assertEquals(null, replyOnly.revocationEvidence)
        assertTrue(replyOnly.canMonitor)
        assertTrue(replyOnly.canReply)
        assertFalse(replyOnly.canSend)
        assertFalse(replyOnly.canWrite)

        assertTrue(store.authorizeLevel(saved.id, ContactPermission.FULL))
        val full = requireNotNull(store.byId(saved.id))
        assertTrue(full.canMonitor && full.canReply && full.canSend && full.canWrite)
    }

    @Test
    fun `contact refresh cannot undo an owner restriction but explicit reauthorization can`() {
        val saved = store.upsert(entry("Restricted customer", "0772000026", level = ContactPermission.FULL))
        store.setPermission(saved.id, Operation.REPLY, false)
        val refreshed = store.upsert(entry("Restricted customer", "0772000026", level = ContactPermission.FULL))
        assertEquals(saved.id, refreshed.id)
        assertEquals(Permission.DENY, refreshed.permissions[Operation.REPLY])
        assertTrue(refreshed.canMonitor)
        assertFalse(refreshed.canReply)
        assertTrue(store.authorizeLevel(saved.id, ContactPermission.REPLY))
        assertTrue(requireNotNull(store.byId(saved.id)).canReply)
    }

    @Test
    fun `incoming explicit restriction survives an existing grant`() {
        val saved = store.upsert(entry("Restricted group", isGroup = true, level = ContactPermission.FULL))
        val refreshed = store.upsert(saved.copy(permissions = saved.permissions + (Operation.SEND to Permission.DENY)))
        assertEquals(Permission.DENY, refreshed.permissions[Operation.SEND])
        assertFalse(refreshed.canSend)
    }

    @Test
    fun `legacy migration imports monitor and send levels idempotently`() {
        config.ownerPhone = "+256700000001"
        config.contactPermissionsJson =
            """[{"name":"Buyer Seven","number":"+256700000007","isGroup":false,"permission":"SEND"},
               {"name":"Quiet Watch","number":"0781000002","isGroup":false,"permission":"MONITOR"}]"""
        config.monitoredWhatsAppJson = """["Buyer Seven"]"""
        config.whatsAppGroupsJson = """["Sanaa Family Group"]"""

        store.lazyMigrateFromLegacy(config)
        store.lazyMigrateFromLegacy(config)

        val buyer = directory.resolve(ContactQuery(phone = "+256700000007"))
        assertTrue(buyer is Resolution.Unique)
        val buyerEntry = (buyer as Resolution.Unique).entry
        assertEquals("Buyer Seven", buyerEntry.displayName)
        assertTrue(buyerEntry.canMonitor && buyerEntry.canReply && buyerEntry.canSend)
        assertFalse(buyerEntry.canWrite)
        assertEquals(Classification.CUSTOMER, buyerEntry.classification)

        val quiet = directory.resolve(ContactQuery(phone = "+256781000002"))
        assertTrue(quiet is Resolution.Unique)
        val quietEntry = (quiet as Resolution.Unique).entry
        assertTrue(quietEntry.canMonitor)
        assertFalse(quietEntry.canReply || quietEntry.canSend || quietEntry.canWrite)

        val group = directory.resolve(ContactQuery(name = "Sanaa Family Group", isGroup = true))
        assertTrue(group is Resolution.Unique)
        assertTrue((group as Resolution.Unique).entry.canSend)

        val owner = store.byId(ContactDirectoryStore.OWNER_ID)
        assertNotNull(owner)
        assertEquals(Classification.OWNER, owner?.classification)

        // Idempotent: a second run after mutating legacy JSON imports nothing new.
        config.contactPermissionsJson = """[{"name":"Late Addition","number":"0773000009","isGroup":false,"permission":"FULL"}]"""
        store.lazyMigrateFromLegacy(config)
        assertEquals(Resolution.NotFound, directory.resolve(ContactQuery(phone = "0773000009")))
    }

    @Test
    fun `revenue eligibility excludes owner test and suppressed contacts`() {
        val owner = entry("Owner", "07000000001", classification = Classification.OWNER)
        val tester = entry("QA Bot", "07000000002", classification = Classification.TEST)
        val customer = entry("Real Customer", "07000000003", classification = Classification.CUSTOMER)
        val suppressed = entry("Opted Out", "07000000004", classification = Classification.CUSTOMER, consent = CommercialConsent.SUPPRESSED)
        assertTrue(customer.isRevenueEligible())
        assertFalse(owner.isRevenueEligible())
        assertFalse(tester.isRevenueEligible())
        assertFalse(suppressed.isRevenueEligible())
    }

    @Test
    fun `legacy prefs still answer when the provider hook is unset`() {
        ContactDirectoryProvider.instance = null
        config.contactPermissionsJson = """[{"name":"Legacy Only","number":null,"isGroup":false,"permission":"REPLY"}]""".replace("\"number\":null", "\"number\":\"\"")
        assertEquals(ContactPermission.REPLY, ContactPermissions.permissionFor(config, "Legacy Only", null, false))
        assertTrue(ContactPermissions.canReply(config, "Legacy Only", null, false))
        assertFalse(ContactPermissions.canSend(config, "Legacy Only", null, false))
    }
}
