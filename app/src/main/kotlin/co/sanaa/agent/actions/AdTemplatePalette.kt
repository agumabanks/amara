package co.sanaa.agent.actions

import android.graphics.Color

/** Inks and papers used by the square and vertical editions of each campaign. */
internal class AdTemplatePalette(val ink:Int, val paper:Int, val accent:Int, val tint:Int) {
    companion object {
        private val evergreen = AdTemplatePalette(Color.rgb(17,41,35), Color.rgb(247,247,234), Color.rgb(154,229,148), Color.rgb(220,235,214))
        private val cobalt = AdTemplatePalette(Color.rgb(23,34,73), Color.rgb(246,247,255), Color.rgb(163,189,255), Color.rgb(222,229,252))
        private val ember = AdTemplatePalette(Color.rgb(55,25,27), Color.rgb(255,245,230), Color.rgb(255,166,113), Color.rgb(249,218,192))
        private val plum = AdTemplatePalette(Color.rgb(48,31,61), Color.rgb(250,244,248), Color.rgb(226,183,241), Color.rgb(236,219,234))

        fun forTemplate(template:String) = when(template.removePrefix("square-")) {
            "poster","split","offer-ribbon" -> ember
            "showcase","studio","offer-spotlight" -> cobalt
            "editorial","framed" -> plum
            else -> evergreen
        }
    }
}
