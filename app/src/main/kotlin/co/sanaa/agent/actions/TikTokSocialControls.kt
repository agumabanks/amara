package co.sanaa.agent.actions

/** Observed TikTok resource variants; unknown controls remain unavailable. */
internal object TikTokSocialControls {
    private val aliases = mapOf(
        "profile_name" to listOf("t0u", "su7", "t4g", "t7l", "t_3", "t8f", "tbv"),
        "global_search" to listOf("k9z", "k_8", "vhf", "kap", "k_g", "kax", "kf7"),
        "hu0" to listOf("hvg", "hvp", "hx4", "hy0", "i2t"),
        "bs5" to listOf("bse", "bsa", "btv", "btn", "c0_"),
        // OPPO expanded post/header observed on 30 September 2026.
        // Keep comments in f15 separate from the actual caption control.
        "efv" to listOf("eir", "ej4", "ejj"),
        "f15" to listOf("f41", "f4d", "f4t", "f62", "f6n"),
        "ywb" to listOf("z55", "z9p"),
        "l8h" to listOf("lcl", "lej", "v_touch_area", "srw"),
        "eg4" to listOf("ej0", "ejc", "ejs", "ekm", "ss6", "el7", "erj"),
        "cz_" to listOf("d1h", "d1m", "d1q"),
        "ekn" to listOf("enj", "enw", "eob", "ep7", "eog", "eps"),
        "comment_header" to listOf("wk7", "wla"),
        "oeg" to listOf("ok0"),
        // Full text-post viewer observed on OPPO, 19 October. Read-only fields.
        "k2w" to listOf("k3j"),
        "skr" to listOf("soa"),
    )
    fun ids(id: String): List<String> = listOf(id) + aliases[id].orEmpty()
    fun globalSearch(id: String, label: String): Boolean =
        id.startsWith("${TikTokSoundSelection.PACKAGE}:id/") && id.substringAfter(":id/") in ids("global_search") &&
            (label.equals("Search", true) ||
                (id.substringAfter(":id/") in setOf("k_8", "kap", "kax") && label.isBlank()))
}
