package com.dinamicisland.app

import android.app.job.JobScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MorningTest {
    private val c get() = RuntimeEnvironment.getApplication()

    @Test fun schedulesNightlyDownload() {
        val js = c.getSystemService(JobScheduler::class.java)
        Morning.schedulePrefetch(c)
        assertNull("sin lugar no se programa nada", js.getPendingJob(7105))
        Prefs.setWxPlace(c, Place("Chamberí", "Madrid", 40.43, -3.70))
        Morning.schedulePrefetch(c)
        val job = js.getPendingJob(7105)
        assertNotNull(job)
        assertTrue(job!!.isPersisted)
        assertTrue(job.minLatencyMillis in 1..24L * 3600_000)
        val at = java.util.Calendar.getInstance().apply { timeInMillis = Prefs.sp(c).getLong("wx_job_at", 0) }
        assertEquals(4, at.get(java.util.Calendar.HOUR_OF_DAY)); assertEquals(40, at.get(java.util.Calendar.MINUTE))
        Prefs.setWxIsland(c, false)
        Morning.schedulePrefetch(c)
        assertNull("con el resumen apagado se cancela", js.getPendingJob(7105))
    }

    @Test fun logKeepsLast20() {
        for (i in 1..25) Morning.log(c, "m$i")
        val e = Morning.entries(c)
        assertEquals(20, e.size)
        assertEquals("m6", e.first().second); assertEquals("m25", e.last().second)
    }
}
