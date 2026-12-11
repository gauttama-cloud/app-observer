package ru.gauttama.appobserver.device

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.view.accessibility.AccessibilityManager
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import ru.gauttama.appobserver.collector.accessibility.ObserverAccessibilityService

object AccessibilityStatus {

    fun isObserverServiceEnabled(context: Context): Boolean {
        val expected = ComponentName(context, ObserverAccessibilityService::class.java)
        val flatExpected = expected.flattenToString()
        val shortExpected = expected.flattenToShortString()

        // 1) Settings.Secure — источник истины «включено пользователем»
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        )
        if (!enabled.isNullOrBlank()) {
            val splitter = TextUtils.SimpleStringSplitter(':')
            splitter.setString(enabled)
            while (splitter.hasNext()) {
                val raw = splitter.next()
                val component = ComponentName.unflattenFromString(raw)
                if (component != null && component == expected) return true
                if (raw.equals(flatExpected, ignoreCase = true) ||
                    raw.equals(shortExpected, ignoreCase = true)
                ) {
                    return true
                }
            }
            if (enabled.contains(context.packageName, ignoreCase = true) &&
                enabled.contains("ObserverAccessibilityService", ignoreCase = true)
            ) {
                return true
            }
        }

        // 2) AccessibilityManager — что реально в списке enabled сейчас
        return isObserverServiceBound(context)
    }

    /**
     * Служба есть в [AccessibilityManager.getEnabledAccessibilityServiceList]
     * (близко к dumpsys Bound; не зависит от флага в нашем процессе).
     */
    fun isObserverServiceBound(context: Context): Boolean {
        val expected = ComponentName(context, ObserverAccessibilityService::class.java)
        val am = context.getSystemService(AccessibilityManager::class.java) ?: return false
        val running = am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            ?: return false
        return running.any { info ->
            val id = info.id ?: return@any false
            val cn = ComponentName.unflattenFromString(id)
            cn == expected ||
                (id.contains(context.packageName) && id.contains("ObserverAccessibilityService"))
        }
    }

    /** Живой поток: onResume + ContentObserver на Settings.Secure. */
    fun observeEnabled(context: Context): Flow<Boolean> = callbackFlow {
        val appContext = context.applicationContext
        fun emitCurrent() {
            trySend(isObserverServiceEnabled(appContext))
        }
        emitCurrent()
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) = emitCurrent()
            override fun onChange(selfChange: Boolean, uri: Uri?) = emitCurrent()
        }
        val uri = Settings.Secure.getUriFor(Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        appContext.contentResolver.registerContentObserver(uri, false, observer)
        val am = appContext.getSystemService(AccessibilityManager::class.java)
        val listener = AccessibilityManager.AccessibilityStateChangeListener { emitCurrent() }
        am?.addAccessibilityStateChangeListener(listener)
        awaitClose {
            appContext.contentResolver.unregisterContentObserver(observer)
            am?.removeAccessibilityStateChangeListener(listener)
        }
    }.distinctUntilChanged()
}
