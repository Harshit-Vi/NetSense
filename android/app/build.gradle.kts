import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("com.google.devtools.ksp")
}

val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val ingestUrl: String = (localProps.getProperty("NETSENSE_INGEST_URL") ?: "").trim()
val supabaseAnonKey: String = (localProps.getProperty("NETSENSE_ANON_KEY") ?: "").trim()

val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val releaseStoreFile: String? = (keystoreProps.getProperty("storeFile")
    ?: System.getenv("NETSENSE_KEYSTORE_PATH"))?.trim()?.takeIf { it.isNotEmpty() }
val releaseStorePassword: String? = (keystoreProps.getProperty("storePassword")
    ?: System.getenv("NETSENSE_KEYSTORE_PASSWORD"))?.trim()?.takeIf { it.isNotEmpty() }
val releaseKeyAlias: String? = (keystoreProps.getProperty("keyAlias")
    ?: System.getenv("NETSENSE_KEY_ALIAS"))?.trim()?.takeIf { it.isNotEmpty() }
val releaseKeyPassword: String? = (keystoreProps.getProperty("keyPassword")
    ?: System.getenv("NETSENSE_KEY_PASSWORD"))?.trim()?.takeIf { it.isNotEmpty() }
val hasReleaseSigning = releaseStoreFile != null &&
    releaseStorePassword != null &&
    releaseKeyAlias != null &&
    releaseKeyPassword != null

val appVersionName: String = (System.getenv("NETSENSE_VERSION_NAME") ?: "0.1.0").trim()
val appVersionCode: Int = (System.getenv("NETSENSE_VERSION_CODE")?.toIntOrNull() ?: 1).coerceAtLeast(1)

android {
    namespace = "com.netsense.rci"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.netsense.rci"
        minSdk = 26
        targetSdk = 34
        versionCode = appVersionCode
        versionName = appVersionName
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "INGEST_URL", "\"$ingestUrl\"")
        buildConfigField("String", "SUPABASE_ANON_KEY", "\"$supabaseAnonKey\"")
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = rootProject.file(releaseStoreFile!!)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    flavorDimensions += "environment"
    productFlavors {
        create("prod") {
            dimension = "environment"
            buildConfigField("boolean", "IS_DEMO_FLAVOR", "false")
        }
        create("demo") {
            dimension = "environment"
            applicationIdSuffix = ".demo"
            versionNameSuffix = "-demo"
            buildConfigField("boolean", "IS_DEMO_FLAVOR", "true")
        }
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.15"
    }

    buildTypes {
        release {
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            } else {
                logger.lifecycle("NetSense: No keystore.properties or NETSENSE_KEYSTORE_* env vars; release build will be unsigned.")
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.09.03")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.navigation:navigation-compose:2.8.1")
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.6.3")

    testImplementation("junit:junit:4.13.2")
    androidTestImplementation(composeBom)
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    // Compose's transitive Espresso 3.5.0 calls a removed InputManager API on API 37.
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
