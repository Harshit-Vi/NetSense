from rci.evidence.k_anonymity import meets_k_anonymity
from rci.evidence.wilson import wilson_lower_bound


def test_k_anonymity_threshold() -> None:
    assert meets_k_anonymity(10, k=10)
    assert not meets_k_anonymity(9, k=10)


def test_wilson_lower_bound_non_negative() -> None:
    assert wilson_lower_bound(0, 0) == 0.0
    value = wilson_lower_bound(5, 10)
    assert 0.0 <= value <= 1.0
