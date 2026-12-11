package ru.gauttama.appobserver.core.model

/**
 * Порядок списка приложений на главном экране:
 * выбранные сверху, затем по названию; фильтр по поисковой строке.
 */
object AppListOrdering {

    data class Item(
        val packageName: String,
        val label: String,
    )

    fun orderedForDisplay(
        apps: List<Item>,
        allowlist: Set<String>,
        searchQuery: String,
    ): List<Item> {
        val q = searchQuery.trim().lowercase()
        val filtered = if (q.isEmpty()) {
            apps
        } else {
            apps.filter {
                it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q)
            }
        }
        return filtered.sortedWith(
            compareByDescending<Item> { it.packageName in allowlist }
                .thenBy { it.label.lowercase() },
        )
    }
}
