package com.netsense.rci.map

/**
 * Demo-only synthetic map data provider (AND-03).
 * Never compiled into prod builds.
 */
object FlavorMapDataProvider {
    const val isDemoFlavor: Boolean = true

    fun demoRegions(): List<RegionSummary> = listOf(
        RegionSummary(prefix = "tu9k2", cellCount = 6, lastWindowEnd = "2026-12-05T10:00:00Z")
    )

    fun loadDemoPrefix(prefix: String): CellSummariesResponse {
        val base = "tu9k2"
        if (!prefix.startsWith(base.take(4))) {
            return CellSummariesResponse(dataAsOf = "2026-12-05T10:00:00Z", cells = emptyList())
        }
        return CellSummariesResponse(
            dataAsOf = "2026-12-05T10:00:00Z",
            cells = listOf(
                ConnectivityCellSummary(
                    cellId = "tu9k2",
                    precision = 5,
                    networkType = "4g",
                    operatorClass = "all",
                    level = ConnectivityLevel.MODERATE,
                    levelReason = "moderate_signal",
                    evidenceStrength = EvidenceStrength.MEDIUM,
                    observationCount = 42,
                    windowCount = 4,
                    periodStart = "2026-12-05T08:00:00Z",
                    periodEnd = "2026-12-05T10:00:00Z",
                    lastWindowEnd = "2026-12-05T10:00:00Z",
                    rsrpMedian = -101.0,
                    sinrMedian = 7.5,
                    dropRatio = 0.04,
                    dropRatioLowerBound = 0.01,
                    rulesVersion = "conn-rules-v1",
                    generatedAt = "2026-12-05T10:01:00Z"
                ),
                ConnectivityCellSummary(
                    cellId = "tu9k29q",
                    precision = 7,
                    networkType = "4g",
                    operatorClass = "all",
                    level = ConnectivityLevel.STRONG,
                    levelReason = "strong_signal",
                    evidenceStrength = EvidenceStrength.HIGH,
                    observationCount = 28,
                    windowCount = 3,
                    periodStart = "2026-12-05T08:00:00Z",
                    periodEnd = "2026-12-05T10:00:00Z",
                    lastWindowEnd = "2026-12-05T10:00:00Z",
                    rsrpMedian = -88.0,
                    sinrMedian = 15.0,
                    dropRatio = 0.0,
                    dropRatioLowerBound = 0.0,
                    rulesVersion = "conn-rules-v1",
                    generatedAt = "2026-12-05T10:01:00Z"
                ),
                ConnectivityCellSummary(
                    cellId = "tu9k29r",
                    precision = 7,
                    networkType = "4g",
                    operatorClass = "all",
                    level = ConnectivityLevel.MODERATE,
                    levelReason = "moderate_signal",
                    evidenceStrength = EvidenceStrength.MEDIUM,
                    observationCount = 19,
                    windowCount = 2,
                    periodStart = "2026-12-05T08:00:00Z",
                    periodEnd = "2026-12-05T10:00:00Z",
                    lastWindowEnd = "2026-12-05T10:00:00Z",
                    rsrpMedian = -102.0,
                    sinrMedian = 6.0,
                    dropRatio = 0.05,
                    dropRatioLowerBound = 0.01,
                    rulesVersion = "conn-rules-v1",
                    generatedAt = "2026-12-05T10:01:00Z"
                ),
                ConnectivityCellSummary(
                    cellId = "tu9k29w",
                    precision = 7,
                    networkType = "4g",
                    operatorClass = "all",
                    level = ConnectivityLevel.WEAK,
                    levelReason = "high_drop_ratio",
                    evidenceStrength = EvidenceStrength.MEDIUM,
                    observationCount = 16,
                    windowCount = 2,
                    periodStart = "2026-12-05T08:00:00Z",
                    periodEnd = "2026-12-05T10:00:00Z",
                    lastWindowEnd = "2026-12-05T10:00:00Z",
                    rsrpMedian = -114.0,
                    sinrMedian = 1.0,
                    dropRatio = 0.25,
                    dropRatioLowerBound = 0.11,
                    rulesVersion = "conn-rules-v1",
                    generatedAt = "2026-12-05T10:01:00Z"
                ),
                ConnectivityCellSummary(
                    cellId = "tu9k29x",
                    precision = 7,
                    networkType = "4g",
                    operatorClass = "all",
                    level = ConnectivityLevel.UNKNOWN,
                    levelReason = "insufficient_evidence",
                    evidenceStrength = EvidenceStrength.LOW,
                    observationCount = 4,
                    windowCount = 1,
                    periodStart = "2026-12-05T08:00:00Z",
                    periodEnd = "2026-12-05T10:00:00Z",
                    lastWindowEnd = "2026-12-05T10:00:00Z",
                    rsrpMedian = null,
                    sinrMedian = null,
                    dropRatio = null,
                    dropRatioLowerBound = null,
                    rulesVersion = "conn-rules-v1",
                    generatedAt = "2026-12-05T10:01:00Z"
                )
            )
        )
    }
}
