package ru.gauttama.appobserver.core.storage

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class AllowlistRepository(
    private val allowlistDao: AllowlistDao,
) {
    fun observeAllowlist(): Flow<List<AllowlistEntity>> = allowlistDao.observeAll()

    fun observePackageNames(): Flow<Set<String>> =
        allowlistDao.observeAll().map { list -> list.map { it.packageName }.toSet() }

    suspend fun getPackageNames(): Set<String> =
        allowlistDao.listPackageNames().toSet()

    suspend fun setLocalSelection(packages: Map<String, String>) {
        allowlistDao.deleteAll()
        if (packages.isEmpty()) return
        allowlistDao.upsertAll(
            packages.map { (pkg, label) ->
                AllowlistEntity(
                    packageName = pkg,
                    label = label,
                    localOverride = true,
                )
            },
        )
    }

    suspend fun toggleLocal(packageName: String, label: String, selected: Boolean) {
        if (selected) {
            allowlistDao.upsert(
                AllowlistEntity(
                    packageName = packageName,
                    label = label,
                    localOverride = true,
                ),
            )
        } else {
            allowlistDao.delete(packageName)
        }
    }

    /**
     * Подсказки с сервера: добавляются только пакеты, которых ещё нет локально.
     * Локальный выбор не затирается.
     */
    suspend fun mergeServerSuggestions(packages: Map<String, String>) {
        val existing = allowlistDao.listAll().associateBy { it.packageName }
        val toAdd = packages
            .filterKeys { it !in existing }
            .map { (pkg, label) ->
                AllowlistEntity(
                    packageName = pkg,
                    label = label,
                    localOverride = false,
                )
            }
        if (toAdd.isNotEmpty()) {
            allowlistDao.upsertAll(toAdd)
        }
    }

    suspend fun clear() = allowlistDao.deleteAll()
}
