package com.netsense.rci.map

import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Instant

sealed class MapLoadState {
    data object Loading : MapLoadState()
    data class Ready(
        val prefix: String,
        val cells: List<ConnectivityCellSummary>,
        val dataAsOf: String?,
        val isFromCache: Boolean,
        val isStale: Boolean,
        val isDemoData: Boolean
    ) : MapLoadState()

    data class Empty(val prefix: String, val isDemoData: Boolean) : MapLoadState()
    data class Error(val message: String, val cachedFallback: Ready?) : MapLoadState()
}

interface CellSummariesTransport {
    fun fetchPrefix(prefix: String, networkType: String? = null): CellSummariesResponse
    fun fetchRegions(): RegionsResponse
}

class HttpCellSummariesTransport(
    private val baseUrl: String,
    private val anonKey: String
) : CellSummariesTransport {

    override fun fetchPrefix(prefix: String, networkType: String?): CellSummariesResponse {
        val allCells = mutableListOf<ConnectivityCellSummary>()
        var afterCellId: String? = null
        var dataAsOf: String? = null
        var pages = 0

        do {
            val query = buildString {
                append("?prefix=").append(URLEncoder.encode(prefix, "UTF-8"))
                append("&limit=200")
                if (!networkType.isNullOrBlank() && networkType != "all") {
                    append("&network_type=").append(URLEncoder.encode(networkType, "UTF-8"))
                }
                if (!afterCellId.isNullOrBlank()) {
                    append("&after_cell_id=").append(URLEncoder.encode(afterCellId, "UTF-8"))
                }
            }
            val body = httpGet("$baseUrl/functions/v1/cell-summaries$query")
            val page = CellSummariesResponse.fromJsonString(body)
            if (dataAsOf == null) dataAsOf = page.dataAsOf
            allCells.addAll(page.cells)
            afterCellId = page.nextAfterCellId
            pages++
        } while (!afterCellId.isNullOrBlank() && pages < 10)

        return CellSummariesResponse(
            contractVersion = "1.0",
            dataAsOf = dataAsOf,
            nextAfterCellId = null,
            cells = allCells
        )
    }

    override fun fetchRegions(): RegionsResponse {
        val body = httpGet("$baseUrl/functions/v1/cell-summaries?mode=regions")
        return RegionsResponse.fromJsonString(body)
    }

    private fun httpGet(urlString: String): String {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8000
            readTimeout = 8000
            setRequestProperty("Accept", "application/json")
            if (anonKey.isNotBlank()) {
                setRequestProperty("apikey", anonKey)
                setRequestProperty("Authorization", "Bearer $anonKey")
            }
        }
        try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.let { BufferedReader(InputStreamReader(it)).use { r -> r.readText() } } ?: ""
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code from cell-summaries: $text")
            }
            return text
        } finally {
            conn.disconnect()
        }
    }
}

/**
 * Per-prefix wholesale-replacement cache (API-03):
 * fetching a prefix replaces that entire prefix bucket atomically so withdrawn/suppressed
 * cells are removed rather than lingering as stale ghosts.
 */
class CellSummariesRepository(
    private val cacheDir: File?,
    private val transport: CellSummariesTransport?,
    private val clock: () -> Instant = { Instant.now() },
    private val staleAfterSeconds: Long = 86_400L,
    private val useDemoFixtures: Boolean = FlavorMapDataProvider.isDemoFlavor
) {
    private val memoryCache = LinkedHashMap<String, CellSummariesResponse>()

    fun loadPrefix(prefix: String, networkType: String? = null, forceRefresh: Boolean = true): MapLoadState {
        val normalized = prefix.trim().lowercase()
        if (normalized.length !in 4..5) {
            return MapLoadState.Error("Region prefix must be 4 or 5 geohash characters.", null)
        }

        if (useDemoFixtures) {
            val demo = FlavorMapDataProvider.loadDemoPrefix(normalized)
            return if (demo.cells.isEmpty()) {
                MapLoadState.Empty(normalized, isDemoData = true)
            } else {
                MapLoadState.Ready(
                    prefix = normalized,
                    cells = demo.cells,
                    dataAsOf = demo.dataAsOf,
                    isFromCache = false,
                    isStale = false,
                    isDemoData = true
                )
            }
        }

        if (forceRefresh && transport != null) {
            try {
                val fresh = transport.fetchPrefix(normalized, networkType)
                replacePrefixCache(normalized, fresh)
                return if (fresh.cells.isEmpty()) {
                    MapLoadState.Empty(normalized, isDemoData = false)
                } else {
                    MapLoadState.Ready(
                        prefix = normalized,
                        cells = fresh.cells,
                        dataAsOf = fresh.dataAsOf,
                        isFromCache = false,
                        isStale = isStaleTimestamp(fresh.dataAsOf),
                        isDemoData = false
                    )
                }
            } catch (e: Exception) {
                val cached = readPrefixCache(normalized)
                val fallback = cached?.takeIf { it.cells.isNotEmpty() }?.let {
                    MapLoadState.Ready(
                        prefix = normalized,
                        cells = it.cells,
                        dataAsOf = it.dataAsOf,
                        isFromCache = true,
                        isStale = isStaleTimestamp(it.dataAsOf),
                        isDemoData = false
                    )
                }
                return MapLoadState.Error(e.message ?: "Unable to fetch connectivity summaries.", fallback)
            }
        }

        val cached = readPrefixCache(normalized)
        return when {
            cached == null -> MapLoadState.Empty(normalized, isDemoData = false)
            cached.cells.isEmpty() -> MapLoadState.Empty(normalized, isDemoData = false)
            else -> MapLoadState.Ready(
                prefix = normalized,
                cells = cached.cells,
                dataAsOf = cached.dataAsOf,
                isFromCache = true,
                isStale = isStaleTimestamp(cached.dataAsOf),
                isDemoData = false
            )
        }
    }

    fun loadRegions(): List<RegionSummary> {
        if (useDemoFixtures) {
            return FlavorMapDataProvider.demoRegions()
        }
        return try {
            transport?.fetchRegions()?.regions ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun replacePrefixCache(prefix: String, response: CellSummariesResponse) {
        val normalized = prefix.trim().lowercase()
        // Wholesale replacement for this prefix (API-03): never merge with prior cells.
        memoryCache[normalized] = response
        val file = cacheFile(normalized) ?: return
        file.parentFile?.mkdirs()
        file.writeText(response.toJsonString())
    }

    fun readPrefixCache(prefix: String): CellSummariesResponse? {
        val normalized = prefix.trim().lowercase()
        memoryCache[normalized]?.let { return it }
        val file = cacheFile(normalized) ?: return null
        if (!file.exists()) return null
        return runCatching {
            CellSummariesResponse.fromJsonString(file.readText())
        }.onSuccess { memoryCache[normalized] = it }.getOrNull()
    }

    private fun cacheFile(prefix: String): File? =
        cacheDir?.let { File(it, "cell_summary_${prefix.replace(Regex("[^a-z0-9]"), "_")}.json") }

    private fun isStaleTimestamp(isoTimestamp: String?): Boolean {
        if (isoTimestamp.isNullOrBlank()) return true
        return runCatching {
            val ts = Instant.parse(isoTimestamp)
            clock().epochSecond - ts.epochSecond > staleAfterSeconds
        }.getOrDefault(true)
    }
}
