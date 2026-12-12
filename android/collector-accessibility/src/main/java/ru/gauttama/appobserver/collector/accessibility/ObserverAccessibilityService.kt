package ru.gauttama.appobserver.collector.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.graphics.Rect
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import ru.gauttama.appobserver.core.model.EventClock
import ru.gauttama.appobserver.core.model.EventSource
import ru.gauttama.appobserver.core.model.EventTimeStamp
import ru.gauttama.appobserver.core.model.FrameRedactLogic
import ru.gauttama.appobserver.core.model.LocalMaskingGate
import ru.gauttama.appobserver.core.model.ObserverEvent
import ru.gauttama.appobserver.core.model.OperatorTap
import ru.gauttama.appobserver.core.model.PackageAllowlistFilter
import ru.gauttama.appobserver.core.model.PasswordMasker
import ru.gauttama.appobserver.core.model.PiiMasker
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

/**
 * Пассивный приёмник Accessibility **только** из allowlist пакетов.
 *
 * Не вызывает performAction / dispatchGesture / inject — только слушает.
 *
 * Защита allowlist:
 * 1) пустой → sentinel в `packageNames`;
 * 2) непустой → `packageNames=null` (Realme ломает узкий список) + фильтр в коде.
 *
 * Тапы оператора: TYPE_VIEW_CLICKED / LONG_CLICKED → событие [OperatorTap.EVENT_TYPE]
 * с bounds элемента (не координаты пальца), без сырого текста.
 *
 * Дополнительно: bounds узлов с цифрами/password →
 * [AccessibilitySessionBridge.publishRedactBounds] для маски кадров (без сырого текста).
 */
