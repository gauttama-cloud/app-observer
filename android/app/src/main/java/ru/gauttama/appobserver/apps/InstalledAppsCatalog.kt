package ru.gauttama.appobserver.apps

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.core.graphics.drawable.toBitmap
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.gauttama.appobserver.core.model.PackageAllowlistFilter
import javax.inject.Inject
import javax.inject.Singleton

data class LaunchableApp(
    val packageName: String,
    val label: String,
    /** Иконка, загруженная на IO; может быть null. */
    val icon: Bitmap? = null,
)

/**
 * Каталог установленных приложений через launcher-интент
 * (без QUERY_ALL_PACKAGES; нужен `<queries>` в манифесте).
 */
@Singleton
class InstalledAppsCatalog @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    suspend fun listLaunchableApps(): List<LaunchableApp> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val own = context.packageName
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolves = pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
        resolves
            .mapNotNull { ri ->
                val pkg = ri.activityInfo?.packageName ?: return@mapNotNull null
                if (PackageAllowlistFilter.isDeniedSystemOrSelf(pkg, own)) return@mapNotNull null
                val label = ri.loadLabel(pm)?.toString().orEmpty().ifBlank { pkg }
                val icon = runCatching {
                    ri.loadIcon(pm)?.toBitmap(width = 96, height = 96)
                }.getOrNull()
                LaunchableApp(packageName = pkg, label = label, icon = icon)
            }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
    }
}
