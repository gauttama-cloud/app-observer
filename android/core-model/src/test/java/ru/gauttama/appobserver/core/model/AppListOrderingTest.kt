package ru.gauttama.appobserver.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class AppListOrderingTest {

    private val apps = listOf(
        AppListOrdering.Item("com.zulu", "Zulu"),
        AppListOrdering.Item("com.alpha", "Alpha"),
        AppListOrdering.Item("com.beta", "Beta"),
    )

    @Test
    fun `selected apps appear first then alphabetical`() {
        val ordered = AppListOrdering.orderedForDisplay(
            apps = apps,
            allowlist = setOf("com.zulu", "com.beta"),
            searchQuery = "",
        )
        assertEquals(
            listOf("com.beta", "com.zulu", "com.alpha"),
            ordered.map { it.packageName },
        )
    }

    @Test
    fun `search filters by label or package`() {
        val byLabel = AppListOrdering.orderedForDisplay(apps, emptySet(), "alp")
        assertEquals(listOf("com.alpha"), byLabel.map { it.packageName })

        val byPkg = AppListOrdering.orderedForDisplay(apps, emptySet(), "com.beta")
        assertEquals(listOf("com.beta"), byPkg.map { it.packageName })
    }

    @Test
    fun `empty allowlist keeps alphabetical order`() {
        val ordered = AppListOrdering.orderedForDisplay(apps, emptySet(), "")
        assertEquals(
            listOf("com.alpha", "com.beta", "com.zulu"),
            ordered.map { it.packageName },
        )
    }
}
