package ru.gauttama.appobserver.apps

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.os.Build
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
 *
 * На Android 13+/Realme используем ResolveInfoFlags — старый overload
 * на части OEM возвращает пустой список («ничего не показывает»).
 */
@Singleton
class InstalledAppsCatalog @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    suspend fun listLaunchableApps(): List<LaunchableApp> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val own = context.packageName
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolves = queryLauncherActivities(pm, intent)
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

    private fun queryLauncherActivities(pm: PackageManager, intent: Intent): List<ResolveInfo> {
        // Realme/ColorOS API 34: старый overload иногда пустой; ResolveInfoFlags + fallback.
        val primary = if (Build.VERSION.SDK_INT >= 33) {
            pm.queryIntentActivities(
                intent,
                PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong()),
            )
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
        }
        if (primary.isNotEmpty()) return primary

        return if (Build.VERSION.SDK_INT >= 33) {
            pm.queryIntentActivities(
                intent,
                PackageManager.ResolveInfoFlags.of(0L),
            )
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }
    }
}
