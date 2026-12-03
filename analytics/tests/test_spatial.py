from rci.spatial.clustering import cluster_problem_cells, estimate_sparse_cell
from rci.spatial.neighbors import decode_geohash_bounds, find_neighbor_cells


def _diag(cell_id: str, classification: str, threshold_met: bool = True) -> dict:
    return {
        "diagnostic_id": f"diag_{cell_id}",
        "coarse_cell_id": cell_id,
        "classification": classification,
        "privacy_threshold_met": threshold_met,
        "evidence_source": "observed_aggregate",
    }


def test_geohash_decode_and_neighbors() -> None:
    bounds = decode_geohash_bounds("tv2nz4y")
    assert bounds["lat_min"] < bounds["lat_center"] < bounds["lat_max"]
    assert bounds["lon_min"] < bounds["lon_center"] < bounds["lon_max"]

    neighbors = find_neighbor_cells(
        "tv2nz4y", ["tv2nz4z", "tv2nz4w", "u4pruyd"], max_distance_km=1.0
    )
    neighbor_ids = [cell for cell, _ in neighbors]
    assert "tv2nz4z" in neighbor_ids
    assert "u4pruyd" not in neighbor_ids


def test_dbscan_clusters_nearby_problem_cells_and_ignores_healthy() -> None:
    records = [
        _diag("tv2nz4y", "coverage_dead_zone"),
        _diag("tv2nz4z", "coverage_dead_zone"),
        _diag("tv2nz4w", "coverage_dead_zone"),
        _diag("tv2nz4x", "healthy_coverage"),
        _diag("u4pruyd", "coverage_dead_zone"),
    ]
    clusters = cluster_problem_cells(records, eps_km=0.8, min_samples=2)
    assert len(clusters) == 1
    assert set(clusters[0]["cell_ids"]) == {"tv2nz4y", "tv2nz4z", "tv2nz4w"}
    assert clusters[0]["dominant_classification"] == "coverage_dead_zone"


def test_sparse_cell_estimation_is_tagged_inferred_estimate() -> None:
    observed = [
        _diag("tv2nz4y", "coverage_dead_zone"),
        _diag("tv2nz4z", "coverage_dead_zone"),
    ]
    estimate = estimate_sparse_cell("tv2nz4w", observed, max_distance_km=1.5)
    assert estimate is not None
    assert estimate["evidence_source"] == "inferred_estimate"
    assert estimate["requires_verification"] is True
    assert estimate["classification"] == "coverage_dead_zone"
