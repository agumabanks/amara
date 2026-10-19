package co.sanaa.agent.actions

/** Observed TikTok resource variants; unknown controls remain unavailable. */
internal object TikTokSocialControls {
    private val aliases = mapOf(
        "profile_name" to listOf("t0u", "su7", "t4g", "t7l", "t_3", "t8f"),
        "global_search" to listOf("k9z", "k_8", "vhf", "kap", "k_g"),
        "hu0" to listOf("hvg", "hvp"),
        "bs5" to listOf("bse", "bsa"),
        // OPPO expanded post/header observed on 30 September 2026.
        // Keep comments in f15 separate from the actual caption control.
        "efv" to listOf("eir", "ej4", "ejj"),
        "f15" to listOf("f41", "f4d", "f4t"),
        "ywb" to listOf("z55", "z9p"),
        "l8h" to listOf("lcl", "lej", "v_touch_area"),
        "eg4" to listOf("ej0", "ejc", "ejs"),
        "cz_" to listOf("d1h", "d1m"),
        "ekn" to listOf("enj", "enw", "eob"),
        "comment_header" to listOf("wk7"),
        "oeg" to listOf("ok0"),
        // Full text-post viewer observed on OPPO, 19 October. Read-only fields.
        "k2w" to listOf("k3j"),
        "skr" to listOf("soa"),
    )
    fun ids(id: String): List<String> = listOf(id) + aliases[id].orEmpty()
    fun globalSearch(id: String, label: String): Boolean =
        id.startsWith("${TikTokSoundSelection.PACKAGE}:id/") && id.substringAfter(":id/") in ids("global_search") &&
            (label.equals("Search",true) || (id.endsWith(":id/k_8") || id.endsWith(":id/kap")) && label.isBlank())
}
