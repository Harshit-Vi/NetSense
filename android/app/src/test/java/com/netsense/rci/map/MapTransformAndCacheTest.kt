package com.netsense.rci.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.time.Instant

class MapTransformAndCacheTest {

    private fun sampleCell(
        cellId: String,
        precision: Int,
        level: ConnectivityLevel = ConnectivityLevel.MODERATE,
        reason: String = "moderate_signal"
    ) = ConnectivityCellSummary(
        cellId = cellId,
        precision = precision,
        networkType = "4g",
        operatorClass = "all",
        level = level,
        levelReason = reason,
        evidenceStrength = EvidenceStrength.MEDIUM,
        observationCount = 20,
        windowCount = 2,
        periodStart = "2026-12-05T08:00:00Z",
        periodEnd = "2026-12-05T10:00:00Z",
        lastWindowEnd = "2026-12-05T10:00:00Z",
        rsrpMedian = -99.0,
        sinrMedian = 8.0,
        dropRatio = 0.03,
        dropRatioLowerBound = 0.01,
        rulesVersion = "conn-rules-v1",
        generatedAt = "2026-12-05T10:01:00Z"
    )

    @Test
    fun mixedPrecisionLayeringSuppressesParentWhenFineChildExists() {
        val parent5 = sampleCell("tu9k2", 5)
        val child7 = sampleCell("tu9k29q", 7, ConnectivityLevel.STRONG, "strong_signal")
        val sibling5 = sampleCell("tu9k3", 5)

        val resolved = MixedPrecisionLayering.resolve(listOf(parent5, child7, sibling5))
        assertEquals(1, resolved.suppressedParentCount)
        assertEquals(listOf("tu9k3", "tu9k29q"), resolved.visibleCells.map { it.cellId })
    }

    @Test
    fun prefixCachePerformsWholesaleReplacementAndDropsWithdrawnCells() {
        val tempDir = Files.createTempDirectory("netsense_map_cache").toFile()
        var current = CellSummariesResponse(
            dataAsOf = "2026-12-05T10:00:00Z",
            cells = listOf(sampleCell("tu9k29q", 7), sampleCell("tu9k29r", 7))
        )
        val transport = object : CellSummariesTransport {
            override fun fetchPrefix(prefix: String, networkType: String?) = current
            override fun fetchRegions() = RegionsResponse()
        }
        val repo = CellSummariesRepository(
            cacheDir = tempDir,
            transport = transport,
            clock = { Instant.parse("2026-12-05T10:05:00Z") },
            useDemoFixtures = false
        )

        val first = repo.loadPrefix("tu9k2", forceRefresh = true)
        assertTrue("Expected Ready but got $first", first is MapLoadState.Ready)
        assertEquals(2, (first as MapLoadState.Ready).cells.size)

        // Second fetch withdraws tu9k29r — wholesale replacement must remove it
        current = CellSummariesResponse(
            dataAsOf = "2026-12-05T11:00:00Z",
            cells = listOf(sampleCell("tu9k29q", 7))
        )
        val second = repo.loadPrefix("tu9k2", forceRefresh = true)
        assertTrue("Expected Ready but got $second", second is MapLoadState.Ready)
        assertEquals(listOf("tu9k29q"), (second as MapLoadState.Ready).cells.map { it.cellId })
    }

    @Test
    fun projectionProducesValidSlabsAndHitTestMatchesCell() {
        val cells = listOf(
            sampleCell("tu9k29q", 7, ConnectivityLevel.STRONG, "strong_signal"),
            sampleCell("tu9k29w", 7, ConnectivityLevel.WEAK, "high_drop_ratio")
        )
        val slabs = MapProjection.projectCells(cells, 800f, 600f, is3D = true)
        assertEquals(2, slabs.size)
        val hit = MapProjection.hitTest(slabs, slabs[0].topCenter)
        assertNotNull(hit)
        assertEquals(slabs[0].cell.cellId, hit?.cellId)
    }

    @Test
    fun unknownReasonMapsToHumanExplanation() {
        val text = MixedPrecisionLayering.humanReason("insufficient_evidence")
        assertTrue(text.contains("privacy", ignoreCase = true) || text.contains("observations", ignoreCase = true))
    }

    @Test
    fun responseParsersHandleEdgeAliasesNullRegionsAndMalformedCells() {
        val regRaw = """{"contract_version":"1.0","snapshot_generated_at":"2026-12-06T00:00:00Z","regions":[{"prefix":"tu9k","cell_count":1250}]}"""
        val regions = RegionsResponse.fromJsonString(regRaw)
        assertEquals("2026-12-06T00:00:00Z", regions.dataAsOf)
        assertEquals(1, regions.regions.size)
        assertEquals(1250, regions.regions[0].cellCount)
        assertEquals(null, regions.regions[0].lastWindowEnd)

        val cellRaw = """{"contract_version":"1.0","snapshot_generated_at":"2026-12-06T00:00:00Z","next_cursor":"tu9k29q","cells":[{"cell_id":"BAD!","precision":7},{"cell_id":"tu9k29q","precision":7,"network_type":"4g","operator_class":"all","level":"strong","level_reason":"strong_signal","evidence_strength":"high","observation_count":60,"window_count":3,"period_start":"2026-11-06T00:00:00Z","period_end":"2026-12-06T00:00:00Z","last_window_end":"2026-12-06T00:00:00Z","rules_version":"conn-rules-v1","generated_at":"2026-12-06T00:01:00Z"}]}"""
        val parsed = CellSummariesResponse.fromJsonString(cellRaw)
        assertEquals("2026-12-06T00:00:00Z", parsed.dataAsOf)
        assertEquals("tu9k29q", parsed.nextAfterCellId)
        assertEquals(1, parsed.cells.size)
        assertEquals("tu9k29q", parsed.cells[0].cellId)
    }
}
