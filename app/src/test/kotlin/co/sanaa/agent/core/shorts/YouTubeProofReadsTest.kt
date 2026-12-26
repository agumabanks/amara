package co.sanaa.agent.core.shorts

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class YouTubeProofReadsTest {
    private val prefs get()=ApplicationProvider.getApplicationContext<Context>()
        .getSharedPreferences("read_budget_test",Context.MODE_PRIVATE)
    private fun video(id:String)=PublicYouTubeProof.Video(id,"channel","@shop","title","caption",12,true)

    @Test fun samePublicInventoryStopsAtFourEvenAfterRestartAndOtherWorkContinues() {
        prefs.edit().clear().commit()
        val hash="a".repeat(64)
        repeat(4) { i -> assertEquals(i+1,YouTubeProofReads(prefs).reserve("1:2",hash,10L,20L+i)) }
        assertNull(YouTubeProofReads(prefs).reserve("1:2",hash,10L,900L))
        assertEquals(1,YouTubeProofReads(prefs).reserve("1:2","b".repeat(64),10L,900L))
        assertNull(YouTubeProofReads(prefs).reserve("1:2",hash,10L,86400011L))
        assertNull(YouTubeProofReads(prefs).reserve("1:2",hash,20L,19L))
        assertNull(YouTubeProofReads(prefs).reserve("",hash,20L,21L))
    }

    @Test fun brokenOrMismatchedCandidateDoesNotHideTheMatchingVideo() = runBlocking {
        var faults=0
        val visited=mutableListOf<String>()
        val matched=YouTubeProofReads(prefs).visit(listOf("broken","wrong","good","other"),{
            when(it) {
                "broken" -> throw java.io.IOException()
                "wrong" -> video("different")
                else -> video(it)
            }
        }, { faults++ }) { visited.add(it.id);it.id=="good" }
        assertTrue(matched)
        assertEquals(1,faults)
        assertEquals(listOf("good"),visited)
    }

    @Test fun failedReadsAreBoundedAndCancellationStillStopsTheWorker() = runBlocking {
        val reads=YouTubeProofReads(prefs)
        var calls=0
        val matched=reads.visit((1..8).map {it.toString()},{calls++;null},{fail()}) { true }
        assertFalse(matched)
        assertEquals(5,calls)
        try {
            reads.visit(listOf("id"),{throw CancellationException()},{fail()}) { true }
            fail()
        } catch (_:CancellationException) { }
    }
}
