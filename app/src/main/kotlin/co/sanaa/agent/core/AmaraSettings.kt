package co.sanaa.agent.core

import android.content.Context

/**
 * AmaraSettings — Unified owner-controllable settings.
 * All configurable parameters in one place.
 * 
 * The Flutter UI reads/writes these via MethodChannel.
 * Settings are persisted in SecureConfig.
 */
class AmaraSettings(private val context: Context, useEncryptedPrefs: Boolean = true,
    private val config: SecureConfig = SecureConfig(context, useEncryptedPrefs)) {
    private val power = OwnerPower(context)
    private val creativeQuality=CreativeQualityHold(context)
    private val cyclePrefs=context.getSharedPreferences("business_activity_cycle",Context.MODE_PRIVATE)
    private val instagram=co.sanaa.agent.core.instagram.InstagramSettings(context)
    private val shorts = co.sanaa.agent.core.shorts.ShortsSettings(context)

    // --- TikTok Settings ---
    
    enum class TikTokInterval(val minutes: Long, val label: String) {
        MIN_10(10, "10 min"),
        MIN_19(19, "19 min"),
        MIN_30(30, "30 min"),
        HOUR_1(60, "1 hour"),
        HOUR_2(120, "2 hours"),
        HOUR_4(240, "4 hours"),
        HOUR_8(480, "8 hours");

        companion object {
            fun fromMinutes(m: Long) = entries.firstOrNull { it.minutes == m } ?: HOUR_4
        }
    }

    var tikTokEnabled: Boolean
        get() = config.tikTokTestMode
        set(value) { config.tikTokTestMode = value }

    var tikTokInterval: TikTokInterval
        get() = TikTokInterval.fromMinutes(config.tikTokPostIntervalMinutes)
        set(value) { config.tikTokPostIntervalMinutes = value.minutes }

    var tikTokDailyCap: Int
        get() = config.tikTokDailyCap
        set(value) { config.tikTokDailyCap = value.coerceIn(1, 144) }

    var tikTokAlwaysOn: Boolean
        get() = config.tikTokAlwaysOn
        set(value) { config.tikTokAlwaysOn = value }

    var tikTokSocialEnabled: Boolean
        get() = config.tikTokSocialEnabled
        set(value) { config.tikTokSocialEnabled = value }

    var tikTokCommentsEnabled: Boolean
        get() = config.tikTokCommentsEnabled
        set(value) { config.tikTokCommentsEnabled = value }

    // --- WhatsApp Settings ---

    var whatsAppEnabled: Boolean
        get() = config.whatsAppAutomationEnabled
        set(value) { config.whatsAppAutomationEnabled = value }

    var whatsAppFollowUpDays: Int
        get() = config.whatsAppFollowUpDays
        set(value) { config.whatsAppFollowUpDays = value.coerceIn(1, 30) }

    var whatsAppInboundEnabled: Boolean
        get() = config.whatsAppInboundEnabled
        set(value) { config.whatsAppInboundEnabled = value }

    var whatsAppFollowUpsEnabled: Boolean
        get() = config.whatsAppFollowUpsEnabled
        set(value) { config.whatsAppFollowUpsEnabled = value }

    var whatsAppGroupsEnabled: Boolean
        get() = config.whatsAppGroupsEnabled
        set(value) { config.whatsAppGroupsEnabled = value }

    var whatsAppStatusEnabled: Boolean
        get() = config.whatsAppStatusEnabled
        set(value) { config.whatsAppStatusEnabled = value }

    var whatsAppStatusIntervalMinutes: Int
        get() = config.whatsAppStatusIntervalMinutes
        set(value) { config.whatsAppStatusIntervalMinutes = value }

    var whatsAppAlwaysOn: Boolean
        get() = config.whatsAppAlwaysOn
        set(value) { config.whatsAppAlwaysOn = value }

    var whatsAppReplyDelaySeconds: Int
        get() = config.whatsAppReplyDelaySeconds
        set(value) { config.whatsAppReplyDelaySeconds = value }

    var memoryBackupEnabled: Boolean
        get() = config.memoryBackupEnabled
        set(value) { config.memoryBackupEnabled = value }

    var memoryAutoRestoreEnabled: Boolean
        get() = config.memoryAutoRestoreEnabled
        set(value) { config.memoryAutoRestoreEnabled = value }

    // --- Soko Settings ---

    var sokoAutoSync: Boolean
        get() = config.sokoAutoSync
        set(value) { config.sokoAutoSync = value }

    // --- Jiji/Market Settings ---

    var jijiScrapingEnabled: Boolean
        get() = config.jijiScrapingEnabled
        set(value) { config.jijiScrapingEnabled = value }

    var jijiScrapeIntervalHours: Int
        get() = config.jijiScrapeIntervalHours
        set(value) { config.jijiScrapeIntervalHours = value.coerceIn(1, 24) }

    var jumiaIntelligenceEnabled: Boolean
        get() = config.jumiaIntelligenceEnabled
        set(value) { config.jumiaIntelligenceEnabled = value }

    /** Explicit privacy consent required before Jumia screenshots leave the device. */
    var visionConsent: Boolean
        get() = config.visionConsent
        set(value) { config.visionConsent = value }

    // --- Broadcast Settings ---

    var morningBroadcastEnabled: Boolean
        get() = config.morningBroadcastEnabled
        set(value) { config.morningBroadcastEnabled = value }

    var broadcastTime: String
        get() = config.broadcastTime
        set(value) { config.broadcastTime = value }

    // --- General Settings ---

    var maxScreenMinutesPerDay: Int
        get() = config.maxAgentScreenMinutesPerDay
        set(value) { config.maxAgentScreenMinutesPerDay = value.coerceIn(10, 1440) }

    var quietHoursStart: String
        get() = config.quietHoursStart
        set(value) { config.quietHoursStart = value }

    var quietHoursEnd: String
        get() = config.quietHoursEnd
        set(value) { config.quietHoursEnd = value }

    var nightlyDoctorEnabled: Boolean
        get() = config.nightlyDoctorEnabled
        set(value) { config.nightlyDoctorEnabled = value }

    /**
     * Get all settings as a map for the Flutter UI.
     */
    fun managerPendingUpdates(): List<String> =
        (ManagerConsultations(context).pending(TerminalShopIdentity.observedScopeHint(context).orEmpty()) +
            ManagerDigest(context).preview(TerminalShopIdentity.observedScopeHint(context).orEmpty(),config.managerWhatsApp)).distinct()

    internal fun managerUpdatesSnapshot() = ScopedManagerUpdates.read(
        scope = { TerminalShopIdentity.observedScopeHint(context) },
        updates = { scope -> (ManagerConsultations(context).pending(scope) +
            ManagerDigest(context).preview(scope, config.managerWhatsApp)).distinct() })

    fun managerUpdatesScopeHash(): String = TerminalShopIdentity.observedScopeHint(context)
        ?.let(ContentHashing::hash).orEmpty()

    fun getAll(includeManagerUpdates: Boolean = true): Map<String, Any> = shorts.all(
        // Read the same cadence without constructing the complete automation runtime.
        intervalOverride = if (cyclePrefs.getBoolean("enabled", false))
            co.sanaa.agent.core.work.TikTokCadence(context).effectiveIntervalMinutes(config.tikTokPostIntervalMinutes).toInt()
            else null,
    ) + instagram.all() +
        (if (includeManagerUpdates) mapOf("managerPendingUpdates" to managerPendingUpdates()) else emptyMap()) + mapOf(
            "managerUpdatesScope" to managerUpdatesScopeHash(),
        "amaraOn" to power.isOn(),
        "businessActivityCycleEnabled" to cyclePrefs.getBoolean("enabled",false),
        "publicAdWhatsApp" to config.publicAdWhatsApp,
        "tikTokNotificationRepliesEnabled" to config.tikTokNotificationRepliesEnabled,
        "tikTokEnabled" to tikTokEnabled,
        "tikTokStoriesEnabled" to config.tikTokStoriesEnabled,
        "tikTokIntervalMinutes" to tikTokInterval.minutes,
        "tikTokIntervalLabel" to tikTokInterval.label,
        "tikTokDailyCap" to tikTokDailyCap,
        "tikTokAlwaysOn" to tikTokAlwaysOn,
        "tikTokCommentsEnabled" to tikTokCommentsEnabled,
        "tikTokSocialEnabled" to tikTokSocialEnabled,
        "managerWhatsApp" to config.managerWhatsApp,
        "managerReportCadence" to config.managerReportCadence,
        "managerReportHour" to config.managerReportHour,
        "managerReportDay" to config.managerReportDay,
        "whatsAppEnabled" to whatsAppEnabled,
        "whatsAppInboundEnabled" to whatsAppInboundEnabled,
        "whatsAppFollowUpsEnabled" to whatsAppFollowUpsEnabled,
        "whatsAppGroupsEnabled" to whatsAppGroupsEnabled,
        "whatsAppStatusEnabled" to whatsAppStatusEnabled,
        "whatsAppStatusIntervalMinutes" to whatsAppStatusIntervalMinutes,
        "whatsAppAlwaysOn" to whatsAppAlwaysOn,
        "whatsAppReplyDelaySeconds" to whatsAppReplyDelaySeconds,
        "whatsAppFollowUpDays" to whatsAppFollowUpDays,
        "memoryBackupEnabled" to memoryBackupEnabled,
        "operationalReportingEnabled" to config.operationalReportingEnabled,
        "telemetryOptIn" to config.telemetryOptIn,
        "memoryAutoRestoreEnabled" to memoryAutoRestoreEnabled,
        "lastMemoryBackupAt" to config.lastMemoryBackupAt,
        "sokoAutoSync" to sokoAutoSync,
        "jijiScrapingEnabled" to jijiScrapingEnabled,
        "jijiScrapeIntervalHours" to jijiScrapeIntervalHours,
        "jumiaIntelligenceEnabled" to jumiaIntelligenceEnabled,
        "visionConsent" to visionConsent,
        "groqVisionModel" to config.groqVisionModel,
        "morningBroadcastEnabled" to morningBroadcastEnabled,
        "broadcastTime" to broadcastTime,
        "maxScreenMinutesPerDay" to maxScreenMinutesPerDay,
        "quietHoursStart" to quietHoursStart,
        "quietHoursEnd" to quietHoursEnd,
        "nightlyDoctorEnabled" to nightlyDoctorEnabled,
        "adPublishingHold" to creativeQuality.active,
        "adPublishingHoldReason" to if(creativeQuality.active) CreativeQualityHold.REASON else "",
        "maxRetryCooldownMinutes" to config.maxRetryCooldownMinutes,
    )

    /**
     * Update a setting by key.
     */
    fun set(key: String, value: Any): Boolean {
        if (key.startsWith("instagram")) return runCatching { instagram.set(key,value) }.getOrDefault(false)
        if (key.startsWith("youtube")) return runCatching { shorts.set(key, value) }.getOrDefault(false)
        return try {
            when (key) {
                "amaraOn" -> power.setOn(value as Boolean)
                "adPublishingHold" -> creativeQuality.setPaused(value as Boolean)
                "managerWhatsApp" -> {
                    val raw=value as? String ?: return false
                    config.managerWhatsApp=if(raw.isBlank()) "" else co.sanaa.agent.modules.AmaraAdSpec.phone(raw) ?: return false
                }
                "managerReportCadence" -> { val cadence=value as? String ?: return false
                    if(cadence !in setOf("daily","weekly","off"))return false
                    config.managerReportCadence=cadence }
                "managerReportHour" -> { val hour=(value as Number).toInt();if(hour !in 0..23)return false;config.managerReportHour=hour }
                "managerReportDay" -> { val day=(value as Number).toInt();if(day !in 1..7)return false;config.managerReportDay=day }
                "tikTokNotificationRepliesEnabled" -> config.tikTokNotificationRepliesEnabled = value as Boolean
                "publicAdWhatsApp" -> {
                    val raw = value as? String ?: return false
                    config.publicAdWhatsApp = if (raw.isBlank()) "" else co.sanaa.agent.modules.AmaraAdSpec.phone(raw) ?: return false
                }
                "maxRetryCooldownMinutes" -> config.maxRetryCooldownMinutes = (value as Number).toInt()
                "operationalReportingEnabled" -> config.operationalReportingEnabled = value as Boolean
                "telemetryOptIn" -> config.telemetryOptIn = value as Boolean
                "tikTokEnabled" -> tikTokEnabled = value as Boolean
                "tikTokIntervalMinutes" -> tikTokInterval = TikTokInterval.fromMinutes((value as Number).toLong())
                "tikTokDailyCap" -> tikTokDailyCap = (value as Number).toInt()
                "tikTokStoriesEnabled" -> config.tikTokStoriesEnabled = value as Boolean
                "tikTokAlwaysOn" -> tikTokAlwaysOn = value as Boolean
                "tikTokCommentsEnabled" -> tikTokCommentsEnabled = value as Boolean
                "tikTokSocialEnabled" -> tikTokSocialEnabled = value as Boolean
                "whatsAppEnabled" -> whatsAppEnabled = value as Boolean
                "whatsAppInboundEnabled" -> whatsAppInboundEnabled = value as Boolean
                "whatsAppFollowUpsEnabled" -> whatsAppFollowUpsEnabled = value as Boolean
                "whatsAppGroupsEnabled" -> whatsAppGroupsEnabled = value as Boolean
                "whatsAppStatusEnabled" -> whatsAppStatusEnabled = value as Boolean
                "whatsAppStatusIntervalMinutes" -> whatsAppStatusIntervalMinutes = (value as Number).toInt()
                "whatsAppAlwaysOn" -> whatsAppAlwaysOn = value as Boolean
                "whatsAppReplyDelaySeconds" -> whatsAppReplyDelaySeconds = (value as Number).toInt()
                "whatsAppFollowUpDays" -> whatsAppFollowUpDays = (value as Number).toInt()
                "memoryBackupEnabled" -> memoryBackupEnabled = value as Boolean
                "memoryAutoRestoreEnabled" -> memoryAutoRestoreEnabled = value as Boolean
                "sokoAutoSync" -> sokoAutoSync = value as Boolean
                "jijiScrapingEnabled" -> jijiScrapingEnabled = value as Boolean
                "jijiScrapeIntervalHours" -> jijiScrapeIntervalHours = (value as Number).toInt()
                "jumiaIntelligenceEnabled" -> jumiaIntelligenceEnabled = value as Boolean
                "visionConsent" -> visionConsent = value as Boolean
                "groqVisionModel" -> {
                    val model = (value as String).trim()
                    require(model.isEmpty() || model.matches(Regex("[A-Za-z0-9._/-]{1,160}")))
                    config.groqVisionModel = model
                }
                "morningBroadcastEnabled" -> morningBroadcastEnabled = value as Boolean
                "broadcastTime" -> broadcastTime = value as String
                "maxScreenMinutesPerDay" -> maxScreenMinutesPerDay = (value as Number).toInt()
                "quietHoursStart" -> quietHoursStart = value as String
                "quietHoursEnd" -> quietHoursEnd = value as String
                "nightlyDoctorEnabled" -> nightlyDoctorEnabled = value as Boolean
                else -> return false
            }
            true
        } catch (e: Exception) {
            false
        }
    }
}
