package com.gasguard.iot

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DemoRestoreTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val preferences get() = context.getSharedPreferences("gasguard_demo_v1", Context.MODE_PRIVATE)

    @Before fun prepare() { preferences.edit().clear().commit() }
    @After fun clear() { preferences.edit().clear().commit() }

    @Test fun recreatingRepositoryRestoresAlarmAndSchedule() {
        val e = Engine(context)
        e.schedule(23, 0, setOf(1, 3, 5), "Asia/Kolkata", "Evening close")
        val identifier = e.state.value.schedules.single().id
        e.enableSchedule(identifier, false)
        e.countdown(10)
        e.jam(true)
        e.leak()
        e.acknowledge()
        val saved = e.state.value
        val restored = Engine(context).state.value
        assertEquals(saved, restored)
        assertTrue(restored.alarm && restored.acknowledged)
        assertEquals("Evening close", restored.schedules.single().name)
        assertFalse(restored.schedules.single().enabled)
    }

    @Test fun resetRemovesArmedWorkAndRetainsHistory() {
        val e = Engine(context)
        e.countdown(5)
        e.schedule(2, 30, setOf(7), "UTC")
        e.leak()
        e.reset()
        val restored = Engine(context).state.value
        assertEquals("OPEN", restored.valve)
        assertNull(restored.countdownAt)
        assertNull(restored.movementEnds)
        assertTrue(restored.schedules.isEmpty())
        assertFalse(restored.alarm)
        assertTrue(restored.events.any { it.type == "CRITICAL" })
        assertEquals("RESET", restored.events.first().type)
    }

    @Test fun damagedSnapshotShowsUnavailableAndPreservesOriginal() {
        preferences.edit().putString("state", "{").commit()
        val restored = Engine(context).state.value
        assertEquals("UNKNOWN", restored.valve)
        assertFalse(restored.valveAvailable)
        assertEquals("{", preferences.getString("unreadable_snapshot", null))
    }
}
