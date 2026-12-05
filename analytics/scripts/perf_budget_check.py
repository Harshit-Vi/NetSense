"""WP8.4 Reproducible Performance & Payload Budget Benchmark (analytics & web artifacts)."""

from __future__ import annotations

import json
import sys
import time
from datetime import UTC, datetime, timedelta
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parents[2]
if str(REPO_ROOT / "analytics" / "src") not in sys.path:
    sys.path.insert(0, str(REPO_ROOT / "analytics" / "src"))

from rci.evidence.connectivity_levels import compute_connectivity_levels_from_stats  # noqa: E402


def _synthetic_stats(num_cells: int, windows_per_cell: int = 3) -> list[dict]:
    now = datetime(2026, 12, 6, 0, 0, tzinfo=UTC)
    alphabet = "0123456789bcdefghjkmnpqrstuvwxyz"
    rows: list[dict] = []
    for i in range(num_cells):
        c5 = alphabet[(i // 1024) % 32]
        c6 = alphabet[(i // 32) % 32]
        c7 = alphabet[i % 32]
        cell_id = f"tv2n{c5}{c6}{c7}"
        for w in range(windows_per_cell):
            ws = now - timedelta(hours=(w + 1) * 2)
            we = ws + timedelta(hours=1)
            rows.append(
                {
                    "coarse_cell_id": cell_id,
                    "geohash_precision": 7,
                    "window_start": ws.strftime("%Y-%m-%dT%H:%M:%SZ"),
                    "window_end": we.strftime("%Y-%m-%dT%H:%M:%SZ"),
                    "network_type": "4g",
                    "operator_class": "",
                    "observation_count": 20,
                    "distinct_session_count": 12,
                    "rsrp_median": -90.0,
                    "sinr_median": 12.0,
                    "signal_failure_ratio": 0.02,
                }
            )
    return rows


def main() -> None:
    now = datetime(2026, 12, 6, 0, 0, tzinfo=UTC)
    results: dict[str, object] = {}
    for n in (500, 2000):
        stats = _synthetic_stats(n)
        t0 = time.perf_counter()
        levels = compute_connectivity_levels_from_stats(stats, now_dt=now)
        elapsed_ms = round((time.perf_counter() - t0) * 1000.0, 2)
        payload_bytes = len(json.dumps(levels[:200]).encode("utf-8"))
        results[f"cells_{n}"] = {
            "elapsed_ms": elapsed_ms,
            "levels_count": len(levels),
            "page_200_json_bytes": payload_bytes,
        }

    dist_js = list((REPO_ROOT / "dashboard" / "dist" / "assets").glob("*.js"))
    results["dashboard_js_bytes"] = sum(p.stat().st_size for p in dist_js)
    print(json.dumps(results, indent=2))


if __name__ == "__main__":
    main()
