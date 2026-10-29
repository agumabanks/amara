package co.sanaa.agent.core

import org.junit.Assert.*
import org.junit.Test

class ScopedManagerUpdatesTest {
    @Test fun stableScopeIsPassedToReaderAndFingerprintBindsResult() {
        val seen = mutableListOf<String>()
        val snapshot = ScopedManagerUpdates.read({ "12:34" }) { scope ->
            seen += scope
            listOf("synthetic waiting case", "synthetic waiting case")
        }
        assertEquals(listOf("12:34"), seen)
        assertEquals(ContentHashing.hash("12:34"), snapshot.scopeHash)
        assertEquals(listOf("synthetic waiting case"), snapshot.updates)
    }

    @Test fun absentScopeDoesNotReadAnyBusiness() {
        for (scope in listOf(null, "")) {
            var called = false
            assertThrows(IllegalStateException::class.java) {
                ScopedManagerUpdates.read({ scope }) { called = true; emptyList() }
            }
            assertFalse(called)
        }
    }

    @Test fun malformedScopeDoesNotReadAnyBusiness() {
        for (scope in listOf("0:1", "12:", "all", "12:34:56")) {
            var called = false
            assertThrows(IllegalStateException::class.java) {
                ScopedManagerUpdates.read({ scope }) { called = true; emptyList() }
            }
            assertFalse(called)
        }
    }

    @Test fun switchDuringReadRejectsOldBusinessRows() {
        var scope = "12:34"
        assertThrows(IllegalStateException::class.java) {
            ScopedManagerUpdates.read({ scope }) {
                scope = "56:78"
                listOf("private old business case")
            }
        }
    }

    @Test fun storeFailureIsNotConvertedToAnEmptySuccessfulSnapshot() {
        val failure = IllegalArgumentException("synthetic unreadable store")
        val observed = assertThrows(IllegalArgumentException::class.java) {
            ScopedManagerUpdates.read({ "12:34" }) { throw failure }
        }
        assertSame(failure, observed)
    }
}
