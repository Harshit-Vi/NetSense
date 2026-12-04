# NetSense Diagnostic Classifications

- **healthy_coverage**: Adequate median signal and low signal-failure ratio without severe throughput collapse.
- **coverage_dead_zone**: Weak median RSRP/signal or elevated failure ratio consistent with poor radio coverage or terrain shadowing.
- **congestion_like_degradation**: Adequate radio signal paired with degraded throughput or elevated latency/packet loss.
- **handover_instability**: Elevated network transition rate with unstable radio or session continuity.
- **service_outage**: High `no_service` or `network_loss` ratio across multiple sessions in the window.
- **interference_suspected**: Acceptable RSRP paired with degraded SINR/quality.
- **unclassified_degradation**: Insufficient or mixed evidence; abstains from assigning a specific root cause.
