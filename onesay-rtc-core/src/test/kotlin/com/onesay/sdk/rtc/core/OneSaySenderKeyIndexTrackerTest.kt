package com.onesay.sdk.rtc.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class OneSaySenderKeyIndexTrackerTest {

    @Test
    fun firstActivationMarksNothing() {
        val tracker = OneSaySenderKeyIndexTracker()
        var asked = false
        assertFalse(tracker.onSenderKeyIndexActivated(3) { asked = true; listOf("TR_a") })
        assertFalse(asked, "the first activation never reads the published tracks")
        assertEquals(3, tracker.lastActivatedIndex)
        assertTrue(tracker.staleTrackIds().isEmpty())
    }

    @Test
    fun indexChangeMarksEveryPublishedTrack() {
        val tracker = OneSaySenderKeyIndexTracker()
        tracker.onSenderKeyIndexActivated(3) { emptyList() }
        assertTrue(tracker.onSenderKeyIndexActivated(4) { listOf("TR_mic", "TR_cam") })
        assertEquals(listOf("TR_mic", "TR_cam"), tracker.staleTrackIds())
        assertTrue(tracker.isStale("TR_mic"))
        assertFalse(tracker.isStale("TR_other"))
        assertEquals(4, tracker.lastActivatedIndex)
    }

    @Test
    fun sameIndexMarksNothing() {
        val tracker = OneSaySenderKeyIndexTracker()
        tracker.onSenderKeyIndexActivated(7) { emptyList() }
        var asked = false
        assertFalse(tracker.onSenderKeyIndexActivated(7) { asked = true; listOf("TR_mic") })
        assertFalse(asked, "a same-slot re-key needs no new publish")
        assertTrue(tracker.staleTrackIds().isEmpty())
    }

    @Test
    fun secondChangeAccumulatesWithTracksStillStale() {
        val tracker = OneSaySenderKeyIndexTracker()
        tracker.onSenderKeyIndexActivated(1) { emptyList() }
        tracker.onSenderKeyIndexActivated(2) { listOf("TR_muted") }
        assertTrue(tracker.onSenderKeyIndexActivated(3) { listOf("TR_muted", "TR_new") })
        assertEquals(listOf("TR_muted", "TR_new"), tracker.staleTrackIds())
        // A same-index activation keeps the tracks that are still stale.
        assertTrue(tracker.onSenderKeyIndexActivated(3) { emptyList() })
        assertEquals(listOf("TR_muted", "TR_new"), tracker.staleTrackIds())
    }

    @Test
    fun forgetRemovesOneTrack() {
        val tracker = OneSaySenderKeyIndexTracker()
        tracker.onSenderKeyIndexActivated(0) { emptyList() }
        tracker.onSenderKeyIndexActivated(15) { listOf("TR_mic", "TR_cam") }
        tracker.forget("TR_mic")
        tracker.forget("TR_unknown")
        assertEquals(listOf("TR_cam"), tracker.staleTrackIds())
        assertFalse(tracker.isStale("TR_mic"))
    }

    @Test
    fun clearEmptiesEverything() {
        val tracker = OneSaySenderKeyIndexTracker()
        tracker.onSenderKeyIndexActivated(5) { emptyList() }
        tracker.onSenderKeyIndexActivated(6) { listOf("TR_mic") }
        tracker.clear()
        assertTrue(tracker.staleTrackIds().isEmpty())
        assertNull(tracker.lastActivatedIndex)
        // After clear, the next activation is a first activation again.
        assertFalse(tracker.onSenderKeyIndexActivated(9) { listOf("TR_mic") })
    }
}
