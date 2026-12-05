from rci.features.engineering import extract_cell_features
from rci.preprocessing.aggregation import rollup_cells_for_privacy
from rci.preprocessing.cleaning import deduplicate_events, filter_cellular_events
from rci.preprocessing.validation import validate_event, validate_events


def _make_event(event_id: str, cell: str, session: str, network: str = "4g") -> dict:
    return {
        "event_id": event_id,
        "event_time_bucket": "2026-10-03T13:00:00Z",
        "coarse_cell_id": cell,
        "event_type": "signal_sample",
        "network_type": network,
        "device_session_id": session,
        "rsrp": -95 if network != "wifi" else None,
        "sinr": None,
    }


def test_deduplicate_and_exclude_wifi() -> None:
    e1 = _make_event("11111111-1111-4111-8111-111111111111", "tv2nz4y", "sess_0000001")
    e_wifi = _make_event("22222222-2222-4222-8222-222222222222", "tv2nz4y", "sess_0000002", "wifi")
    deduped = deduplicate_events([e1, dict(e1), e_wifi])
    assert len(deduped) == 2
    cellular = filter_cellular_events(deduped)
    assert len(cellular) == 1
    assert cellular[0]["network_type"] == "4g"


def test_geohash_rollup_combines_sparse_cells_to_meet_k10() -> None:
    events = []
    for i in range(5):
        id0 = f"00000000-0000-4000-8000-00000000000{i}"
        id1 = f"00000000-0000-4000-8000-00000000001{i}"
        id2 = f"00000000-0000-4000-8000-00000000002{i}"
        events.append(_make_event(id0, "tv2nz4a", f"sess_a_{i:04d}"))
        events.append(_make_event(id1, "tv2nz4b", f"sess_b_{i:04d}"))
        events.append(_make_event(id2, "tv2nz4c", f"sess_a_{i:04d}"))

    groups = rollup_cells_for_privacy(events, min_sessions=10, min_observations=15)
    assert len(groups) == 1
    assert groups[0].coarse_cell_id == "tv2nz4"
    assert groups[0].geohash_precision == 6
    assert groups[0].distinct_session_count == 10
    assert groups[0].privacy_threshold_met is True


def test_missing_measurements_stay_none_and_local_time_bucket() -> None:
    e = _make_event("33333333-3333-4333-8333-333333333333", "tv2nz4y", "sess_0000001")
    features = extract_cell_features([e], local_utc_offset_hours=5.5)
    # 13:00 UTC + 5.5h = 18:30 local -> evening
    assert features["time_of_day_bucket"] == "evening"
    assert features["sinr_median"] is None
    assert features["download_speed_median_mbps"] is None


def test_validate_event_and_validate_events_enforce_schema_contract() -> None:
    valid_event = {
        "event_id": "33333333-3333-4333-8333-333333333333",
        "event_time_bucket": "2026-10-03T13:00:00Z",
        "coarse_cell_id": "tv2nz4y",
        "event_type": "signal_sample",
        "network_type": "4g",
        "device_session_id": "sess_0000001",
        "rsrp": -95,
    }
    ok, err = validate_event(valid_event)
    assert ok is True and err is None

    missing_required = dict(valid_event)
    del missing_required["coarse_cell_id"]
    ok_missing, err_missing = validate_event(missing_required)
    assert ok_missing is False and err_missing is not None

    wrong_type = dict(valid_event, rsrp="not-an-int")
    ok_type, err_type = validate_event(wrong_type)
    assert ok_type is False and err_type is not None

    prohibited_field = dict(valid_event, latitude=26.8467)
    valid_batch, rejected_batch = validate_events(
        [valid_event, missing_required, wrong_type, prohibited_field]
    )
    assert valid_batch == [valid_event]
    assert [idx for idx, _ in rejected_batch] == [1, 2, 3]
