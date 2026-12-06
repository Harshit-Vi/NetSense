# NetSense Design System & Visual Identity

- **Approved Concept**: **Terrain N** (`terrain-n-signal-arcs`), matching [assets/netsense-approved-app-icon.jpg](../assets/netsense-approved-app-icon.jpg) (Midnight Navy `#071827` / Deep Slate `#142B3B` letterform `N`, Forest Green `#23865A` / Muted Teal `#168C89` / Signal Cyan `#36B7C5` layered terrain waves, and 4 wireless signal arcs on a Soft White `#E8F0F2` background).
- **Source of Truth**: [tokens.json](tokens.json) defines canonical brand colors and semantic connectivity-level colors (`strong`, `moderate`, `weak`, `unknown`) shared between Android (`android/app/src/main/res/values/colors.xml`) and the Web Dashboard (`dashboard/src/index.css`).
- **Vector Assets**: [logo.svg](logo.svg), [logo-monochrome.svg](logo-monochrome.svg), [dashboard/public/favicon.svg](../dashboard/public/favicon.svg), and [ic_launcher_foreground.xml](../android/app/src/main/res/drawable/ic_launcher_foreground.xml).
- **Parity**: Enforced by `test_design_tokens_match_android_and_dashboard` in `analytics/tests/test_p8_cross_cutting_gates.py`.
