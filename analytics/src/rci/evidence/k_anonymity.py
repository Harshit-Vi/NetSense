"""k-anonymity checks placeholder."""


def meets_k_anonymity(group_size: int, k: int = 10) -> bool:
    """Return True when aggregated group size meets threshold."""
    return group_size >= k
