package ru.gauttama.appobserver.collector.accessibility

import android.accessibilityservice.AccessibilityService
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
import ru.gauttama.appobserver.core.model.PasswordMasker
import ru.gauttama.appobserver.core.model.PiiMasker
import java.util.UUID

/**
 * Принимает события Accessibility и пишет их в журнал через [EventSink].
 *
 * Ограничение без root: нет точных координат свайпов в чужих приложениях —
 * доступны тип жеста/скролла и иерархия узлов, но не pixel-perfect path.
 */
class ObserverAccessibilityService : AccessibilityService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val sessionId = AccessibilitySessionBridge.activeSessionId ?: return
        val target = AccessibilitySessionBridge.targetPackage
        val packageName = event.packageName?.toString()
        if (target != null && packageName != null && packageName != target) return

        val sink = AccessibilitySessionBridge.eventSink ?: return
        val type = mapEventType(event.eventType)
        val payload = buildPayload(event)

        scope.launch {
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
        }
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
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
