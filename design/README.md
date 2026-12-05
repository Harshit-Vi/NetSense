# NetSense Design System & Assets (`OD-1`)

- **Status**: `pending_owner_approval` (`OD-1` default: cell-and-bars concept on `#0D9488` teal).
- **Source of Truth**: [tokens.json](tokens.json) defines canonical brand colors, connectivity-level colors (`strong`, `moderate`, `weak`, `unknown`), spacing, radii, and typography shared between Android (`android/app/src/main/res/values/colors.xml`) and the Web Dashboard (`dashboard/src/index.css`).
- **Vector Masters**: [logo.svg](logo.svg) and [logo-monochrome.svg](logo-monochrome.svg) are original project vector artwork licensed under the repository license (no third-party copyrighted icons).
- **Parity**: Enforced by `test_design_tokens_match_android_and_dashboard` in `analytics/tests/test_p8_cross_cutting_gates.py`.
