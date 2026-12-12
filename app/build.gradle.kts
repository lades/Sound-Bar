plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.canett.soundbar"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.canett.soundbar"
        minSdk = 26
        targetSdk = 35
        versionCode = 5
        versionName = "0.3.0"
    }

    // Clé fixe, versionnée exprès : chaque APK compilé par GitHub peut ainsi
    // remplacer le précédent sans désinstaller. Elle ne sert qu'avec -Psideload
    // (GitHub Actions) : sans cette option, la release sort non signée, comme
    // l'attend F-Droid, qui la signe de sa propre clé.
    val sideload = project.hasProperty("sideload")
    signingConfigs {
        create("soundbar") {
            storeFile = file("soundbar-sideload.p12")
            storeType = "pkcs12"
            storePassword = "soundbar-sideload"
            keyAlias = "soundbar"
            keyPassword = "soundbar-sideload"
        }
    }

    buildTypes {
        getByName("debug") {
            signingConfig = signingConfigs.getByName("soundbar")
        }
        getByName("release") {
            isMinifyEnabled = false
            if (sideload) signingConfig = signingConfigs.findByName("soundbar")
        }
    }

    // Pas de bloc chiffré « dépendances » dans l'APK : illisible hors de Google, F-Droid le refuse.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.documentfile:documentfile:1.0.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.5.1")

    implementation("io.coil-kt:coil-compose:2.7.0")
    // WebSocket de la molette et effacement sélectif de l'écran.
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    testImplementation("junit:junit:4.13.2")
}
