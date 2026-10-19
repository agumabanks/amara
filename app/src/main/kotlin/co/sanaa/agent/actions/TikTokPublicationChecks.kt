package co.sanaa.agent.actions

import co.sanaa.agent.core.ContentHashing

internal object TikTokPublicationChecks {
    fun matches(frame: TikTokSoundSelection.Frame?, caption: String, emptyCommentPlaceholder:Boolean=false): Boolean {
        if (frame == null || frame.packageName != TikTokSoundSelection.PACKAGE) return false
        val nodes = frame.nodes.filter(frame::usable)
        val expected = ContentHashing.normalize(caption)
        if (expected.isBlank()) return false
        if(nodes.any{it.editable}) {
            // The captured published-post reader contains an empty comment input.
            // Its coherent caption/creator/count/close layout and native hint prove
            // read-only content. A typed input or composer still fails closed.
            val expanded=TikTokExpandedReaderEvidence.read(frame,emptyCommentPlaceholder) ?: return false
            return ContentHashing.normalize(expanded.caption)==expected
        }
        val postControls = nodes.any { it.description.startsWith("Share video", true) }
        return postControls && nodes.any {
            !it.editable && ContentHashing.normalize(it.text) == expected
        }
    }
}
