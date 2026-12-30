# NetSense v2 design system

Phase 1 records the current interface and the intended direction for Phases 3 and 4. No navigation, screen, color, icon or public level has changed. Use [the checklist](FEATURE_CHECKLIST.md) to track adoption.

## Existing assets and implementation

- Keep the Terrain N identity, layered terrain and four signal arcs. See the [approved reference](assets/netsense-approved-app-icon.jpg), [vector mark](design/logo.svg), [monochrome mark](design/logo-monochrome.svg), [wordmark](design/logo-wordmark.svg) and [review notes](design/visual-fidelity.md).
- [Design tokens](design/tokens.json), [Android resources](android/app/src/main/res/values/colors.xml) and [dashboard CSS](dashboard/src/index.css) share color values. Parity tests check token presence. They cannot prove legibility or brand fidelity. The [asset generator](scripts/brand/export_assets.py) draws diagonal PNG patterns. Review exported artwork against the reference before release.
- [MainActivity](android/app/src/main/java/com/netsense/rci/MainActivity.kt) currently opens Monitor, then offers Map, Insights and More. The app uses Material 3 inside a day/night window theme. Compose uses the default `MaterialTheme` without explicit brand light/dark schemes. The map already has region controls, an accessible list and a bottom sheet.
- [The web grid](dashboard/src/map/CellMap.tsx) colors **diagnostic categories**. [Android](android/app/src/main/java/com/netsense/rci/map/ConnectivityMapScreen.kt) colors **coverage levels**. Preserve separate legends. A suspected outage and a confirmed no-service area carry different evidence requirements.

## Color and meaning

Use brand colors for identity and controls. Use coverage colors for coverage only. Provide names and a distinct symbol or pattern in the legend, map, list and exports. The following are proposed pairings for opaque backgrounds. Ratios use relative luminance calculated from the repository hex values, rounded to two decimals.

| User-facing level | Current API | Fill | Text on solid fill | Proposed non-color cue |
| --- | --- | --- | --- | --- |
| Strong | `strong` | Green `#059669` | Navy, 4.77 to 1 | Three bars |
| Moderate | `moderate` | Orange `#D97706` | Navy, 5.64 to 1 | Two bars |
| Weak | `weak` | Red `#DC2626` | White, 4.83 to 1 | One bar and diagonal hatch |
| Confirmed no service | Future only | Black `#000000` | White, 21 to 1 | Crossed signal, high-contrast outline |
| Insufficient data | `unknown` | Grey `#64748B` | White, 4.76 to 1 | Dotted outline and question mark |

**Black is reserved.** Never derive it from a single `no_service` event, an outage classification, an estimate, a disabled radio, missing permissions, airplane mode, absent SIM, stale data, suppression or an empty response. Require an approved, versioned confirmation and expiry policy and compatibility tests before adding the state. When no public record exists, show a neutral empty-region message without disclosing whether a cell was suppressed.

The [current 4G rule file](analytics/src/rci/config/connectivity_rules.yaml) contains provisional signal and evidence cutoffs. Render the published level and reason. Do not recalculate public coverage from the latest handset reading. A missing measurement displays as “Unavailable” with no invented number. Keep units explicit, including dBm for RSRP and RSSI and dB for SINR.

### Theme roles

| Role | Proposed light theme | Proposed dark theme |
| --- | --- | --- |
| Base and raised surfaces | Soft white `#E8F0F2` and white | Midnight navy `#071827` and deep slate `#142B3B` |
| Main and secondary text | Navy and muted slate `#475569` | Soft white and tested lighter secondary text |
| Primary action | Teal `#168C89` with black text | Cyan `#36B7C5` with navy text |
| Brand detail | Forest green `#23865A` and teal | Cyan and teal |

Target at least 4.5 to 1 for ordinary text and 3 to 1 for large text and essential non-text boundaries. White on brand teal is about 4.08 to 1. Use a tested foreground for small text. Use opaque labels over translucent terrain, with keylines and focus indicators that survive both themes. Test the composed result over real imagery.

### Type, space and interaction

- Use Material 3 type roles and platform fonts on Android. Keep the web Inter/system stack. The token reference has a 24 px title and 14 px body. Use scalable sp for Android, with a proposed 24 sp heading, 16 sp reading text and 14 sp secondary labels. Align metric columns and keep value and unit together.
- Use the existing 4, 8, 16 and 24 spacing scale in dp on Android and CSS px on web. Use 6 and 12 corner radii for controls and cards. Reserve pill shapes for short filters. Prefer one primary action per surface.
- Keep interactive targets at least 48 dp on mobile. Respect system insets. Collapse secondary map controls into a sheet on compact screens. Use a rail and adjacent detail pane on wider screens. Keep the map selection and accessible list synchronized.
- Animate only meaningful changes, such as selecting a region or opening details. Respect reduced motion and system scale. Provide explicit recenter and stop-follow actions. Avoid automatic camera travel, flashing alerts and constant redraws.

## Proposed mobile destinations

| Destination | First useful content | Existing actions to preserve or relocate |
| --- | --- | --- |
| Map | Last safe region or region picker, level legend, data age, list switch | Search prefix, select network, switch view, refresh, inspect evidence. GPS follow requires permission. |
| Activity | Local history, journey controls, retention and playback gaps | Queue inspector, pending count and deletion remain distinct from history. |
| Monitor | Current collection state, permission needs, sample age and upload state | Consent, start, pause, resume, stop, sync and withdrawal. Never infer capture from an active service alone. |
| Insights | Region, period, protected observations and explanations | Share area summary with evidence and caveats. Show estimates separately. |
| Profile | Local preferences, privacy choices and storage | Charging and network preferences, low-data controls, export scope, deletion and revocation. Account creation is unnecessary. |

## State and content contract

| Situation | User experience |
| --- | --- |
| First use or consent off | Explore public aggregates independently. Explain what monitoring stores and shares before opt-in. |
| Permission denied or provider unavailable | Name the blocked capability and offer recovery or continued browsing. Never plot a substitute position. |
| Starting, collecting or interrupted | Show actual state and last sample separately. Expose stop both in the app and notification. |
| Queued, retrying, configuration error or synced | Distinguish waiting for network from server acknowledgement. Show safe, actionable messages without raw server responses or keys. |
| Empty, stale, offline or failed | Distinguish an empty successful query from a failed request. Label cache source and evidence time. Provide retry and preserve a valid last view. |
| Observation, estimate or demo | Label observed aggregates with window and counts. Label estimates with uncertainty, method and version. Keep synthetic data visibly identified through sharing. |
| Delete or withdraw | State which local data will be removed, when collection stops and the limits on deleting already-uploaded pseudonymous events. Explain Inspector JSON sensitivity before export. |

## Acceptance evidence

For Phase 3, capture key screens and error states on compact and expanded sizes in light and dark, at default and 200% font, with TalkBack and keyboard focus checks. Exercise navigation restoration, reduced motion, localization, cancellation and offline controls. The Android Hindi resource currently has zero translated keys and the dashboard Hindi dictionary is unreviewed. Require human review before presenting either as complete.

For Phase 4, test coverage overlays against light, dark and busy terrain, in grayscale and with color-vision simulations. Compare each accessible list entry with its selected map cell, observation period, network and source. Check low-memory fallback, gesture alternatives, local position privacy, frame times and battery use on hardware. Record results in [Project status](PROJECT_STATUS.md).
