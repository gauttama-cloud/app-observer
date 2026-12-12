package ru.gauttama.appobserver.core.model

/**
 * Тихая проверка обновлений: только сравнение versionCode, без UI-логики.
 */
object UpdateCheckPolicy {
    fun isUpdateAvailable(currentVersionCode: Int, latestVersionCode: Int?): Boolean {
        if (latestVersionCode == null) return false
        return latestVersionCode > currentVersionCode
    }
}
