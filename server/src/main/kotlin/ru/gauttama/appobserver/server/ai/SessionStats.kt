package ru.gauttama.appobserver.server.ai

import kotlinx.serialization.Serializable

@Serializable
data class SessionStats(
    val sessionId: String,
    val targetPackage: String? = null,
    val durationMs: Long,
    val eventCount: Int,
    val crashCount: Int,
    val anrCount: Int,
    val rageTapCount: Int,
    val deadClickCount: Int,
    val hangCount: Int,
    val screenFunnel: List<ScreenFunnelStep>,
    val aiAnalysisOptIn: Boolean = false,
)

@Serializable
data class ScreenFunnelStep(
    val screen: String,
    val enterCount: Int,
    val dropOffAfter: Int = 0,
)

@Serializable
data class PackagePeriodStats(
    val targetPackage: String,
    val fromMs: Long,
    val toMs: Long,
    val sessionCount: Int,
    val totalEvents: Int,
    val totalCrashes: Int,
    val totalAnrs: Int,
    val totalRageTaps: Int,
    val totalDeadClicks: Int,
    val totalHangs: Int,
    val avgDurationMs: Long,
    val screenFunnel: List<ScreenFunnelStep>,
)
