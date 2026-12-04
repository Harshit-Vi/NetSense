# Device-Impact & Adaptive Sampling Baseline Evaluation

> **Reporting rule:** All metrics produced by the JVM simulation harness (`CollectionLoopAndBaselineTest.kt`) are **simulated** proxies (`wakeupCount`, `samplingOpCount`, `capturedEventsCount`, `bytesQueued`). Physical-device CPU/energy benchmarks (`adb shell dumpsys batterystats`) are **owner-gated (WP18)** and never inferred from simulation.

## Scenarios Covered (`CollectionLoopAndBaselineTest`)
- `low_battery` / `power_save` (`BATTERY_SAVER`, 900s interval vs 60s fixed-rate baseline)
- `stable_network` (`NORMAL`, 300s interval vs 60s fixed-rate baseline)
- `degradation_burst` (`BURST`, 15s bounded interval + priority `no_service` / `network_loss` / `network_transition` capture)

## Run
```bash
cd android && ./gradlew testDebugUnitTest --tests "com.netsense.rci.telemetry.CollectionLoopAndBaselineTest" --no-daemon
```
