package ru.gauttama.appobserver.device

import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.text.TextUtils
import ru.gauttama.appobserver.collector.accessibility.ObserverAccessibilityService

object AccessibilityStatus {

    fun isObserverServiceEnabled(context: Context): Boolean {
        val expected = ComponentName(context, ObserverAccessibilityService::class.java)
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ) ?: return false
        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(enabled)
        while (splitter.hasNext()) {
            val component = ComponentName.unflattenFromString(splitter.next())
            if (component != null && component == expected) return true
        }
        // Fallback: package match (OEM sometimes mangles component)
        return enabled.contains(context.packageName)
    }
}
