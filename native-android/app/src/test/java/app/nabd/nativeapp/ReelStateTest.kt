package app.nabd.nativeapp

import app.nabd.nativeapp.data.ReelState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The tab's memory is read literally: a reel that is in it never comes back, and junk is empty. */
class ReelStateTest {

    @Test fun whatWasShownAndWhereEachTagGotToSurvivesARoundTrip() {
        val state = ReelState(listOf("7723342021729045793", "7723342021729045794"), mapOf("المغرب" to 20L, "كازا" to 40L), 3)
        val back = ReelState.parse(ReelState.encode(state))!!
        assertEquals(state.seen, back.seen)
        assertEquals(state.cursors, back.cursors)
        assertEquals(3, back.turn)
    }

    @Test fun junkIsAnEmptyStateAndNeverACrash() {
        assertNull(ReelState.parse(""))
        assertNull(ReelState.parse("not json"))
        assertNull(ReelState.parse("{}"))
        assertNull(ReelState.parse("""{"v":9,"seen":["a"]}"""))
    }

    @Test fun blankIdsAreDropped() {
        val back = ReelState.parse("""{"v":1,"seen":["a","","  ","b"],"cursors":{},"turn":0}""")!!
        assertEquals(listOf("a", "b"), back.seen)
    }

    @Test fun theHistoryIsBoundedAndKeepsTheNewest() {
        val ids = (1..ReelState.SEEN_CAP + 250).map { "clip$it" }
        val encoded = ReelState.encode(ReelState(ids, emptyMap(), 0))
        val back = ReelState.parse(encoded)!!
        assertEquals(ReelState.SEEN_CAP, back.seen.size)
        assertEquals("clip${ReelState.SEEN_CAP + 250}", back.seen.last())
        assertTrue(back.seen.none { it == "clip1" })
    }
}
