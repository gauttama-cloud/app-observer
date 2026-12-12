package ru.gauttama.universaltester.assertion

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import ru.gauttama.appobserver.core.model.ObserverEvent

/**
 * Проверяет декларативные [EventAssertionSpec] по уже собранным событиям Observer.
 * Только чтение журнала — никаких жестов.
 */
object EventAssertionEngine {

    private val json = Json { ignoreUnknownKeys = true }

    fun evaluateAll(
        specs: List<EventAssertionSpec>,
        events: List<ObserverEvent>,
        context: AssertionContext = AssertionContext(),
    ): List<AssertionOutcome> = specs.map { evaluate(it, events, context) }

    fun evaluate(
        spec: EventAssertionSpec,
        events: List<ObserverEvent>,
        context: AssertionContext = AssertionContext(),
    ): AssertionOutcome {
        val scoped = scopeEvents(events, spec.afterStepId, context)
        return when (spec.kind) {
            AssertionKind.EVENT_TYPE_PRESENT -> {
                val type = requireType(spec)
                val matched = scoped.filter { it.type == type }
                if (matched.size >= spec.minCount) {
                    pass(spec, "найдено ${matched.size} × $type (нужно ≥ ${spec.minCount})", matched)
                } else {
                    fail(spec, "ожидали ≥ ${spec.minCount} × $type, получили ${matched.size}")
                }
            }
            AssertionKind.EVENT_TYPE_ABSENT -> {
                val type = requireType(spec)
                val matched = scoped.filter { it.type == type }
                if (matched.isEmpty()) {
                    pass(spec, "событий $type нет")
                } else {
                    fail(spec, "неожиданно ${matched.size} × $type", matched)
                }
            }
            AssertionKind.MIN_EVENT_COUNT -> {
                if (scoped.size >= spec.minCount) {
                    pass(spec, "событий ${scoped.size} ≥ ${spec.minCount}", scoped.take(spec.minCount))
                } else {
                    fail(spec, "событий ${scoped.size} < ${spec.minCount}")
                }
            }
            AssertionKind.MAX_LATENCY_MS -> {
                val limit = spec.maxLatencyMs
                    ?: return skip(spec, "maxLatencyMs не задан")
                val latencyEvents = scoped.filter { it.type == "latency" }
                val offenders = latencyEvents.filter { latencyMsOf(it) ?: 0L > limit }
                if (offenders.isEmpty()) {
                    pass(
                        spec,
                        "latency ≤ ${limit}ms (${latencyEvents.size} событий)",
                        latencyEvents,
                    )
                } else {
                    fail(spec, "${offenders.size} latency > ${limit}ms", offenders)
                }
            }
            AssertionKind.HAS_OPERATOR_ACTION_ID -> {
                val actionId = spec.operatorActionId
                    ?: return skip(spec, "operatorActionId не задан")
                val matched = scoped.filter { it.operatorActionId == actionId }
                if (matched.isNotEmpty()) {
                    pass(spec, "есть корреляция operatorActionId=$actionId", matched)
                } else {
                    fail(spec, "нет событий с operatorActionId=$actionId")
                }
            }
            AssertionKind.NO_HANG_OR_ERROR -> {
                val hangLimit = spec.maxLatencyMs ?: context.defaultHangLatencyMs
                val errors = scoped.filter {
                    it.type == "session_error" || it.type == "error_screen"
                }
                val hangs = scoped.filter {
                    it.type == "latency" && (latencyMsOf(it) ?: 0L) > hangLimit
                }
                when {
                    errors.isNotEmpty() ->
                        fail(spec, "есть error-события: ${errors.size}", errors)
                    hangs.isNotEmpty() ->
                        fail(spec, "latency > ${hangLimit}ms: ${hangs.size}", hangs)
                    else ->
                        pass(spec, "нет session_error/error_screen и latency ≤ ${hangLimit}ms")
                }
            }
        }
    }

    private fun scopeEvents(
        events: List<ObserverEvent>,
        afterStepId: String?,
        context: AssertionContext,
    ): List<ObserverEvent> {
        if (afterStepId.isNullOrBlank()) return events
        val window = context.stepWindows[afterStepId] ?: return emptyList()
        return events.filter { window.contains(it.elapsedRealtimeNanos) }
    }

    private fun requireType(spec: EventAssertionSpec): String =
        spec.eventType?.takeIf { it.isNotBlank() }
            ?: error("eventType обязателен для ${spec.kind}")

    private fun latencyMsOf(event: ObserverEvent): Long? {
        val root = runCatching {
            json.parseToJsonElement(event.payloadJson) as? JsonObject
        }.getOrNull() ?: return null
        val keys = listOf("delayMs", "latencyMs", "durationMs", "ms")
        for (key in keys) {
            val el = root[key] as? JsonPrimitive ?: continue
            el.longOrNull?.let { return it }
            el.contentOrNull?.toLongOrNull()?.let { return it }
        }
        return null
    }

    private fun pass(
        spec: EventAssertionSpec,
        message: String,
        matched: List<ObserverEvent> = emptyList(),
    ) = AssertionOutcome(
        kind = spec.kind,
        status = AssertionStatus.PASSED,
        message = message,
        matchedEventIds = matched.map { it.id },
        afterStepId = spec.afterStepId,
        description = spec.description,
    )

    private fun fail(
        spec: EventAssertionSpec,
        message: String,
        matched: List<ObserverEvent> = emptyList(),
    ) = AssertionOutcome(
        kind = spec.kind,
        status = AssertionStatus.FAILED,
        message = message,
        matchedEventIds = matched.map { it.id },
        afterStepId = spec.afterStepId,
        description = spec.description,
    )

    private fun skip(spec: EventAssertionSpec, message: String) = AssertionOutcome(
        kind = spec.kind,
        status = AssertionStatus.SKIPPED,
        message = message,
        afterStepId = spec.afterStepId,
        description = spec.description,
    )
}
