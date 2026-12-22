plugins {
    id("com.android.application")
    id("com.google.gms.google-services")
    // The Flutter Gradle Plugin must be applied after the Android and Kotlin Gradle plugins.
    id("dev.flutter.flutter-gradle-plugin")
}

val releaseKeystorePath = System.getenv("SHYBLACK_KEYSTORE_PATH")
val releaseKeyAlias = System.getenv("SHYBLACK_KEY_ALIAS")
val releaseStorePassword = System.getenv("SHYBLACK_KEYSTORE_PASSWORD")
val releaseKeyPassword = System.getenv("SHYBLACK_KEY_PASSWORD")
val releaseSigningConfigured = listOf(
    releaseKeystorePath,
    releaseKeyAlias,
    releaseStorePassword,
    releaseKeyPassword,
).all { !it.isNullOrBlank() }

// Public half of the backend's entitlement-signing key (base64 SPKI, P-256).
// Public, not a secret. Blank = no token can verify = auto-accept stays OFF.
val entitlementPublicKey = (System.getenv("SHYBLACK_ENTITLEMENT_PUBLIC_KEY") ?: "")
    .trim()
    .also { require(it.matches(Regex("[A-Za-z0-9+/=]*"))) { "SHYBLACK_ENTITLEMENT_PUBLIC_KEY must be base64" } }

android {
    namespace = "com.shyblack.shyblack_smart_ride_accepter"
    compileSdk = flutter.compileSdkVersion
    ndkVersion = flutter.ndkVersion

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    defaultConfig {
        applicationId = "com.shyblack.shyblack_smart_ride_accepter"
        minSdk = 28
        targetSdk = flutter.targetSdkVersion
        versionCode = flutter.versionCode
        versionName = flutter.versionName
        buildConfigField("String", "ENTITLEMENT_PUBLIC_KEY", "\"$entitlementPublicKey\"")
        // Instrumented tests (src/androidTest). Run on an emulator only, never on
        // the live driving phone: connectedAndroidTest replaces the installed app.
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    packaging {
        // Same file in every BouncyCastle jar.
        resources.excludes += "META-INF/versions/9/OSGI-INF/MANIFEST.MF"
    }

    buildFeatures {
        buildConfig = true
    }

    signingConfigs {
        create("release") {
            if (releaseSigningConfigured) {
                storeFile = file(requireNotNull(releaseKeystorePath))
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            // Release credentials are supplied only through the build
            // environment. Debug signing remains limited to debug builds.
            signingConfig = if (releaseSigningConfigured) {
                signingConfigs.getByName("release")
            } else {
                null
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    // Real org.json for JVM unit tests (Android's stub throws off-device).
    testImplementation("org.json:json:20250517")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    implementation("com.google.mlkit:text-recognition:16.0.1")
    // Same BoM as the firebase_core/firebase_auth Flutter plugins (35.2.0):
    // the entitlement refresher needs the signed-in user's ID token.
    implementation(platform("com.google.firebase:firebase-bom:35.2.0"))
    implementation("com.google.firebase:firebase-auth")
    // Fast tap (2026-12-23): this phone's own Wireless debugging. LibADB Android
    // is used under Apache-2.0; Conscrypt gives it TLS 1.3 keying material and
    // bcpkix creates the self-signed certificate.
    implementation("com.github.MuntashirAkon:libadb-android:3.1.1")
    implementation("org.conscrypt:conscrypt-android:2.5.3")
    implementation("org.bouncycastle:bcpkix-jdk15to18:1.87")
}

flutter {
    source = "../.."
}

tasks.configureEach {
    if (name == "packageRelease" || name == "bundleRelease") {
        doFirst {
            check(releaseSigningConfigured) {
                "Release signing is not configured. Set SHYBLACK_KEYSTORE_PATH, " +
                    "SHYBLACK_KEY_ALIAS, SHYBLACK_KEYSTORE_PASSWORD, and " +
                    "SHYBLACK_KEY_PASSWORD in the authorized build environment."
            }
            // 2026-12-17: a release built without this key refuses every
            // server-signed subscription token ("paid but not synced").
            check(entitlementPublicKey.isNotEmpty()) {
                "SHYBLACK_ENTITLEMENT_PUBLIC_KEY is not set: this release could " +
                    "never verify a paid subscription. Set it in the build environment."
            }
        }
    }
}
