package com.gasguard.iot

import org.junit.Assert.*
import org.junit.Test

class ReportsTest {
    @Test fun reportUsesCarryInForAvailabilityAndMovement() {
        val records = listOf(
            DemoEvent(50, "WARNING", "Simulated Cloud unavailable"),
            DemoEvent(30, "CLOSED", "Simulated closure: CLOSED"),
            DemoEvent(5, "COMMAND", "Manual shut-off: simulated valve moving"),
            DemoEvent(0, "RESET", "Demo reset to normal")
        )
        val stats = summarizeDemo(records, 10, 60)
        assertEquals(0, stats.manual)
        assertEquals(1, stats.completed)
        assertEquals(25L, stats.meanTravelMs)
        assertEquals(40L, stats.onlineMs)
        assertEquals(50L, stats.observedMs)
    }

    @Test fun csvEscapesDelimitersAndLabelsAllRecords() {
        val csv = demoCsv(listOf(DemoEvent(0, "INFO", "value, \"quoted\"")))
        assertTrue(csv.contains("\"SIMULATED\""))
        assertTrue(csv.contains("\"value, \"\"quoted\"\"\""))
    }
}
