package com.example

import com.example.data.model.FFFormat
import com.example.data.model.FFMode
import com.example.data.model.Tournament
import com.example.data.model.TournamentStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TournamentLogicTest {

    private fun tournament(
        status: TournamentStatus = TournamentStatus.UPCOMING,
        scheduledTimestamp: Long = 0L,
        roomId: String = "123456",
        roomPassword: String = "pass1234",
        credentialsReleased: Boolean = false,
        entryFee: String = "₹10"
    ) = Tournament(
        id = "t1",
        title = "Test Cup",
        mode = FFMode.BATTLE_ROYALE,
        format = FFFormat.SQUAD,
        mapName = "Bermuda",
        entryFee = entryFee,
        slotsTotal = 48,
        slotsFilled = 10,
        scheduledTime = "Today, 20:00",
        roomReleaseTime = "15 Mins Before",
        status = status,
        roomId = roomId,
        roomPassword = roomPassword,
        scheduledTimestamp = scheduledTimestamp,
        credentialsReleased = credentialsReleased
    )

    private val start = 1_800_000_000_000L

    @Test
    fun `credentials stay locked before the 15-minute window`() {
        val t = tournament(scheduledTimestamp = start)
        assertFalse(t.areCredentialsReleasedToPlayers(start - 16 * 60_000))
        assertTrue(t.areCredentialsReleasedToPlayers(start - 15 * 60_000))
        assertTrue(t.areCredentialsReleasedToPlayers(start))
    }

    @Test
    fun `credentials hide 30 minutes after start`() {
        val t = tournament(scheduledTimestamp = start)
        assertFalse(t.areCredentialsReleasedToPlayers(start + 31 * 60_000))
    }

    @Test
    fun `credentials are never shown without room id and password`() {
        val t = tournament(scheduledTimestamp = start, roomId = "", roomPassword = "")
        assertFalse(t.areCredentialsReleasedToPlayers(start))
    }

    @Test
    fun `suspended tournament never releases credentials`() {
        val t = tournament(status = TournamentStatus.SUSPENDED, scheduledTimestamp = start)
        assertFalse(t.areCredentialsReleasedToPlayers(start))
    }

    @Test
    fun `explicit release flag unlocks immediately`() {
        val t = tournament(scheduledTimestamp = start, credentialsReleased = true)
        assertTrue(t.areCredentialsReleasedToPlayers(0L))
    }

    @Test
    fun `entry fee strings parse with currency symbol and commas`() {
        assertEquals(50.0, tournament(entryFee = "₹50").entryFeeDouble, 0.001)
        assertEquals(1000.0, tournament(entryFee = "₹1,000").entryFeeDouble, 0.001)
        assertEquals(0.0, tournament(entryFee = "free").entryFeeDouble, 0.001)
    }

    @Test
    fun `effective reveal and hide timestamps derive from the schedule`() {
        val t = tournament(scheduledTimestamp = start)
        assertEquals(start - 15 * 60_000, t.effectiveRevealTimestamp)
        assertEquals(start + 30 * 60_000, t.effectiveHideTimestamp)
    }

    @Test
    fun `home next match shows only for registered players near the match`() {
        val soon = tournament(scheduledTimestamp = System.currentTimeMillis() + 10 * 60_000)
        assertTrue(soon.shouldShowInHomeNextMatch(isRegistered = true))
        assertFalse(soon.shouldShowInHomeNextMatch(isRegistered = false))

        val farAway = tournament(scheduledTimestamp = System.currentTimeMillis() + 5 * 60 * 60_000)
        assertFalse(farAway.shouldShowInHomeNextMatch(isRegistered = true))
    }
}
