package ru.gauttama.appobserver.core.model

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PackageAllowlistFilterTest {

    private val own = "ru.gauttama.appobserver"

    @Test
    fun `empty allowlist collects nothing`() {
        assertFalse(
            PackageAllowlistFilter.shouldCollect(
                packageName = "com.example.target",
                allowlist = emptySet(),
                ownPackageName = own,
            ),
        )
    }

    @Test
    fun `collects only allowlisted package`() {
        val allow = setOf("com.example.target", "com.other.app")
        assertTrue(
            PackageAllowlistFilter.shouldCollect("com.example.target", allow, own),
        )
        assertFalse(
            PackageAllowlistFilter.shouldCollect("com.not.listed", allow, own),
        )
    }

    @Test
    fun `never collects own package even if allowlisted`() {
        val allow = setOf(own, "com.example.target")
        assertFalse(PackageAllowlistFilter.shouldCollect(own, allow, own))
        assertTrue(PackageAllowlistFilter.shouldCollect("com.example.target", allow, own))
    }

    @Test
    fun `never collects system launcher settings ime`() {
        val allow = setOf(
            "com.android.systemui",
            "com.android.settings",
            "com.google.android.apps.nexuslauncher",
            "com.google.android.inputmethod.latin",
            "com.example.target",
        )
        assertFalse(PackageAllowlistFilter.shouldCollect("com.android.systemui", allow, own))
        assertFalse(PackageAllowlistFilter.shouldCollect("com.android.settings", allow, own))
        assertFalse(
            PackageAllowlistFilter.shouldCollect("com.google.android.apps.nexuslauncher", allow, own),
        )
        assertFalse(
            PackageAllowlistFilter.shouldCollect("com.google.android.inputmethod.latin", allow, own),
        )
        assertTrue(PackageAllowlistFilter.shouldCollect("com.example.target", allow, own))
    }

    @Test
    fun `null package rejected`() {
        assertFalse(PackageAllowlistFilter.shouldCollect(null, setOf("com.example"), own))
    }

    @Test
    fun `serviceInfo uses sentinel when allowlist empty`() {
        val names = PackageAllowlistFilter.packageNamesForServiceInfo(emptySet(), own)
        assertArrayEquals(arrayOf(PackageAllowlistFilter.NONE_SENTINEL), names)
    }

    @Test
    fun `serviceInfo drops denied packages`() {
        val names = PackageAllowlistFilter.packageNamesForServiceInfo(
            setOf("com.android.settings", "com.example.target"),
            own,
        )
        assertArrayEquals(arrayOf("com.example.target"), names)
    }
}
