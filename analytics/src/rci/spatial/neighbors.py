"""Geohash centroid decoding and haversine neighbor discovery."""

from __future__ import annotations

from math import asin, cos, radians, sin, sqrt

_BASE32 = "0123456789bcdefghjkmnpqrstuvwxyz"
_BASE32_MAP = {ch: idx for idx, ch in enumerate(_BASE32)}
EARTH_RADIUS_KM = 6371.0088


def decode_geohash_bounds(geohash: str) -> dict[str, float]:
    """Decode a base-32 geohash string into bounding box and centroid coordinates."""
    if not geohash or any(ch not in _BASE32_MAP for ch in geohash):
        raise ValueError(f"Invalid geohash: {geohash!r}")

    lat_min, lat_max = -90.0, 90.0
    lon_min, lon_max = -180.0, 180.0
    is_even = True

    for ch in geohash:
        bits = _BASE32_MAP[ch]
        for mask in (16, 8, 4, 2, 1):
            if is_even:
                mid = (lon_min + lon_max) / 2.0
                if bits & mask:
                    lon_min = mid
                else:
                    lon_max = mid
            else:
                mid = (lat_min + lat_max) / 2.0
                if bits & mask:
                    lat_min = mid
                else:
                    lat_max = mid
            is_even = not is_even

    return {
        "lat_min": lat_min,
        "lat_max": lat_max,
        "lon_min": lon_min,
        "lon_max": lon_max,
        "lat_center": (lat_min + lat_max) / 2.0,
        "lon_center": (lon_min + lon_max) / 2.0,
    }


def haversine_km(lat1: float, lon1: float, lat2: float, lon2: float) -> float:
    """Compute great-circle haversine distance in kilometers."""
    dlat = radians(lat2 - lat1)
    dlon = radians(lon2 - lon1)
    a = sin(dlat / 2.0) ** 2 + cos(radians(lat1)) * cos(radians(lat2)) * sin(dlon / 2.0) ** 2
    return 2.0 * EARTH_RADIUS_KM * asin(sqrt(a))


def find_neighbor_cells(
    target_cell: str,
    candidate_cells: list[str],
    max_distance_km: float = 1.5,
) -> list[tuple[str, float]]:
    """Return candidate cells within max_distance_km of target_cell sorted by distance."""
    target = decode_geohash_bounds(target_cell)
    neighbors: list[tuple[str, float]] = []
    for cell in candidate_cells:
        if cell == target_cell:
            continue
        cand = decode_geohash_bounds(cell)
        dist = haversine_km(
            target["lat_center"],
            target["lon_center"],
            cand["lat_center"],
            cand["lon_center"],
        )
        if dist <= max_distance_km:
            neighbors.append((cell, round(dist, 4)))
    return sorted(neighbors, key=lambda item: item[1])
