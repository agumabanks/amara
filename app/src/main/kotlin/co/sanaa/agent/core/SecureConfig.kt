package co.sanaa.agent.core

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.JSONObject

class SecureConfig(context: Context, useEncryptedPrefs: Boolean = true) {
    private val shopIdentityPrefs = context.getSharedPreferences("terminal_shop_identity", Context.MODE_PRIVATE)
    private val ownerPower = OwnerPower(context)
    fun ownerAllowsWork(): Boolean = ownerPower.isOn()
    /** Remote work holds are checked at dispatch; config sync retains its owner gate. */
    fun remoteWorkBlocker(): String? = when {
        systemLockout -> "System access is locked by remote control"
        remoteWorkPaused -> "Work is paused by remote control"
        else -> null
    }
    private val masterKey = if (!useEncryptedPrefs) null else MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
    private val prefs = if (!useEncryptedPrefs) {
        // Test/JVM mode only: production always constructs with encryption enabled.
        context.getSharedPreferences("sanaa_agent_secrets_test", Context.MODE_PRIVATE)
    } else {
        androidx.security.crypto.EncryptedSharedPreferences.create(
            context, "sanaa_agent_secrets", masterKey!!,
            androidx.security.crypto.EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            androidx.security.crypto.EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    var groqApiKey: String by stringPreference("groq_api_key")
    var groqApiKey2: String by stringPreference("groq_api_key_2")
    /**
     * Additional Groq credentials, supplied by the owner's encrypted remote
     * configuration. Values are newline/comma separated and never exposed through
     * the UI, logs, telemetry, or a model prompt.
     */
    var groqApiKeys: String by stringPreference("groq_api_keys")

    /** Owner-only WhatsApp routing. Never part of remote overrides or public settings. */
    internal fun whatsAppAiConfiguration():org.json.JSONObject = runCatching {
        org.json.JSONObject(prefs.getString("whatsapp_ai_configuration","{}")!!)
    }.getOrDefault(org.json.JSONObject())
    internal fun retainWhatsAppAiConfiguration(value:org.json.JSONObject) {
        require(value.keys().asSequence().all {it in setOf("mode","model","reserved","keys")})
        check(prefs.edit().putString("whatsapp_ai_configuration",value.toString()).commit())
    }
    internal fun whatsAppGroqCooldowns():Map<String,Long> = runCatching {
        val value=org.json.JSONObject(prefs.getString("whatsapp_groq_cooldowns","{}")!!)
        value.keys().asSequence().filter {it.matches(Regex("[a-f0-9]{64}"))}.associateWith(value::getLong)
    }.getOrDefault(emptyMap())
    internal fun retainWhatsAppGroqCooldowns(value:Map<String,Long>) {
        require(value.keys.all {it.matches(Regex("[a-f0-9]{64}"))})
        check(prefs.edit().putString("whatsapp_groq_cooldowns",org.json.JSONObject(value).toString()).commit())
    }

    internal fun groqCooldowns(): Map<String, Long> = runCatching {
        val value = org.json.JSONObject(prefs.getString("groq_cooldowns", "{}")!!)
        value.keys().asSequence().filter { it.matches(Regex("[a-f0-9]{64}")) }
            .associateWith { value.getLong(it) }
    }.getOrDefault(emptyMap())

    internal fun retainGroqCooldowns(value: Map<String, Long>) {
        require(value.keys.all { it.matches(Regex("[a-f0-9]{64}")) })
        check(prefs.edit().putString("groq_cooldowns", org.json.JSONObject(value).toString()).commit())
    }

    internal fun retainGroqCapacity(observation: org.json.JSONObject) {
        // Fields originate from the bounded structural allowlist in GroqClient.
        require(observation.keys().asSequence().all { it in setOf("observed_at", "http_status",
            "limit_requests_rpd", "remaining_requests_rpd", "limit_tokens_tpm", "remaining_tokens_tpm", "model", "stage", "request_bytes",
            "retry_after_ms","limit_kind","quota_limit","quota_used","quota_requested") })
        check(prefs.edit().putString("groq_capacity", observation.toString()).commit())
        if(observation.optString("stage") in setOf("sales_reply","follow_up_decision","whatsapp_inbound_classification","conversation_reply","conversation_decision"))
            check(prefs.edit().putString("whatsapp_groq_capacity",observation.toString()).commit())
    }
    fun whatsAppGroqCapacity():org.json.JSONObject=runCatching {org.json.JSONObject(prefs.getString("whatsapp_groq_capacity","{}")!!)}.getOrDefault(org.json.JSONObject())
    fun groqCapacityObservation(): org.json.JSONObject = runCatching {
        org.json.JSONObject(prefs.getString("groq_capacity", "{}")!!)
    }.getOrDefault(org.json.JSONObject())
    var groqEndpoint: String by stringPreference("groq_endpoint", DEFAULT_ENDPOINT)
    var groqModel: String by stringPreference("groq_model", DEFAULT_MODEL)
    var groqVisionModel: String by stringPreference("groq_vision_model")
    var agentToken: String by stringPreference("agent_token")
    var deviceId: String by stringPreference("device_id")
    var sokoApiToken: String by stringPreference("soko_api_token")
    var sokoBaseUrl: String by stringPreference("soko_base_url", DEFAULT_SOKO_URL)
    var broadcastTime: String by stringPreference("broadcast_time", "07:00")
    var agentName: String by stringPreference("agent_name", "Amara")
    var businessName: String by stringPreference("business_name", "Sanaa Media")
    var publicAdWhatsApp: String by stringPreference("public_ad_whatsapp")
    /** Bind newly saved owner guidance to the last signed Terminal shop observation.
     * Legacy unbound guidance stays stored, but is never sent to another shop's customer. */
    var businessBrief: String
        get() = prefs.getString("business_brief", "").orEmpty()
        set(value) {
            val bounded=value.take(4000)
            // Repeated backend config sync is not owner consent to move an old
            // brief to a newly logged-in shop. Preserve its original binding.
            val scope=if(bounded==businessBrief) prefs.getString("business_brief_scope", "").orEmpty()
                else shopIdentityPrefs.getString("scope", "").orEmpty()
            prefs.edit().putString("business_brief", bounded)
                .putString("business_brief_scope", scope).apply()
        }
    fun businessBriefForShop(scope: String): String =
        businessBrief.takeIf { scope.isNotBlank() && prefs.getString("business_brief_scope", "") == scope }.orEmpty()
    var managerWhatsApp: String by stringPreference("manager_whatsapp")
    var managerReportCadence: String by stringPreference("manager_report_cadence", "daily")
    var managerReportHour: Int
        get()=prefs.getInt("manager_report_hour",18).coerceIn(0,23)
        set(value) { prefs.edit().putInt("manager_report_hour",value.coerceIn(0,23)).apply() }
    var managerReportDay: Int
        get()=prefs.getInt("manager_report_day",5).coerceIn(1,7)
        set(value) { prefs.edit().putInt("manager_report_day",value.coerceIn(1,7)).apply() }
    var ownerPhone: String by stringPreference("owner_phone")
    var whatsAppGroupsJson: String by stringPreference("whatsapp_groups", "[]")
    var monitoredWhatsAppJson: String by stringPreference("monitored_whatsapp", "[]")
    var contactPermissionsJson: String by stringPreference("contact_permissions", "[]")
    var backendUrl: String by stringPreference("backend_url", DEFAULT_BACKEND_URL)
    /** Stored encrypted on-device after the owner supplies it. */
    var sokoTerminalPin: String by stringPreference("soko_terminal_pin")
    var quietHoursStart: String by stringPreference("quiet_hours_start", "22:00")
    var quietHoursEnd: String by stringPreference("quiet_hours_end", "06:30")
    var nightlyDoctorEnabled: Boolean
        get() = prefs.getBoolean("nightly_doctor_enabled", false)
        set(value) { prefs.edit().putBoolean("nightly_doctor_enabled", value).apply() }
    var maxRetryCooldownMinutes: Int
        get() = prefs.getInt("max_retry_cooldown_minutes", 1440).coerceIn(0, 1440)
        set(value) { prefs.edit().putInt("max_retry_cooldown_minutes", value.coerceIn(0, 1440)).apply() }

    var proactiveReadOnlyAudits: Boolean
        get() = prefs.getBoolean("proactive_read_only_audits", false)
        set(value) { prefs.edit().putBoolean("proactive_read_only_audits", value).apply() }

    /**
     * Explicit owner opt-in for operational telemetry export (backend log()).
     * Default is OFF: operational telemetry stays on the device until enabled here.
     */
    var telemetryOptIn: Boolean
        get() = prefs.getBoolean("telemetry_opt_in", false)
        set(value) { prefs.edit().putBoolean("telemetry_opt_in", value).apply() }

    /** Separate owner consent for device-health heartbeat facts on Cards. */
    var operationalReportingEnabled: Boolean
        get() = prefs.getBoolean("operational_reporting_enabled", false)
        set(value) { prefs.edit().putBoolean("operational_reporting_enabled", value).apply() }

    /**
     * Independent control for configuration sync (register/config/status with the
     * owner's own backend). Default ON because registration is required for operation,
     * but always disclosed in DATA_EGRESS_INVENTORY.md and owner-toggleable.
     */
    var configSyncEnabled: Boolean
        get() = prefs.getBoolean("config_sync_enabled", true)
        set(value) { prefs.edit().putBoolean("config_sync_enabled", value).apply() }

    /** Listing/ad data may only be uploaded for ad generation after explicit opt-in. */
    var artifactUploadOptIn: Boolean
        get() = prefs.getBoolean("artifact_upload_opt_in", false)
        set(value) { prefs.edit().putBoolean("artifact_upload_opt_in", value).apply() }

    /** Screenshots/images may only be sent to the vision provider after explicit consent. */
    var visionConsent: Boolean
        get() = prefs.getBoolean("vision_consent", false)
        set(value) { prefs.edit().putBoolean("vision_consent", value).apply() }

    /**
     * TikTok test mode: when enabled, posts TikTok ads every 10 minutes from Soko Terminal listings.
     * Default OFF: only enabled during testing windows.
     */
    var tikTokTestMode: Boolean
        get() = prefs.getBoolean("tiktok_test_mode", false)
        set(value) { prefs.edit().putBoolean("tiktok_test_mode", value).apply() }

    /**
     * TikTok posting interval in minutes.
     * Default 10 minutes (testing). Owner can increase.
     */
    var tikTokPostIntervalMinutes: Long
        get() = prefs.getLong("tiktok_post_interval_minutes", 10L)
        set(value) { prefs.edit().putLong("tiktok_post_interval_minutes", value.coerceIn(10L, 480L)).apply() }

    /**
     * Maximum TikTok posts per day.
     * Default 10. Owner-adjustable.
     */
    var tikTokDailyCap: Int
        get() = prefs.getInt("tiktok_daily_cap", 10)
        set(value) { prefs.edit().putInt("tiktok_daily_cap", value.coerceIn(1, 144)).apply() }

    var tikTokStoriesEnabled: Boolean
        get() = prefs.getBoolean("tiktok_stories_enabled", false)
        set(value) { prefs.edit().putBoolean("tiktok_stories_enabled", value).apply() }

    var tikTokAlwaysOn: Boolean
        get() = prefs.getBoolean("tiktok_always_on", false)
        set(value) { prefs.edit().putBoolean("tiktok_always_on", value).apply() }

    var tikTokNotificationRepliesEnabled: Boolean
        get() = prefs.getBoolean("tiktok_notification_replies_enabled", false)
        set(value) { prefs.edit().putBoolean("tiktok_notification_replies_enabled", value).apply() }

    var tikTokSocialEnabled: Boolean
        get() = prefs.getBoolean("tiktok_social_enabled", false)
        set(value) { prefs.edit().putBoolean("tiktok_social_enabled", value).apply() }

    var tikTokCommentsEnabled: Boolean
        get() = prefs.getBoolean("tiktok_comments_enabled", true)
        set(value) { prefs.edit().putBoolean("tiktok_comments_enabled", value).apply() }

    /**
     * Chat autopilot covers customer replies and follow-ups. Status and group
     * ads have independent opt-ins. All default to inactive without consent.
     */
    var whatsAppAutomationEnabled: Boolean
        get() = prefs.getBoolean("whatsapp_automation_enabled", false)
        set(value) { prefs.edit().putBoolean("whatsapp_automation_enabled", value).apply() }

    var whatsAppInboundEnabled: Boolean
        get() = prefs.getBoolean("whatsapp_inbound_enabled", true)
        set(value) { prefs.edit().putBoolean("whatsapp_inbound_enabled", value).apply() }

    var whatsAppFollowUpsEnabled: Boolean
        get() = prefs.getBoolean("whatsapp_followups_enabled", false)
        set(value) { prefs.edit().putBoolean("whatsapp_followups_enabled", value).apply() }

    var whatsAppGroupsEnabled: Boolean
        get() = prefs.getBoolean("whatsapp_groups_enabled", false)
        set(value) { prefs.edit().putBoolean("whatsapp_groups_enabled", value).apply() }

    /** Public Status campaigns require separate, explicit owner consent. */
    var whatsAppStatusEnabled: Boolean
        get() = prefs.getBoolean("whatsapp_status_enabled", false)
        set(value) { prefs.edit().putBoolean("whatsapp_status_enabled", value).apply() }

    var whatsAppStatusIntervalMinutes: Int
        get() = prefs.getInt("whatsapp_status_interval_minutes", 120).coerceIn(30, 10080)
        set(value) { prefs.edit().putInt("whatsapp_status_interval_minutes", value.coerceIn(30, 10080)).apply() }

    /** Inbound customer service may ignore quiet hours; campaigns never do. */
    var whatsAppAlwaysOn: Boolean
        get() = prefs.getBoolean("whatsapp_always_on", false)
        set(value) { prefs.edit().putBoolean("whatsapp_always_on", value).apply() }

    /** Owner's chance to answer an inbound WhatsApp conversation before Amara starts. */
    var whatsAppReplyDelaySeconds: Int
        get() = co.sanaa.agent.core.work.WhatsAppReplyTiming.normalize(
            prefs.getInt("whatsapp_reply_delay_seconds", 30))
        set(value) { prefs.edit().putInt("whatsapp_reply_delay_seconds",
            co.sanaa.agent.core.work.WhatsAppReplyTiming.normalize(value)).apply() }

    /** Explicit permission to store summaries and learning evidence on cards.sanaa.ug. */
    var memoryBackupEnabled: Boolean
        get() = prefs.getBoolean("memory_backup_enabled", false)
        set(value) { prefs.edit().putBoolean("memory_backup_enabled", value).apply() }

    var memoryAutoRestoreEnabled: Boolean
        get() = prefs.getBoolean("memory_auto_restore_enabled", true)
        set(value) { prefs.edit().putBoolean("memory_auto_restore_enabled", value).apply() }

    var lastMemoryBackupAt: Long
        get() = prefs.getLong("last_memory_backup_at", 0L)
        set(value) { prefs.edit().putLong("last_memory_backup_at", value).apply() }

    /**
     * Days before following up on dormant WhatsApp chats.
     * Default 7 days.
     */
    var whatsAppFollowUpDays: Int
        get() = prefs.getInt("whatsapp_follow_up_days", 7)
        set(value) { prefs.edit().putInt("whatsapp_follow_up_days", value.coerceIn(1, 30)).apply() }

    /**
     * Soko auto-sync enabled.
     * Default true.
     */
    var sokoAutoSync: Boolean
        get() = prefs.getBoolean("soko_auto_sync", true)
        set(value) { prefs.edit().putBoolean("soko_auto_sync", value).apply() }

    /**
     * Jiji market scraping enabled.
     * Default false (owner must opt in).
     */
    var jijiScrapingEnabled: Boolean
        get() = prefs.getBoolean("jiji_scraping_enabled", false)
        set(value) { prefs.edit().putBoolean("jiji_scraping_enabled", value).apply() }

    /**
     * Jiji scrape interval in hours.
     * Default 4 hours.
     */
    var jijiScrapeIntervalHours: Int
        get() = prefs.getInt("jiji_scrape_interval_hours", 4)
        set(value) { prefs.edit().putInt("jiji_scrape_interval_hours", value.coerceIn(1, 24)).apply() }

    /** Jumia Uganda visual market capture. Default OFF until the owner enables it. */
    var jumiaIntelligenceEnabled: Boolean
        get() = prefs.getBoolean("jumia_intelligence_enabled", false)
        set(value) { prefs.edit().putBoolean("jumia_intelligence_enabled", value).apply() }

    /**
     * Morning broadcast enabled.
     * Default true.
     */
    var morningBroadcastEnabled: Boolean
        get() = prefs.getBoolean("morning_broadcast_enabled", true)
        set(value) { prefs.edit().putBoolean("morning_broadcast_enabled", value).apply() }

    /**
     * Explicit owner policy authorizing durable retention of unmonitored-contact
     * notification events. Default OFF: unmonitored contacts produce only a minimal
     * redacted notification count and nothing else about them is stored.
     */
    var retainUnmonitoredContactEvents: Boolean
        get() = prefs.getBoolean("retain_unmonitored_contact_events", false)
        set(value) { prefs.edit().putBoolean("retain_unmonitored_contact_events", value).apply() }

    /** Retention window for recorded business activity, in days (owner-adjustable). */
    var retentionDays: Int
        get() = prefs.getInt("retention_days", 90)
        set(value) { prefs.edit().putInt("retention_days", value.coerceIn(7, 730)).apply() }

    /**
     * Maximum screen time per day for the autonomous work loop, in minutes.
     * Default 90 minutes. Owner-adjustable.
     */
    var maxAgentScreenMinutesPerDay: Int
        get() = prefs.getInt("max_agent_screen_minutes_per_day", 90)
        set(value) { prefs.edit().putInt("max_agent_screen_minutes_per_day", value.coerceIn(10, 1440)).apply() }

    var orderThresholdUgx: Long
        get() = prefs.getLong("order_threshold_ugx", 500_000L)
        set(value) { prefs.edit().putLong("order_threshold_ugx", value).apply() }

    fun saveRemoteConfig(json: JSONObject) {
        json.nonBlank("groq_api_key")?.let { groqApiKey = it }
        json.nonBlank("groq_api_key_2")?.let { groqApiKey2 = it }
        json.nonBlank("groq_api_keys")?.let { groqApiKeys = it }
        json.nonBlank("groq_endpoint")?.let { groqEndpoint = it }
        json.nonBlank("groq_model")?.let { groqModel = it }
        json.nonBlank("groq_vision_model")?.let { groqVisionModel = it }
        json.nonBlank("soko_base_url")?.let { sokoBaseUrl = it }
        json.nonBlank("broadcast_time")?.let { broadcastTime = it }
        json.nonBlank("agent_name")?.let { agentName = it }
        json.nonBlank("business_name")?.let { businessName = it }
        json.nonBlank("owner_phone")?.let { ownerPhone = it }
        if (json.has("order_threshold_ugx")) orderThresholdUgx = json.optLong("order_threshold_ugx", 500_000L)
        if (json.has("memory_backup_enabled")) memoryBackupEnabled = json.optBoolean("memory_backup_enabled", false)
        if (json.has("memory_auto_restore_enabled")) memoryAutoRestoreEnabled = json.optBoolean("memory_auto_restore_enabled", true)
        if (json.has("manager_whatsapp")) managerWhatsApp = json.optString("manager_whatsapp").takeUnless { it == "null" }.orEmpty()
        if (json.has("business_brief")) businessBrief = json.optString("business_brief").takeUnless { it == "null" }.orEmpty().take(4000)
        if (json.has("whatsapp_automation_enabled")) whatsAppAutomationEnabled = json.optBoolean("whatsapp_automation_enabled")
        if (json.has("whatsapp_inbound_enabled")) whatsAppInboundEnabled = json.optBoolean("whatsapp_inbound_enabled")
        if (json.has("whatsapp_groups_enabled")) whatsAppGroupsEnabled = json.optBoolean("whatsapp_groups_enabled")
        if (json.has("whatsapp_followups_enabled")) whatsAppFollowUpsEnabled = json.optBoolean("whatsapp_followups_enabled")
        if (json.has("tiktok_test_mode")) tikTokTestMode = json.optBoolean("tiktok_test_mode")
        if (json.has("tiktok_comments_enabled")) tikTokCommentsEnabled = json.optBoolean("tiktok_comments_enabled")
        if (json.has("tiktok_social_enabled")) tikTokSocialEnabled = json.optBoolean("tiktok_social_enabled")
        if (json.has("tiktok_stories_enabled")) tikTokStoriesEnabled = json.optBoolean("tiktok_stories_enabled")
        if (json.has("tiktok_notification_replies_enabled")) tikTokNotificationRepliesEnabled = json.optBoolean("tiktok_notification_replies_enabled")
        if (json.has("remote_command_revision")) remoteCommandRevision = json.optLong("remote_command_revision", 0L)
        if (json.has("remote_work_paused")) remoteWorkPaused = json.optBoolean("remote_work_paused", false)
        if (json.has("system_lockout")) systemLockout = json.optBoolean("system_lockout", false)
        if (json.has("system_lockout_reason")) systemLockoutReason = json.optString("system_lockout_reason", "")
        json.optJSONArray("whatsapp_groups")?.let { whatsAppGroupsJson = it.toString() }
        json.optJSONArray("monitored_whatsapp")?.let { monitoredWhatsAppJson = it.toString() }
    }

    var remoteCommandRevision: Long
        get() = prefs.getLong("remote_command_revision", 0L)
        set(value) { prefs.edit().putLong("remote_command_revision", value).apply() }

    var remoteWorkPaused: Boolean
        get() = prefs.getBoolean("remote_work_paused", false)
        set(value) { prefs.edit().putBoolean("remote_work_paused", value).apply() }

    var systemLockout: Boolean
        get() = prefs.getBoolean("system_lockout", false)
        set(value) { prefs.edit().putBoolean("system_lockout", value).apply() }

    var systemLockoutReason: String
        get() = prefs.getString("system_lockout_reason", "") ?: ""
        set(value) { prefs.edit().putString("system_lockout_reason", value.take(240)).apply() }

    fun monitoredWhatsAppTargets(): Set<String> = runCatching {
        val array = org.json.JSONArray(monitoredWhatsAppJson)
        buildSet { for (index in 0 until array.length()) add(array.optString(index).trim()) }.filter(String::isNotBlank).toSet()
    }.getOrDefault(emptySet())

    private fun stringPreference(key: String, default: String = "") = object : kotlin.properties.ReadWriteProperty<Any?, String> {
        override fun getValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>) = prefs.getString(key, default) ?: default
        override fun setValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>, value: String) {
            prefs.edit().putString(key, value).apply()
        }
    }

    private fun JSONObject.nonBlank(key: String) = optString(key).takeIf { it.isNotBlank() }

    companion object {
        const val DEFAULT_ENDPOINT = "https://api.groq.com/openai/v1/chat/completions"
        const val DEFAULT_MODEL = "openai/gpt-oss-120b"
        const val DEFAULT_SOKO_URL = "https://soko24.co/api"
        const val DEFAULT_BACKEND_URL = "https://cards.sanaa.ug/api/agent"
    }
}
