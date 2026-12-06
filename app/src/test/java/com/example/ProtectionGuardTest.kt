package com.example

import com.example.protection.ProtectionGuard
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtectionGuardTest {
    @Test
    fun repriseOverlayPermissionPageIsProtected() {
        assertTrue(ProtectionGuard.isProtectedScreen("com.android.settings",
            listOf("Display over other apps", "RepRise", "Allow display over other apps")))
    }

    @Test
    fun appInfoForceStopAndAccessibilityPagesAreProtected() {
        assertTrue(ProtectionGuard.isProtectedScreen("com.android.settings", listOf("RepRise", "Force stop", "Uninstall")))
        assertTrue(ProtectionGuard.isProtectedScreen("com.android.settings",
            listOf("Accessibility", "Downloaded apps", "RepRise protection (bedtime, Reels/Shorts, settings guard)")))
        assertTrue(ProtectionGuard.isProtectedScreen("com.miui.securitycenter", listOf("Autostart", "RepRise")))
        assertTrue(ProtectionGuard.isProtectedScreen("com.android.settings", listOf("RepRise", "জোর করে থামান")))
    }

    @Test
    fun uninstallDialogAlwaysProtected() {
        assertTrue(ProtectionGuard.isProtectedScreen("com.google.android.packageinstaller",
            listOf("RepRise", "Do you want to uninstall this app?")))
    }

    @Test
    fun otherPagesAndAppsNotProtected() {
        assertFalse(ProtectionGuard.isProtectedScreen("com.android.settings", listOf("Wi-Fi", "Bluetooth", "Display")))
        assertFalse(ProtectionGuard.isProtectedScreen("com.android.settings", listOf("WhatsApp", "Force stop")))
        assertFalse(ProtectionGuard.isProtectedScreen("com.whatsapp", listOf("RepRise", "uninstall")))
        assertFalse(ProtectionGuard.isProtectedScreen(null, listOf("RepRise", "uninstall")))
    }
}
