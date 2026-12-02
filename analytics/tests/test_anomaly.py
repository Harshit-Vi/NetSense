import sys
from pathlib import Path

from rci.anomaly.detector import CellAnomalyDetector
from rci.features.engineering import extract_cell_features

REPO_ROOT = Path(__file__).resolve().parents[2]


def test_isolation_forest_flags_outage_shift_as_anomaly() -> None:
    if str(REPO_ROOT) not in sys.path:
        sys.path.insert(0, str(REPO_ROOT))
    from simulator.scenarios import healthy_network, service_outage

    baseline = [
        extract_cell_features(healthy_network.generate(seed=10 + i))
        for i in range(15)
    ]
    detector = CellAnomalyDetector(contamination=0.05, random_state=42).fit(baseline)

    normal_score = detector.score([extract_cell_features(healthy_network.generate(seed=99))])[0]
    outage_score = detector.score([extract_cell_features(service_outage.generate(seed=99))])[0]

    assert outage_score["is_anomaly"] is True
    assert outage_score["anomaly_score"] < normal_score["anomaly_score"]
