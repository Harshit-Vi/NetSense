# ADR 0003: Android 3D Connectivity Map Renderer (`DEC-7`)

- **Status**: Accepted
- **Date**: 2026-12-05
- **Supersedes / Relates to**: ADR 0002 (Android Compose UI)

## Context

NetSense needs an offline-first, low-end-device-friendly, zero-tracking spatial map in Android (`MAP-01`–`MAP-42`) that renders public `connectivity_cell_levels` aggregates (geohash-5, geohash-6, and geohash-7 cells) with:
- Clear 4-state connectivity encoding (`strong`, `moderate`, `weak`, `unknown`) using color + hatch/dot pattern + elevation/label.
- Mixed-precision layering so coarse geohash-5/6 cells never clutter or obscure fine geohash-7 cells.
- Zero third-party tile server or SDK telemetry requests, and minimal APK size overhead.
- Automatic or user-selected 2D flat-grid fallback (`MAP-02`) for low-end devices or accessibility preferences.

## Options Evaluated

1. **MapLibre GL Native / Custom OpenGL ES**:
   - Pros: Smooth vector tile panning/tilting at 60 fps.
   - Cons: Adds ~6–12 MB native `.so` per ABI to the APK, requires custom GL shader pipelines and vector tile styling or external tile URLs, and increases surface/EGL failure risk on older devices.
2. **Compose `Canvas` 2.5D Extruded Isometric Slab Renderer + 2D Flat-Grid Fallback (Selected)**:
   - Pros: **0 KB** native library delta; **0** third-party network/tile requests; works 100% offline with cached `connectivity_cell_levels` JSON; full control over deterministic painter's-algorithm depth sorting, hatch/stripe accessibility patterns, touch hit-testing, and seamless toggle to a 2D flat-grid fallback.
   - Cons: Designed for regional/local geohash grid inspection rather than continuous worldwide street-tile panning (street tiles are unnecessary for privacy-preserving cell-level connectivity exploration).

## Decision

Use a custom **Jetpack Compose `Canvas` 2.5D extruded isometric floating-slab renderer** as the default 3D view (`ConnectivityMapScreen`), paired with an **automatic and user-toggleable 2D flat-grid fallback** and a **TalkBack-accessible cell list view** (`MAP-31`).

## Consequences

- `Geohash.kt` provides `decodeBounds(geohash)` matching Python `decode_geohash_bounds` so cell centroids and bounding boxes are computed purely on-device from the public `cell_id`.
- No third-party map SDK dependencies or API keys are added to `android/app/build.gradle.kts`.
- `prod` release APK size remains minimal while guaranteeing zero external tile-server leakage.
