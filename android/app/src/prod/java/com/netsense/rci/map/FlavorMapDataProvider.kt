package com.netsense.rci.map

/**
 * Prod map data provider: zero bundled demo fixtures (AND-03).
 */
object FlavorMapDataProvider {
    const val isDemoFlavor: Boolean = false

    fun demoRegions(): List<RegionSummary> = emptyList()

    fun loadDemoPrefix(@Suppress("UNUSED_PARAMETER") prefix: String): CellSummariesResponse =
        CellSummariesResponse(dataAsOf = null, cells = emptyList())
}
