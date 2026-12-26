package co.sanaa.agent.actions

import android.content.Context
import android.graphics.Typeface

/** Bundled OFL fonts: offline, shared by production and local previews. */
object SanaaFonts {
    @Volatile private var faces: Map<String, Typeface>? = null
    fun initialize(context: Context) {
        if (faces != null) return
        synchronized(this) {
            if (faces == null) faces = listOf("Barlow-Regular", "Barlow-SemiBold", "Barlow-ExtraBold", "BarlowCondensed-Bold")
                .associateWith { Typeface.createFromAsset(context.assets, "fonts/sanaa/$it.ttf") }
        }
    }
    internal fun productFace(weight: String, condensed: Boolean): Typeface =
        faces?.get(if (condensed) "BarlowCondensed-Bold" else "Barlow-$weight")
            ?: Typeface.create(if (condensed) "sans-serif-condensed" else "sans-serif", Typeface.BOLD)

    fun face(weight: String = "SemiBold", condensed: Boolean = false): Typeface =
        requireNotNull(faces) { "Sanaa fonts are not initialized" }
            .getValue(if (condensed) "BarlowCondensed-Bold" else "Barlow-$weight")
}
