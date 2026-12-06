package com.example.protection

/**
 * Recognises system screens that could switch RepRise's protection off: its entries under
 * Display over other apps, Accessibility, Device admin, Usage access, its app-info page
 * (Force stop / Uninstall / Clear data), Xiaomi Autostart/battery pages and uninstall dialogs.
 */
object ProtectionGuard {
    const val APP_NAME = "reprise"

    val INSTALLER_PACKAGES = setOf(
        "com.android.packageinstaller",
        "com.google.android.packageinstaller"
    )

    val GUARDED_PACKAGES = setOf(
        "com.android.settings",
        "com.miui.securitycenter",
        "com.miui.powerkeeper",
        "com.google.android.permissioncontroller",
        "com.android.permissioncontroller"
    ) + INSTALLER_PACKAGES

    /** Lower-case page keywords (English + Bengali). */
    val KEYWORDS = listOf(
        "display over other apps", "appear on top", "draw over", "display pop-up",
        "accessibility", "device admin", "usage access", "usage data access",
        "force stop", "uninstall", "clear data", "clear storage", "clear all data",
        "autostart", "battery saver", "no restrictions", "notifications", "alarms & reminders",
        "অন্যান্য অ্যাপের উপরে", "অ্যাক্সেসিবিলিটি", "ডিভাইস অ্যাডমিন", "ব্যবহারের অ্যাক্সেস",
        "জোর করে থামান", "আনইনস্টল", "ডেটা সাফ"
    )

    fun isProtectedScreen(pkg: String?, texts: Collection<String>): Boolean {
        if (pkg == null || pkg !in GUARDED_PACKAGES) return false
        val joined = texts.joinToString("\n").lowercase()
        if (!joined.contains(APP_NAME)) return false
        if (pkg in INSTALLER_PACKAGES) return true
        return KEYWORDS.any { joined.contains(it) }
    }
}
