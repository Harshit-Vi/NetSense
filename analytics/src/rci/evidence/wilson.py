"""Wilson interval utilities placeholder."""

from math import sqrt


def wilson_lower_bound(successes: int, trials: int, z: float = 1.96) -> float:
    """Compute Wilson lower bound for Bernoulli confidence."""
    if trials <= 0:
        return 0.0
    p = successes / trials
    denominator = 1 + (z**2 / trials)
    centre = p + z**2 / (2 * trials)
    margin = z * sqrt((p * (1 - p) + z**2 / (4 * trials)) / trials)
    return max(0.0, (centre - margin) / denominator)
