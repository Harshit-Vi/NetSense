# NetSense Android

## Supported Build & Toolchain Matrix (`G0.4`)

| Component | Version |
| :--- | :--- |
| Android Gradle Plugin (`com.android.application`) | `8.5.2` |
| Gradle Wrapper | `8.7` |
| Kotlin Android (`org.jetbrains.kotlin.android`) | `1.9.25` |
| KSP (`com.google.devtools.ksp`) | `1.9.25-1.0.20` |
| Compose Compiler (`kotlinCompilerExtensionVersion`) | `1.5.15` |
| Compose BOM | `2024.09.03` |
| Room (`room-runtime`, `room-ktx`, `room-compiler`) | `2.6.1` |
| AppCompat | `1.7.0` |
| JDK | `17` |
| `compileSdk` / `targetSdk` / `minSdk` | `34` / `34` / `26` |

> Do not merge major AGP, Kotlin, KSP, Compose BOM, or Room bumps independently; use a dedicated compatibility branch and run the full CI command below.

## Local Verification Command

```bash
cd android
./gradlew lintProdDebug testProdDebugUnitTest testDemoDebugUnitTest assembleProdDebug assembleProdRelease --no-daemon
```
