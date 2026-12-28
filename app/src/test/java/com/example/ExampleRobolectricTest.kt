package com.example

import com.example.data.model.FFFormat
import com.example.data.model.FFMode
import com.example.data.model.SystemConfig
import com.example.data.model.Tournament
import com.example.data.model.TournamentStatus
import com.example.data.model.UserProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleRobolectricTest {

    @Test
    fun `system config has no hardcoded merchant VPA by default`() {
        val defaultConfig = SystemConfig()
        assertTrue(defaultConfig.upiId.isEmpty())
    }

    @Test
    fun `user profile defaults have zero hardcoded fake ranks`() {
        val profile = UserProfile(
            uid = "test_uid",
            email = "player@arenax.gg",
            displayName = "TestPlayer",
            ffUid = "123456789",
            ign = "TestIGN"
        )
        assertEquals(0, profile.globalRank)
        assertEquals(0, profile.indiaRank)
        assertEquals("", profile.arenaUid)
    }

    @Test
    fun `tournament status and slot validation works accurately`() {
        val tournament = Tournament(
            id = "match_1",
            title = "Free Fire Pro League",
            mode = FFMode.BATTLE_ROYALE,
            format = FFFormat.SOLO,
            mapName = "Bermuda",
            entryFee = "₹50",
            perKill = "₹15",
            prizePool = "₹1000",
            slotsTotal = 48,
            slotsFilled = 20,
            scheduledTime = "18:00 IST",
            roomReleaseTime = "17:45 IST",
            status = TournamentStatus.UPCOMING
        )
        assertFalse(tournament.slotsFilled >= tournament.slotsTotal)
        assertEquals(50.0, tournament.entryFeeDouble, 0.001)
        assertEquals(15.0, tournament.perKillDouble, 0.001)
        assertEquals(1000.0, tournament.prizePoolDouble, 0.001)
        assertEquals(TournamentStatus.UPCOMING, tournament.status)
    }
}
