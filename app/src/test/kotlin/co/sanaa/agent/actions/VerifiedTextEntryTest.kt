package co.sanaa.agent.actions
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
class VerifiedTextEntryTest {
    @Test fun acknowledgedButUnchangedEditorRecoversAndRequiresReadBack()=runBlocking {
        var text="";var recovery=0
        assertEquals(VerifiedTextEntry.Outcome.VERIFIED,VerifiedTextEntry.enter("Hello\nKampala 👋",{true},{text},{true},
            {recovery++;text="Hello\nKampala 👋";true},{}))
        assertEquals(1,recovery)
    }
    @Test fun ownerChangesAndLostContextCannotBeOverwritten()=runBlocking {
        var value="old";var writes=0
        assertEquals(VerifiedTextEntry.Outcome.FIELD_CHANGED,VerifiedTextEntry.enter("planned",{true},{value},
            {writes++;true},{error("Must not overwrite owner text")},{value="owner text"}))
        assertEquals(1,writes)
        assertEquals(VerifiedTextEntry.Outcome.FIELD_UNAVAILABLE,VerifiedTextEntry.enter("planned",{false},{""},
            {error("No write")},{error("No recovery")},{}))
    }
    @Test fun aNeverObservedEditIsNotReportedAsSuccess()=runBlocking {
        assertEquals(VerifiedTextEntry.Outcome.UNCONFIRMED,VerifiedTextEntry.enter("planned",{true},{""},{true},{true},{}))
        assertTrue(VerifiedTextEntry.same("café","cafe\u0301"))
        assertFalse(VerifiedTextEntry.same("line\nnext","line next"))
    }
}
