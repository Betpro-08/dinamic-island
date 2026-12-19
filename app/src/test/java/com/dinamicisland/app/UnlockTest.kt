package com.dinamicisland.app

import android.content.Intent
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class UnlockTest {
    @Test fun unlockIsDetected() {
        val app = RuntimeEnvironment.getApplication()
        val s = Robolectric.buildService(MediaListenerService::class.java).create().get()
        s.onListenerConnected()
        Prefs.sp(app).edit().remove("last_unlock_at").apply()
        app.sendBroadcast(Intent(Intent.ACTION_USER_PRESENT))
        ShadowLooper.idleMainLooper()
        assertTrue(Prefs.sp(app).getLong("last_unlock_at", 0L) > 0)
    }
}