class ObserverAccessibilityService : AccessibilityService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val ownPackage: String by lazy { packageName }
    private val lastRedactPublishElapsedMs = AtomicLong(0L)

    override fun onServiceConnected() {
        super.onServiceConnected()
        AccessibilitySessionBridge.onAllowlistChanged = { packages ->
            applyPackageNames(packages)
        }
        AccessibilitySessionBridge.heartbeat()
        applyPackageNames(AccessibilitySessionBridge.allowlistPackages)
        AccessibilitySessionBridge.publishAllowlist(AccessibilitySessionBridge.allowlistPackages)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val packageName = event.packageName?.toString()
        AccessibilitySessionBridge.heartbeat()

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
        if (type == "window_state_changed") {
            event.className?.toString()?.takeIf { it.isNotBlank() }?.let {
                AccessibilitySessionBridge.lastScreenClass = it
            }
            // Форс-кадр при смене окна (иначе near-duplicate глушит 0.5fps поток).
            AccessibilitySessionBridge.hintWindowCapture()
        }
        maybePublishRedactBounds(event.eventType)

        val stamp = EventClock.system().stamp()
        val source = event.source
        try {
            val tapAction = OperatorTap.actionKindForA11y(type)
            val tapEvent: ObserverEvent? = if (tapAction != null && packageName != null) {
                AccessibilitySessionBridge.hintGestureCapture()
                buildTapEvent(sessionId, event, source, packageName, tapAction, stamp)
            } else {
                null
            }
            val regularPayload = buildPayload(event, source)
            val regularEvent = ObserverEvent(
                id = UUID.randomUUID().toString(),
                sessionId = sessionId,
                timestampMs = stamp.wallClockUtcMs,
                source = EventSource.TARGET_APP,
                type = type,
                payloadJson = regularPayload,
                elapsedRealtimeNanos = stamp.elapsedRealtimeNanos,
                operatorActionId = null,
            )

            scope.launch {
                try {
                    // Сначала tap (OPERATOR), чтобы latency связалась с ним.
                    if (tapEvent != null) {
                        sink.emit(tapEvent)
                        AccessibilitySessionBridge.recordEvent(OperatorTap.EVENT_TYPE)
                    }
                    sink.emit(regularEvent)
                    AccessibilitySessionBridge.recordEvent(type)
                } catch (t: Throwable) {
                    AccessibilitySessionBridge.recordError(
                        "a11y.emit: ${t.javaClass.simpleName}: ${t.message}",
                    )
                }
            }
        } finally {
            recycleQuietly(source)
        }
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        AccessibilitySessionBridge.onAllowlistChanged = null
        AccessibilitySessionBridge.markServiceConnected(false)
        scope.cancel()
        super.onDestroy()
    }

    private fun maybePublishRedactBounds(eventType: Int) {
        val interesting = eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
            eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED ||
            eventType == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED
        if (!interesting) return
        val now = android.os.SystemClock.elapsedRealtime()
        val prev = lastRedactPublishElapsedMs.get()
        if (now - prev < 250L) return
        if (!lastRedactPublishElapsedMs.compareAndSet(prev, now)) return
        scope.launch {
            val root = rootInActiveWindow ?: return@launch
            try {
                val screen = Rect()
                root.getBoundsInScreen(screen)
                val nodes = ArrayList<FrameRedactLogic.TextNode>(32)
                collectTextNodes(root, nodes)
                val bounds = FrameRedactLogic.collectRedactBounds(
                    nodes = nodes,
                    frameWidth = screen.width().coerceAtLeast(1),
                    frameHeight = screen.height().coerceAtLeast(1),
                    padPx = 6,
                )
                AccessibilitySessionBridge.publishRedactBounds(bounds)
            } catch (t: Throwable) {
                AccessibilitySessionBridge.recordError(
                    "a11y.redactBounds: ${t.javaClass.simpleName}: ${t.message}",
                )
            } finally {
                recycleQuietly(root)
            }
        }
    }

    private fun collectTextNodes(
        node: AccessibilityNodeInfo,
        out: MutableList<FrameRedactLogic.TextNode>,
    ) {
        val r = Rect()
        node.getBoundsInScreen(r)
        out.add(
            FrameRedactLogic.TextNode(
                text = node.text?.toString(),
                contentDescription = node.contentDescription?.toString(),
                hint = node.hintText?.toString(),
                isPassword = node.isPassword,
                bounds = FrameRedactLogic.Bounds(r.left, r.top, r.right, r.bottom),
            ),
        )
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            try {
                collectTextNodes(child, out)
            } finally {
                recycleQuietly(child)
            }
        }
    }

    private fun applyPackageNames(allowlist: Set<String>) {
        val info = serviceInfo ?: AccessibilityServiceInfo()
        info.packageNames = PackageAllowlistFilter.packageNamesForServiceInfo(allowlist, ownPackage)
        info.eventTypes = (
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
                AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED or
                AccessibilityEvent.TYPE_VIEW_CLICKED or
                AccessibilityEvent.TYPE_VIEW_LONG_CLICKED or
                AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED or
                AccessibilityEvent.TYPE_VIEW_FOCUSED or
                AccessibilityEvent.TYPE_VIEW_SCROLLED
            )
        info.feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
        info.notificationTimeout = 100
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
        AccessibilityEvent.TYPE_VIEW_LONG_CLICKED -> "view_long_clicked"
        AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> "view_text_changed"
        AccessibilityEvent.TYPE_VIEW_FOCUSED -> "view_focused"
        AccessibilityEvent.TYPE_VIEW_SCROLLED -> "view_scrolled"
        else -> "accessibility_$eventType"
    }

    private fun buildTapEvent(
        sessionId: String,
        event: AccessibilityEvent,
        source: AccessibilityNodeInfo?,
        packageName: String,
        actionKind: String,
        stamp: EventTimeStamp,
    ): ObserverEvent {
        val boundsRect = Rect()
        val hasBounds = source != null && runCatching {
            source.getBoundsInScreen(boundsRect)
            true
        }.getOrDefault(false)
        val tap = OperatorTap(
            actionKind = actionKind,
            packageName = packageName,
            screenClass = AccessibilitySessionBridge.lastScreenClass
                ?: event.className?.toString(),
            elementClass = source?.className?.toString() ?: event.className?.toString(),
            viewId = source?.viewIdResourceName,
            bounds = if (hasBounds) {
                OperatorTap.Bounds(
                    left = boundsRect.left,
                    top = boundsRect.top,
                    right = boundsRect.right,
                    bottom = boundsRect.bottom,
                )
            } else {
                null
            },
            windowId = event.windowId,
        )
        val payload = buildJsonObject {
            put("actionKind", tap.actionKind)
            put("packageName", tap.packageName)
            put("screenClass", tap.screenClass)
            put("elementClass", tap.elementClass)
            put("viewId", tap.viewId)
            put("windowId", tap.windowId)
            val b = tap.bounds
            if (b != null) {
                put("boundsLeft", b.left)
                put("boundsTop", b.top)
                put("boundsRight", b.right)
                put("boundsBottom", b.bottom)
                put("boundsWidth", b.width)
                put("boundsHeight", b.height)
            }
            // Явно: координат пальца нет (нужен touch exploration / overlay — не используем).
            put("fingerXYAvailable", false)
        }.toString()
        return ObserverEvent(
            id = UUID.randomUUID().toString(),
            sessionId = sessionId,
            timestampMs = stamp.wallClockUtcMs,
            source = EventSource.OPERATOR,
            type = OperatorTap.EVENT_TYPE,
            payloadJson = payload,
            elapsedRealtimeNanos = stamp.elapsedRealtimeNanos,
            // Заполняется позже, когда OperatorBot передаст id действия.
            operatorActionId = null,
        )
    }

    private fun buildPayload(event: AccessibilityEvent, source: AccessibilityNodeInfo?): String {
        val isPassword = source?.isPassword == true
        val rawText = event.text.joinToString(separator = " ") { it?.toString().orEmpty() }
        val maskingActive = LocalMaskingGate.isMaskingActive()
        val textOut = if (maskingActive) {
            PiiMasker.maskText(
                PasswordMasker.maskIfNeeded(
                    text = rawText.ifBlank { null },
                    isPassword = isPassword,
                    hintText = source?.hintText?.toString(),
                    contentDescription = event.contentDescription?.toString(),
                    viewId = source?.viewIdResourceName,
                ),
            )
        } else {
            rawText.ifBlank { null }
        }
        val descOut = if (maskingActive) {
            PiiMasker.maskText(event.contentDescription?.toString())
        } else {
            event.contentDescription?.toString()
        }
        return buildJsonObject {
            put("packageName", event.packageName?.toString())
            put("className", event.className?.toString())
            put("text", textOut)
            put("contentDescription", descOut)
            put("viewId", source?.viewIdResourceName)
            put("isPassword", isPassword)
            put("maskingActive", maskingActive)
            put("itemCount", event.itemCount)
            put("fromIndex", event.fromIndex)
            put("toIndex", event.toIndex)
            put("scrollX", event.scrollX)
            put("scrollY", event.scrollY)
            put("windowId", event.windowId)
        }.toString()
    }

    private fun recycleQuietly(node: AccessibilityNodeInfo?) {
        try {
            node?.recycle()
        } catch (_: Exception) {
            // API 34+ recycle() may be no-op / deprecated; ignore.
        }
    }
}
