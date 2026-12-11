package ru.gauttama.appobserver.server.ai

import org.jetbrains.exposed.sql.ResultRow
import org.jetbrains.exposed.sql.SortOrder
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.greaterEq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.lessEq
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import ru.gauttama.appobserver.server.db.EventsTable
import ru.gauttama.appobserver.server.db.SessionsTable

/**
 * SQL/in-memory агрегации по сессиям: длительность, события, краши/ANR,
 * rage-taps, мёртвые клики, зависания, воронка/отсев по экранам.
 */
object SessionAggregator {

    private val crashTypes = setOf("app_crash", "crash", "native_crash")
    private val anrTypes = setOf("anr", "application_not_responding")
    private val hangTypes = setOf("hang", "freeze", "ui_freeze", "watchdog")
    private val clickTypes = setOf("view_clicked", "click", "tap")
    private val screenTypes = setOf(
        "window_state_changed",
        "window_content_changed",
        "screen_changed",
        "activity_resumed",
    )

    fun aggregateSession(sessionId: String): SessionStats = transaction {
        val session = SessionsTable.selectAll()
            .where { SessionsTable.id eq sessionId }
            .singleOrNull()
            ?: throw NoSuchElementException("Сессия не найдена: $sessionId")

        val events = EventsTable.selectAll()
            .where { EventsTable.sessionId eq sessionId }
            .orderBy(EventsTable.timestampMs, SortOrder.ASC)
            .toList()

        buildStats(session, events)
    }

    fun aggregatePackage(
        targetPackage: String,
        fromMs: Long,
        toMs: Long,
        onlyOptIn: Boolean = true,
    ): PackagePeriodStats = transaction {
        val sessions = SessionsTable.selectAll()
            .where {
                (SessionsTable.startedAtMs greaterEq fromMs) and
                    (SessionsTable.startedAtMs lessEq toMs)
            }
            .toList()
            .filter { row ->
                val pkg = row[SessionsTable.targetPackage].orEmpty()
                pkg == targetPackage || pkg.split(",").map { it.trim() }.contains(targetPackage)
            }
            .filter { row ->
                !onlyOptIn || row[SessionsTable.aiAnalysisOptIn]
            }

        if (sessions.isEmpty()) {
            return@transaction PackagePeriodStats(
                targetPackage = targetPackage,
                fromMs = fromMs,
                toMs = toMs,
                sessionCount = 0,
                totalEvents = 0,
                totalCrashes = 0,
                totalAnrs = 0,
                totalRageTaps = 0,
                totalDeadClicks = 0,
                totalHangs = 0,
                avgDurationMs = 0,
                screenFunnel = emptyList(),
            )
        }

        val perSession = sessions.map { session ->
            val id = session[SessionsTable.id]
            val events = EventsTable.selectAll()
                .where { EventsTable.sessionId eq id }
                .orderBy(EventsTable.timestampMs, SortOrder.ASC)
                .toList()
            buildStats(session, events)
        }

        val funnelMerged = mergeFunnels(perSession.map { it.screenFunnel })
        PackagePeriodStats(
            targetPackage = targetPackage,
            fromMs = fromMs,
            toMs = toMs,
            sessionCount = perSession.size,
            totalEvents = perSession.sumOf { it.eventCount },
            totalCrashes = perSession.sumOf { it.crashCount },
            totalAnrs = perSession.sumOf { it.anrCount },
            totalRageTaps = perSession.sumOf { it.rageTapCount },
            totalDeadClicks = perSession.sumOf { it.deadClickCount },
            totalHangs = perSession.sumOf { it.hangCount },
            avgDurationMs = if (perSession.isEmpty()) {
                0
            } else {
                perSession.map { it.durationMs }.average().toLong()
            },
            screenFunnel = funnelMerged,
        )
    }

    fun listOptInSessionIdsPendingAnalysis(limit: Int = 20): List<String> = transaction {
        SessionsTable.selectAll()
            .where { SessionsTable.aiAnalysisOptIn eq true }
            .orderBy(SessionsTable.startedAtMs, SortOrder.DESC)
            .limit(limit)
            .map { it[SessionsTable.id] }
    }

