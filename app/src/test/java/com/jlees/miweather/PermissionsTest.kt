package com.jlees.miweather

import com.jlees.miweather.data.Settings
import com.jlees.miweather.data.importedOver
import com.jlees.miweather.location.permissionBlocked
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A refused permission: "Open Settings" only when Android won't show its prompt again. */
class PermissionsTest {
    @Test fun aFirstPromptDismissedWithBackIsNotBlocked() {
        // (never asked, no explanation wanted before or after: Android will still ask)
        assertFalse(permissionBlocked(rationaleBefore = false, rationaleAfter = false, askedBefore = false))
    }

    @Test fun aFirstDenialIsNotBlocked() {
        assertFalse(permissionBlocked(rationaleBefore = false, rationaleAfter = true, askedBefore = false))
        assertFalse(permissionBlocked(rationaleBefore = true, rationaleAfter = true, askedBefore = true))
    }

    @Test fun theLastDenialOrNoPromptAtAllIsBlocked() {
        // ("Don't allow" a second time: it explained before, and won't now)
        assertTrue(permissionBlocked(rationaleBefore = true, rationaleAfter = false, askedBefore = true))
        // (asked before on this phone, and Android showed nothing)
        assertTrue(permissionBlocked(rationaleBefore = false, rationaleAfter = false, askedBefore = true))
    }

    @Test fun aBackupKeepsThisPhonesAskedPermissions() {
        val here = Settings(permissionsAsked = setOf("android.permission.ACCESS_COARSE_LOCATION"))
        assertEquals(here.permissionsAsked, Settings().importedOver(here).permissionsAsked)
    }
}
