package ru.gauttama.appobserver.collector.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import ru.gauttama.appobserver.core.model.EventSource
import ru.gauttama.appobserver.core.model.ObserverEvent
import ru.gauttama.appobserver.core.model.PackageAllowlistFilter
import ru.gauttama.appobserver.core.model.PasswordMasker
import ru.gauttama.appobserver.core.model.PiiMasker
import java.util.UUID

/**
 * Принимает события Accessibility **только** из allowlist пакетов.
 *
 * Защита:
 * 1) пустой allowlist → sentinel в `packageNames` (не «все пакеты»);
 * 2) непустой → `packageNames=null` (все на уровне ОС; Realme ломает узкий список);
 * 3) [PackageAllowlistFilter] отбрасывает всё лишнее в коде.
 *
 * Диагностика: heartbeat `serviceConnected` на каждом событии; skipped-пакеты
 * видны в bridge, если тапы идут вне allowlist (типичный Realme soak).
 */
class ObserverAccessibilityService : AccessibilityService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val ownPackage: String by lazy { packageName }

    override fun onServiceConnected() {
        super.onServiceConnected()
        AccessibilitySessionBridge.onAllowlistChanged = { packages ->
            applyPackageNames(packages)
        }
        AccessibilitySessionBridge.markServiceConnected(true)
        // Текущий allowlist (могли опубликовать до connect) — не оставлять null/пустой OS «все».
        applyPackageNames(AccessibilitySessionBridge.allowlistPackages)
        AccessibilitySessionBridge.publishAllowlist(AccessibilitySessionBridge.allowlistPackages)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val packageName = event.packageName?.toString()
        // Heartbeat: служба жива в этом процессе (даже без активной сессии).
        AccessibilitySessionBridge.markServiceConnected(true)

        val sessionId = AccessibilitySessionBridge.activeSessionId ?: return
        AccessibilitySessionBridge.recordSeen(packageName)

        if (!PackageAllowlistFilter.shouldCollect(
                packageName = packageName,
                allowlist = AccessibilitySessionBridge.allowlistPackages,
                ownPackageName = ownPackage,
            )
        ) {
            val reason = PackageAllowlistFilter.rejectReason(
                packageName = packageName,
                allowlist = AccessibilitySessionBridge.allowlistPackages,
                ownPackageName = ownPackage,
            ) ?: "filtered"
            AccessibilitySessionBridge.recordSkipped(packageName, reason)
            return
        }

        val sink = AccessibilitySessionBridge.eventSink
        if (sink == null) {
            AccessibilitySessionBridge.recordSkipped(packageName, "no_event_sink")
            return
        }
        val type = mapEventType(event.eventType)
        val payload = buildPayload(event)

        scope.launch {
            try {
                sink.emit(
                    ObserverEvent(
                        id = UUID.randomUUID().toString(),
                        sessionId = sessionId,
                        timestampMs = System.currentTimeMillis(),
                        source = EventSource.TARGET_APP,
                        type = type,
                        payloadJson = payload,
                    ),
                )
                AccessibilitySessionBridge.recordEvent(type)
            } catch (t: Throwable) {
                AccessibilitySessionBridge.recordError("a11y.emit: ${t.javaClass.simpleName}: ${t.message}")
            }
        }
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        AccessibilitySessionBridge.onAllowlistChanged = null
        AccessibilitySessionBridge.markServiceConnected(false)
        scope.cancel()
        super.onDestroy()
    }

    private fun applyPackageNames(allowlist: Set<String>) {
        val info = serviceInfo ?: AccessibilityServiceInfo()
        info.packageNames = PackageAllowlistFilter.packageNamesForServiceInfo(allowlist, ownPackage)
        info.eventTypes = (
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
                AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED or
                AccessibilityEvent.TYPE_VIEW_CLICKED or
                AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED or
                AccessibilityEvent.TYPE_VIEW_FOCUSED or
                AccessibilityEvent.TYPE_VIEW_SCROLLED
            )
        info.feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
        info.notificationTimeout = 100
        // Realme/ColorOS может сбрасывать flags при смене packageNames — выставляем явно.
        info.flags = (
            AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or
                AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
                AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
            )
        try {
            serviceInfo = info
        } catch (t: Throwable) {
            AccessibilitySessionBridge.recordError("a11y.serviceInfo: ${t.message}")
        }
    }

    private fun mapEventType(eventType: Int): String = when (eventType) {
        AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> "window_state_changed"
        AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> "window_content_changed"
        AccessibilityEvent.TYPE_VIEW_CLICKED -> "view_clicked"
        AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> "view_text_changed"
        AccessibilityEvent.TYPE_VIEW_FOCUSED -> "view_focused"
        AccessibilityEvent.TYPE_VIEW_SCROLLED -> "view_scrolled"
        else -> "accessibility_$eventType"
    }

    private fun buildPayload(event: AccessibilityEvent): String {
        val source = event.source
        val isPassword = source?.isPassword == true
        val rawText = event.text.joinToString(separator = " ") { it?.toString().orEmpty() }
        val maskedText = PiiMasker.maskText(
            PasswordMasker.maskIfNeeded(
                text = rawText.ifBlank { null },
                isPassword = isPassword,
                hintText = source?.hintText?.toString(),
                contentDescription = event.contentDescription?.toString(),
                viewId = source?.viewIdResourceName,
            ),
        )
        val maskedDesc = PiiMasker.maskText(event.contentDescription?.toString())
        val json = buildJsonObject {
            put("packageName", event.packageName?.toString())
            put("className", event.className?.toString())
            put("text", maskedText)
            put("contentDescription", maskedDesc)
            put("viewId", source?.viewIdResourceName)
            put("isPassword", isPassword)
            put("itemCount", event.itemCount)
            put("fromIndex", event.fromIndex)
            put("toIndex", event.toIndex)
            put("scrollX", event.scrollX)
            put("scrollY", event.scrollY)
            put("windowId", event.windowId)
        }
        recycleQuietly(source)
        return json.toString()
    }

    private fun recycleQuietly(node: AccessibilityNodeInfo?) {
        try {
            node?.recycle()
        } catch (_: Exception) {
            // API 34+ recycle() may be no-op / deprecated; ignore.
        }
    }
}