    private fun buildStats(session: ResultRow, events: List<ResultRow>): SessionStats {
        val sessionId = session[SessionsTable.id]
        val started = session[SessionsTable.startedAtMs]
        val ended = session[SessionsTable.endedAtMs]
            ?: events.lastOrNull()?.get(EventsTable.timestampMs)
            ?: started
        val duration = (ended - started).coerceAtLeast(0)

        val types = events.map { it[EventsTable.type].lowercase() to it }
        val crashCount = types.count { (t, _) -> t in crashTypes || t.contains("crash") }
        val anrCount = types.count { (t, _) -> t in anrTypes || t.contains("anr") }
        val hangCount = types.count { (t, _) -> t in hangTypes } +
            countLongGaps(events, thresholdMs = 5_000)

        val clickEvents = events.filter { it[EventsTable.type].lowercase() in clickTypes }
        val rageTapCount = countRageTaps(clickEvents, windowMs = 800, minClicks = 3)
        val deadClickCount = countDeadClicks(events, afterClickMs = 1_500)

        val funnel = buildFunnel(events)

        return SessionStats(
            sessionId = sessionId,
            targetPackage = session[SessionsTable.targetPackage],
            durationMs = duration,
            eventCount = events.size,
            crashCount = crashCount,
            anrCount = anrCount,
            rageTapCount = rageTapCount,
            deadClickCount = deadClickCount,
            hangCount = hangCount,
            screenFunnel = funnel,
            aiAnalysisOptIn = session[SessionsTable.aiAnalysisOptIn],
        )
    }

    private fun countLongGaps(events: List<ResultRow>, thresholdMs: Long): Int {
        if (events.size < 2) return 0
        var count = 0
        for (i in 1 until events.size) {
            val gap = events[i][EventsTable.timestampMs] - events[i - 1][EventsTable.timestampMs]
            if (gap >= thresholdMs) count++
        }
        return count
    }

    private fun countRageTaps(clicks: List<ResultRow>, windowMs: Long, minClicks: Int): Int {
        if (clicks.size < minClicks) return 0
        var bursts = 0
        var i = 0
        while (i < clicks.size) {
            var j = i
            val start = clicks[i][EventsTable.timestampMs]
            while (j < clicks.size &&
                clicks[j][EventsTable.timestampMs] - start <= windowMs
            ) {
                j++
            }
            if (j - i >= minClicks) {
                bursts++
                i = j
            } else {
                i++
            }
        }
        return bursts
    }

    /**
     * Мёртвый клик: view_clicked без смены экрана в ближайшие [afterClickMs].
     */
    private fun countDeadClicks(events: List<ResultRow>, afterClickMs: Long): Int {
        var dead = 0
        events.forEachIndexed { index, row ->
            val type = row[EventsTable.type].lowercase()
            if (type !in clickTypes) return@forEachIndexed
            val t0 = row[EventsTable.timestampMs]
            val hasScreenChange = events.drop(index + 1).any { next ->
                val dt = next[EventsTable.timestampMs] - t0
                dt in 0..afterClickMs && next[EventsTable.type].lowercase() in screenTypes
            }
            if (!hasScreenChange) dead++
        }
        return dead
    }

    private fun buildFunnel(events: List<ResultRow>): List<ScreenFunnelStep> {
        val screens = mutableListOf<String>()
        for (row in events) {
            val type = row[EventsTable.type].lowercase()
            if (type !in screenTypes && type != "window_state_changed") continue
            val screen = extractScreen(row[EventsTable.payloadJson]) ?: continue
            if (screens.lastOrNull() != screen) {
                screens += screen
            }
        }
        if (screens.isEmpty()) return emptyList()

        val enterCounts = linkedMapOf<String, Int>()
        val dropOff = linkedMapOf<String, Int>()
        screens.forEachIndexed { idx, screen ->
            enterCounts[screen] = (enterCounts[screen] ?: 0) + 1
            if (idx == screens.lastIndex) {
                dropOff[screen] = (dropOff[screen] ?: 0) + 1
            }
        }
        return enterCounts.map { (screen, count) ->
            ScreenFunnelStep(
                screen = screen,
                enterCount = count,
                dropOffAfter = dropOff[screen] ?: 0,
            )
        }
    }

    private fun extractScreen(payloadJson: String): String? {
        // Простой разбор без полного JSON: className / screen / title
        val keys = listOf("\"className\"", "\"screen\"", "\"activity\"", "\"title\"", "\"window\"")
        for (key in keys) {
            val idx = payloadJson.indexOf(key)
            if (idx < 0) continue
            val colon = payloadJson.indexOf(':', idx)
            val firstQuote = payloadJson.indexOf('"', colon + 1)
            val secondQuote = payloadJson.indexOf('"', firstQuote + 1)
            if (firstQuote >= 0 && secondQuote > firstQuote) {
                val value = payloadJson.substring(firstQuote + 1, secondQuote).trim()
                if (value.isNotEmpty() && value != "null") return value.take(120)
            }
        }
        return null
    }

    private fun mergeFunnels(funnels: List<List<ScreenFunnelStep>>): List<ScreenFunnelStep> {
        val map = linkedMapOf<String, ScreenFunnelStep>()
        for (funnel in funnels) {
            for (step in funnel) {
                val prev = map[step.screen]
                if (prev == null) {
                    map[step.screen] = step
                } else {
                    map[step.screen] = prev.copy(
                        enterCount = prev.enterCount + step.enterCount,
                        dropOffAfter = prev.dropOffAfter + step.dropOffAfter,
                    )
                }
            }
        }
        return map.values.sortedByDescending { it.enterCount }
    }
}
