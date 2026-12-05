# ADR 0002: Jetpack Compose & Navigation for Android UI (DEC-2)

- **Status:** Accepted (`DEC-2` default)
- **Date:** 2026-12-05

## Decision
Adopt Jetpack Compose (`androidx.compose:compose-bom:2024.09.03`, `ui`, `material3`, `activity-compose`, `navigation-compose`) for Android UI screens while keeping background service, Room queue, and WorkManager upload logic untouched in pure-JVM/service modules.

## Dependency Justification (Rule 14)
- **Purpose:** Replace single programmatic `LinearLayout` `MainActivity` with reactive `StateFlow`-driven screens (Consent/Onboarding, Home/Status, Data Inspector, Settings, Insights, Map).
- **Size impact:** ~1.8–2.5 MB DEX/APK with R8 shrinking enabled on `prod` release builds.
- **License:** Apache 2.0 (official AndroidX Jetpack).
- **Maintenance:** First-party Google AndroidX, actively maintained (`2024.09.03` BOM compatible with `compileSdk 34` / Kotlin 1.9).
- **Alternatives considered:** Imperative XML Views (`ViewBinding`) — rejected due to boilerplate for reactive state machines and future interactive map/list accessibility screens.
