package com.gasguard.iot

import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class EngineTest {
    @Test fun motionRequiresDelay() {
        val s = DemoState().requestClose(0, "Manual")
        assertEquals("CLOSING", s.advance(5999).valve)
        assertEquals("CLOSED", s.advance(6000).valve)
    }
    @Test fun jamRetainsEmergency() {
        val s = DemoState(alarm=true,jammed=true).requestClose(0, "Alarm").advance(6000)
        assertTrue(s.alarm)
        assertEquals("UNVERIFIED",s.valve)
    }
    @Test fun missedCountdownDoesNotReplay() {
        val s = DemoState(countdownAt=100).advance(70100)
        assertEquals("OPEN",s.valve)
        assertNull(s.countdownAt)
        assertEquals("MISSED",s.events.first().type)
    }
    @Test fun offlineCloseFails() {
        val s = DemoState(valve="UNKNOWN",online=false).requestClose(0,"Test")
        assertEquals("FAILED",s.events.first().type)
        assertNull(s.movementEnds)
    }
    @Test fun weeklyScheduleUsesLocalTime() {
        val sunday=Instant.parse("2026-12-06T22:00:00Z").toEpochMilli()
        val expected=Instant.parse("2026-12-07T04:30:00Z").toEpochMilli()
        assertEquals(expected,nextOccurrence(sunday,10,0,setOf(1),"Asia/Kolkata"))
    }

    @Test fun offlineDetectorCannotTriggerCloudRule() {
        val s = DemoState(detectorOnline=false).raiseAlarm(10)
        assertTrue(s.alarm)
        assertEquals("OPEN",s.valve)
        assertTrue(s.events.any { it.type == "FAILED" })
    }
    @Test fun timeoutKeepsLockoutAndUnverifiedPosition() {
        val s = DemoState(timeoutEnabled=true).raiseAlarm(100).advance(6100)
        assertEquals("TIMEOUT",s.events.first().type)
        assertEquals("UNVERIFIED",s.valve)
        assertTrue(s.alarm)
    }
    @Test fun acknowledgedAlarmBlocksReopening() {
        val s = DemoState(valve="CLOSED",alarm=true,acknowledged=true).simulateLocalReopen(10)
        assertEquals("CLOSED",s.valve)
        assertEquals("WARNING",s.events.first().type)
    }
    @Test fun onSiteDemoCanReopenAfterOrdinaryClosure() {
        assertEquals("OPEN",DemoState(valve="CLOSED").simulateLocalReopen(100).valve)
    }
    @Test fun deviceLinkLossDoesNotReplayOldCommand() {
        val s = DemoState().requestClose(0,"Operator")
        val lost = s.connectionChanged(s.copy(valveOnline=false),100,"Valve link",false)
        assertTrue(lost.detectorAvailable)
        assertEquals("UNKNOWN",lost.valve)
        assertEquals("CLOSING",lost.lastKnown)
        val restored = lost.connectionChanged(lost.copy(valveOnline=true),200,"Valve link",true)
        assertEquals("UNVERIFIED",restored.advance(10000).valve)
        assertNull(restored.movementEnds)
    }

    @Test fun scheduledClosureTracksOutcome() {
        val rule = DemoSchedule("id",12,0,setOf(1,2,3,4,5,6,7),"UTC",1000)
        val started = DemoState(schedules=listOf(rule)).advance(1000)
        assertEquals("IN_PROGRESS", started.schedules.single().lastResult)
        val ended = started.advance(7000)
        assertEquals("CLOSED", ended.schedules.single().lastResult)
        assertEquals(1, ended.events.count { it.type == "COMMAND" })
    }
    @Test fun pausedScheduleNeverCloses() {
        val rule = DemoSchedule("id",12,0,setOf(1),"UTC",1000,enabled=false)
        assertEquals("OPEN",DemoState(schedules=listOf(rule)).advance(2000).valve)
    }
}
