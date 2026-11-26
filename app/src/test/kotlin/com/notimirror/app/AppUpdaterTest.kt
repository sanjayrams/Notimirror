package com.notimirror.app

import com.notimirror.app.update.AppUpdater
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdaterTest {

    @Test
    fun testVersionComparison() {
        assertTrue(AppUpdater.isRemoteVersionNewer("v1.0.2", "1.0.0", 1))
        assertTrue(AppUpdater.isRemoteVersionNewer("1.1.0", "1.0.9", 5))
        assertTrue(AppUpdater.isRemoteVersionNewer("build-12", "1.0.0", 10))

        assertFalse(AppUpdater.isRemoteVersionNewer("v1.0.0", "1.0.0", 1))
        assertFalse(AppUpdater.isRemoteVersionNewer("v1.0.1", "1.0.2", 2))
        assertFalse(AppUpdater.isRemoteVersionNewer("build-5", "1.0.0", 5))
    }
}
