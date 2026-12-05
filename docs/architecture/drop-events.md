# NetSense Drop-Event Semantics (`no_service`, `network_loss`)

1. **Intentional disablement guard:** `no_service` and `network_loss` are never emitted when Airplane Mode is enabled or the SIM is absent (`RadioObserver.isRadioIntentionallyDisabled()`).
2. **Debounce (AND-12):** Rapid radio flaps within `10,000 ms` (`DropDebouncer`) are coalesced so transient transitions do not inflate drop counts.
3. **Stale `network_type` correction:** When `ServiceState` is `STATE_OUT_OF_SERVICE`, `PlatformRadioSource` reports `network_type = "unknown"` instead of a stale `4g`/`5g` value.
4. **Signal-less `signal_sample` guard (AND-11):** A `signal_sample` is never emitted unless at least one valid radio metric (`rsrp`, `rssi`, or `sinr`) is present; skipped samples increment `skipped_no_signal` locally without fabricating values.
