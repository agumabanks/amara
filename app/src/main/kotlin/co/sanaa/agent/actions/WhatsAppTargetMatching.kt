package co.sanaa.agent.actions

/** Exact names, or full phone numbers differing only in display punctuation. */
internal object WhatsAppTargetMatching {
    fun phone(value: String): String? {
        val clean = value.trim().replace(Regex("[\\p{Cf}]"), "")
        if (clean.isBlank() || clean.any { !it.isDigit() && it !in "+()- ." }) return null
        val digits = clean.filter(Char::isDigit)
        return when {
            digits.startsWith("0") && digits.length == 10 -> "256" + digits.drop(1)
            digits.length in 10..15 -> digits
            else -> null
        }
    }

    fun isTruncated(value: String): Boolean = value.trimEnd().let { it.endsWith("…") || it.endsWith("...") }

    /** Only an explicit group icon label establishes a discovered group identity. */
    fun fullGroupName(description: String): String? = description
        .takeIf { it.endsWith(", group profile icon") }
        ?.removeSuffix(", group profile icon")?.trim()
        ?.takeIf { it.isNotBlank() && !isTruncated(it) }

    /** A full accessibility icon label locates its row; the opened chat must still be verified. */
    fun groupIconMatches(description: String, requested: String): Boolean =
        description.endsWith(", group profile icon") &&
            matches(description.removeSuffix(", group profile icon"), requested)

    /** A thumbnail is only a search locator, never evidence that a contact is a group. */
    fun searchThumbnailMatches(description: String, requested: String): Boolean =
        groupIconMatches(description, requested) ||
            (description.endsWith(" picture") && matches(description.removeSuffix(" picture"), requested)) ||
            statusThumbnailMatches(description, requested)

    fun statusThumbnailMatches(description:String,requested:String):Boolean {
        val label=Regex("(.+)'s status[.] ([1-9][0-9]*) new (update|updates)").matchEntire(description) ?: return false
        val singular=label.groupValues[2]=="1"
        return singular==(label.groupValues[3]=="update") && matches(label.groupValues[1],requested)
    }

    /** After its updates were viewed the tablet changed a full photo label
     * to zero unread. Only use this for locating the adjacent truncated title
     * in an already query-bound result panel. It is not proof of an update. */
    fun seenStatusRow(description:String,title:String,requested:String):Boolean {
        if(requested.isBlank() || isTruncated(requested) || !title.endsWith("…"))return false
        val prefix=title.dropLast(1)
        return prefix.length>=4 && prefix.length<requested.length && requested.startsWith(prefix) &&
            description=="$requested's status. 0 new updates"
    }

    /** Search text is only a locator. Never use this prefix as delivery identity. */
    fun searchQuery(value: String): String = value.trim().replace(Regex("(?:\\.\\.\\.|…)\\s*$"), "").trimEnd()

    fun searchQueries(value: String): List<String> {
        val full = searchQuery(value)
        val words = Regex("[\\p{L}\\p{N}]+").findAll(full).map { it.value }.filter { it.length >= 2 }.toList()
        // Punctuation and long prefixes often yield no chat rows. Use one
        // contiguous token for discovery only. Never pass it to the verifier.
        val locator=words.filter { it.length>=4 && it.any(Char::isLetter) }
            .maxByOrNull { it.length }
        return listOfNotNull(full,locator).filter { it.isNotBlank() }.distinct()
    }

    fun matches(observed: String, requested: String): Boolean {
        fun normalize(value: String) = java.text.Normalizer.normalize(value, java.text.Normalizer.Form.NFC)
            .replace(Regex("[\\p{Cf}]"), "").replace(Regex("[\\s\\u00a0]+"), " ").trim()
        val wanted = normalize(requested)
        val actual = normalize(observed)
        if (wanted.isEmpty() || isTruncated(wanted) || isTruncated(actual)) return false
        if (actual.equals(wanted, ignoreCase = true)) return true
        val number = phone(wanted) ?: return false
        return phone(actual) == number
    }
}

/** Conservative matching for the message that launched an exact WhatsApp route. */
internal object WhatsAppOriginText {
    private fun clean(value: String) = java.text.Normalizer.normalize(value, java.text.Normalizer.Form.NFC)
        .replace(Regex("[\\p{Cf}]"), "")
        .replace(Regex("[\\s\\p{Z}]+"), " ")
        .trim()

    fun matches(observed: String, requested: String): Boolean {
        val actual = clean(observed)
        val wanted = clean(requested)
        return actual.isNotBlank() && actual == wanted
    }

    /** A WhatsApp photo/video notification prefixes its caption with a media icon.
     * Remove only that transport prefix, and only for a proven media message row. */
    fun matchesMediaCaption(observed: String, requested: String, mediaRow: Boolean): Boolean {
        if(matches(observed,requested))return true
        if(!mediaRow)return false
        val full=clean(requested)
        val caption=sequenceOf("📷 ","📹 ").firstOrNull(full::startsWith)?.let { full.removePrefix(it) } ?: return false
        return caption.isNotBlank() && matches(observed,caption)
    }

    /** Locate a collapsed caption only when its own row contains media. */
    fun expandableMediaPrefix(observed: String, requested: String, mediaRow: Boolean): Boolean {
        if (expandablePrefix(observed, requested)) return true
        if (!mediaRow) return false
        val full = clean(requested)
        val caption = sequenceOf("📷 ", "📹 ").firstOrNull(full::startsWith)
            ?.let(full::removePrefix) ?: return false
        return expandablePrefix(observed, caption)
    }

    /** A collapsed prefix locates the row to expand, but never proves the full incoming message. */
    fun expandablePrefix(observed: String, requested: String): Boolean {
        val actual = clean(observed)
        val wanted = clean(requested)
        val prefix = actual.replace(
            Regex("(?:\\.\\.\\.|…)\\s*Read more$", RegexOption.IGNORE_CASE),
            "",
        ).trimEnd()
        return prefix != actual && prefix.length >= 64 && wanted.length > prefix.length &&
            wanted.startsWith(prefix)
    }
}
