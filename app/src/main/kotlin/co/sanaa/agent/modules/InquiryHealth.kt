package co.sanaa.agent.modules

/** Old customer notices stay in Work and in issue history. Only the live
 * operational summary excludes them. Never age out a device or policy hold. */
internal object InquiryHealth {
    private const val DAY=86_400_000L
    private val notice=Regex("(protected-inquiry|unfinished-whatsapp):[a-f0-9]{64}")
    fun historical(row:Map<*,*>,now:Long):Boolean {
        val at=(row["observedAt"] as? Number)?.toLong() ?: return false
        return at>0L && now>=at && now-at>=DAY &&
            notice.matches(row["id"] as? String ?: return false) &&
            row["global"]==false && row["managerReport"]==false &&
            row["category"]=="GENERIC" && row["failure_class"]=="" &&
            !row["reason"]?.toString().isNullOrBlank()
    }

    fun retained(loop:Map<*,*>,now:Long):List<String> =
        (loop["blockers"] as? List<*>).orEmpty().filterIsInstance<Map<*,*>>()
            .filter { historical(it,now) }.map { "${it["task"] ?: "Work"}: ${it["reason"]}" }
}
