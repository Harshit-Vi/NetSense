"""DBSCAN spatial clustering and clearly tagged sparse-cell estimation."""

from __future__ import annotations

from collections import Counter, defaultdict

import numpy as np
from sklearn.cluster import DBSCAN

from rci.spatial.neighbors import EARTH_RADIUS_KM, decode_geohash_bounds, find_neighbor_cells

PROBLEM_CLASSES = {
    "coverage_dead_zone",
    "congestion_like_degradation",
    "handover_instability",
    "service_outage",
    "interference_suspected",
}


def cluster_problem_cells(
    diagnostic_records: list[dict],
    eps_km: float = 0.8,
    min_samples: int = 2,
) -> list[dict]:
    """Cluster nearby geohash cells experiencing connectivity problems using DBSCAN."""
    problem_cells = [
        rec
        for rec in diagnostic_records
        if rec.get("classification") in PROBLEM_CLASSES and rec.get("privacy_threshold_met")
    ]
    if not problem_cells:
        return []

    coords_rad = np.array(
        [
            [
                np.radians(decode_geohash_bounds(rec["coarse_cell_id"])["lat_center"]),
                np.radians(decode_geohash_bounds(rec["coarse_cell_id"])["lon_center"]),
            ]
            for rec in problem_cells
        ],
        dtype=np.float64,
    )

    eps_rad = eps_km / EARTH_RADIUS_KM
    labels = DBSCAN(eps=eps_rad, min_samples=min_samples, metric="haversine").fit_predict(
        coords_rad
    )

    grouped: dict[int, list[dict]] = defaultdict(list)
    for rec, cluster_id in zip(problem_cells, labels, strict=True):
        if cluster_id != -1:
            grouped[int(cluster_id)].append(rec)

    clusters: list[dict] = []
    for cluster_id, members in sorted(grouped.items()):
        class_counts = Counter(m["classification"] for m in members)
        dominant_issue = class_counts.most_common(1)[0][0]
        clusters.append(
            {
                "cluster_id": cluster_id,
                "cell_ids": sorted({m["coarse_cell_id"] for m in members}),
                "cell_count": len(members),
                "dominant_classification": dominant_issue,
                "evidence_source": "observed_aggregate",
            }
        )
    return clusters


def estimate_sparse_cell(
    target_cell: str,
    observed_diagnostics: list[dict],
    max_distance_km: float = 2.0,
) -> dict | None:
    """Estimate condition for an under-sampled cell from observed neighbors.

    Every returned estimate is explicitly tagged as inferred_estimate.
    """
    eligible = [
        d
        for d in observed_diagnostics
        if d.get("privacy_threshold_met") and d.get("evidence_source") == "observed_aggregate"
    ]
    by_cell = {d["coarse_cell_id"]: d for d in eligible}
    neighbors = find_neighbor_cells(
        target_cell,
        list(by_cell.keys()),
        max_distance_km=max_distance_km,
    )
    if len(neighbors) < 2:
        return None

    neighbor_classes = Counter(by_cell[cell]["classification"] for cell, _ in neighbors)
    predicted_class, votes = neighbor_classes.most_common(1)[0]
    confidence = round(min(0.75, 0.4 + 0.1 * votes), 2)

    return {
        "coarse_cell_id": target_cell,
        "classification": predicted_class,
        "prediction_confidence": confidence,
        "evidence_source": "inferred_estimate",
        "requires_verification": True,
        "supporting_neighbors": [
            {
                "coarse_cell_id": cell,
                "distance_km": dist,
                "classification": by_cell[cell]["classification"],
            }
            for cell, dist in neighbors
        ],
    }
