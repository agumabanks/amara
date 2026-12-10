package co.sanaa.agent.modules

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class SquareAdRotationTest {
    private val context=ApplicationProvider.getApplicationContext<Context>()
    private val ad=AmaraAdSpec("Date Stamp","UGX 85,000 / Pc","+256706272481","Sanaa Media")
    @Test fun shuffledCyclesCoverEveryDesignAndBalanceThemesWithoutRepeats() {
        context.getSharedPreferences("square_ad_rotation",0).edit().clear().commit()
        val rotation=SquareAdRotation(context,Random(73))
        val choices=(0 until 30).map { rotation.choose(ad,"shop-A","work-$it") }
        choices.chunked(5).forEach { assertEquals(SquareAdRotation.DESIGNS.toSet(),it.map { a->a.template }.toSet()) }
        choices.zipWithNext().forEach { (a,b)->assertNotEquals(a.template,b.template);assertNotEquals(a.background,b.background) }
        assertEquals(15,choices.count { it.background==0 });assertEquals(15,choices.count { it.background==1 })
        assertTrue(choices.all { it.aspect=="square" && it.format=="photo" && it.motion==null && it.price==ad.price && it.whatsapp==ad.whatsapp })
    }
    @Test fun retriesAndRestartRetainBoundDesignAndOtherShopsDoNotChangeIt() {
        context.getSharedPreferences("square_ad_rotation",0).edit().clear().commit()
        val first=SquareAdRotation(context,Random(9)).choose(ad,"shop-A","first")
        val restarted=SquareAdRotation(context,Random(99))
        repeat(12) { restarted.choose(ad,"shop-A","next-$it");restarted.choose(ad,"shop-B","next-$it") }
        assertEquals(first,restarted.choose(ad,"shop-A","first"))
        assertEquals(first,AmaraAdSpec.fromJson(first.toJson()))
    }
}
