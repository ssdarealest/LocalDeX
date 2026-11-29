import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.security.KeyStore
import java.security.PrivateKey
import java.security.cert.X509Certificate
import javax.naming.ldap.LdapName

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

fun releaseSigningValue(environment: String, property: String): String? =
    providers.environmentVariable(environment).orElse(providers.gradleProperty(property)).orNull?.takeIf { it.isNotEmpty() }

val releaseStorePath = releaseSigningValue("LOCALDEX_KEYSTORE_PATH", "localdex.signing.keystorePath")
val releaseStorePassword = releaseSigningValue("LOCALDEX_KEYSTORE_PASSWORD", "localdex.signing.storePassword")
val releaseKeyAlias = releaseSigningValue("LOCALDEX_KEY_ALIAS", "localdex.signing.keyAlias")
val releaseKeyPassword = releaseSigningValue("LOCALDEX_KEY_PASSWORD", "localdex.signing.keyPassword")
val signingValues = listOf(releaseStorePath, releaseStorePassword, releaseKeyAlias, releaseKeyPassword)
val hasReleaseSigning = signingValues.all { it != null }
check(signingValues.all { it == null } || hasReleaseSigning) {
    "Incomplete release signing configuration. Set LOCALDEX_KEYSTORE_PATH, LOCALDEX_KEYSTORE_PASSWORD, LOCALDEX_KEY_ALIAS, and LOCALDEX_KEY_PASSWORD together."
}

val requireReleaseSigning = tasks.register("requireReleaseSigning") {
    group = "verification"
    description = "Require a usable, non-debug signing identity before publishing a release."
    doLast {
        check(hasReleaseSigning) { "Release signing credentials are required for publication. Unsigned builds can use assembleRelease alone." }
        val store = KeyStore.getInstance(file(checkNotNull(releaseStorePath)), checkNotNull(releaseStorePassword).toCharArray())
        check(store.isKeyEntry(releaseKeyAlias)) { "The configured release signing alias is not a private key entry." }
        check(store.getKey(releaseKeyAlias, checkNotNull(releaseKeyPassword).toCharArray()) is PrivateKey) {
            "The configured release signing key is unavailable."
        }
        val certificate = store.getCertificate(releaseKeyAlias) as? X509Certificate
            ?: error("A release signing certificate is required.")
        check(LdapName(certificate.subjectX500Principal.name).rdns.none {
            it.type.equals("CN", ignoreCase = true) && it.value.toString().equals("Android Debug", ignoreCase = true)
        }) { "Android Debug certificates cannot sign LocalDeX releases." }
    }
}

if (hasReleaseSigning) {
    tasks.matching { it.name == "validateSigningRelease" }.configureEach { dependsOn(requireReleaseSigning) }
}

android {
    namespace = "org.localdex"
    compileSdk = 37
    compileSdkMinor = 2

    defaultConfig {
        applicationId = "org.localdex"
        minSdk = 30
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    if (hasReleaseSigning) {
        signingConfigs.create("release") {
            storeFile = file(checkNotNull(releaseStorePath))
            storePassword = releaseStorePassword
            keyAlias = releaseKeyAlias
            keyPassword = releaseKeyPassword
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            isDebuggable = true
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = if (hasReleaseSigning) signingConfigs.getByName("release") else null
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.isIncludeAndroidResources = true
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1,LICENSE.md,LICENSE-notice.md,LICENSE.txt,NOTICE.txt}"
            excludes += "META-INF/INDEX.LIST"
            excludes += "META-INF/io.netty.versions.properties"
            excludes += "META-INF/versions/*/OSGI-INF/MANIFEST.MF"
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

androidComponents {
    onVariants { variant ->
        val signingSuffix = if (variant.buildType == "release" && !hasReleaseSigning) "-unsigned" else ""
        variant.outputs.forEach { output ->
            output.outputFileName.set(
                output.versionName.map { version -> "LocalDeX-v$version-universal$signingSuffix.apk" }
            )
        }
    }
}

dependencies {
    implementation(project(":core:adb"))
    implementation(project(":core:scrcpy"))

    // AndroidX & Core
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.service)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.window)
    implementation(libs.androidx.datastore.preferences)

    // Jetpack Compose & Material 3
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    // Coroutines
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)

    // Security & Cryptography
    implementation(libs.bouncycastle.bcprov)

    // Testing
    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
}
