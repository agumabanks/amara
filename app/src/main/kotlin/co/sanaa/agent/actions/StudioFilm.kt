package co.sanaa.agent.actions

import kotlin.math.*

/** A single thirty-second edit clock for gallery cuts, copy, light and audio.
 * Keep an unhurried opening and at least four seconds of contact hold. */
internal object StudioFilm {
    const val FIRST_CUT=4.8f
    const val SECOND_CUT=10.6f
    const val RETURN=22.5f
    const val PRICE=23.4f
    const val CONTACT=25.3f
    val preview=listOf(1.2f,3.8f,7.2f,16.3f,24.7f,29.8f)

    data class Beat(val outgoing:Int, val incoming:Int, val mix:Float, val progress:Float)
    fun smooth(t:Float)=t.coerceIn(0f,1f).let { it*it*(3-2*it) }
    fun pulse(t:Float,start:Float,end:Float,fade:Float)=smooth((t-start)/fade)*smooth((end-t)/fade)
    fun interval(count:Int)=when(count) {
        2 -> SECOND_CUT-FIRST_CUT
        else -> (RETURN-FIRST_CUT)/max(1,count-1)
    }
    fun beat(t:Float,count:Int):Beat {
        require(count>0)
        if(t<FIRST_CUT) return Beat(0,0,1f,t/FIRST_CUT)
        if(count==1) return Beat(0,0,1f,1f)
        // Let two-shot stories return to the whole offering before the spec sequence.
        if(count==2 && t>=SECOND_CUT) return Beat(1,0,smooth((t-SECOND_CUT)/.72f),1f)
        if(t>=RETURN) return Beat(count-1,0,smooth((t-RETURN)/.72f),1f)
        val duration=interval(count)
        val index=min(count-1,1+((t-FIRST_CUT)/duration).toInt())
        val local=t-FIRST_CUT-(index-1)*duration
        return Beat(index-1,index,smooth(local/min(.68f,duration*.34f)),local/duration)
    }

    fun focus(t:Float,count:Int,progress:Float):Float {
        if (t<FIRST_CUT || t>=RETURN) return 0f
        return when {
            count<=2 -> pulse(t,5.25f,SECOND_CUT,1.42f)+.88f*pulse(t,12.4f,22.2f,2.4f)
            count<=6 -> pulse(progress,.13f,.99f,.29f)
            else -> .35f*pulse(progress,.30f,.99f,.29f)
        }
    }
}
