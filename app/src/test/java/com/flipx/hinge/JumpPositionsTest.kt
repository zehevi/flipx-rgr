package com.flipx.hinge

import org.junit.Assert.assertEquals
import org.junit.Test

class JumpPositionsTest {
    private val jumps = JumpPositions()
    private val playing = Playback("a.player", positionMs = 50_000, updatedAt = 1_000, speed = 1f, durationMs = 200_000)
    private val paused = playing.copy(speed = 0f)

    @Test fun countsTheTimeSincePlayerReported() {
        assertEquals(65_000, jumps.target(playing, 10_000, now = 6_000))
        assertEquals(60_000, JumpPositions().target(paused, 10_000, now = 6_000))
        assertEquals(70_000, JumpPositions().target(playing.copy(speed = 2f), 10_000, now = 6_000))
    }

    @Test fun staysWithinTheTrack() {
        assertEquals(0, jumps.target(paused.copy(positionMs = 4_000), -10_000, now = 1_000))
        assertEquals(200_000, JumpPositions().target(paused.copy(positionMs = 195_000), 10_000, now = 1_000))
        assertEquals(205_000, JumpPositions().target(paused.copy(positionMs = 195_000, durationMs = -1), 10_000, now = 1_000))
    }

    @Test fun quickPressesAddUpBeforeThePlayerReports() {
        assertEquals(60_000, jumps.target(paused, 10_000, now = 5_000))
        assertEquals(70_000, jumps.target(paused, 10_000, now = 5_200))
        assertEquals(60_000, jumps.target(paused, -10_000, now = 5_400))
    }

    @Test fun quickPressesCountPlayingTime() {
        assertEquals(64_000, jumps.target(playing, 10_000, now = 5_000))
        assertEquals(74_200, jumps.target(playing, 10_000, now = 5_200))
    }

    @Test fun aNewReportWins() {
        jumps.target(paused, 10_000, now = 5_000)
        val nextTrack = paused.copy(positionMs = 0, updatedAt = 5_100)
        assertEquals(10_000, jumps.target(nextTrack, 10_000, now = 5_200))
    }

    @Test fun anIgnoredJumpIsForgotten() {
        jumps.target(paused, 10_000, now = 5_000)
        assertEquals(60_000, jumps.target(paused, 10_000, now = 8_000))
        assertEquals(60_000, jumps.target(paused.copy(app = "b.player"), 10_000, now = 8_100))
    }

    @Test fun missingReportTimeIsNotCounted() {
        assertEquals(60_000, jumps.target(playing.copy(updatedAt = 0), 10_000, now = 900_000))
    }
}
