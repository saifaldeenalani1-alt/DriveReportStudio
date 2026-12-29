import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "com.saifuldeen.drivereportstudio"
    compileSdk = 35

    base {
        archivesName.set("DriveReportStudio")
    }

    defaultConfig {
        applicationId = "com.saifuldeen.drivereportstudio"
        minSdk = 26
        targetSdk = 35
        versionCode = 2
        versionName = "1.1.0"

        val clientId = localProps.getProperty("OAUTH_CLIENT_ID", "")
        val clientSecret = localProps.getProperty("OAUTH_CLIENT_SECRET", "")
        buildConfigField("String", "DEFAULT_CLIENT_ID", "\"$clientId\"")
        buildConfigField("String", "DEFAULT_CLIENT_SECRET", "\"$clientSecret\"")
    }

    signingConfigs {
        create("release") {
            val ks = file("../release-key.jks")
            if (ks.exists()) {
                storeFile = ks
                storePassword = localProps.getProperty("RELEASE_STORE_PASS", "")
                keyAlias = "drivereport"
                keyPassword = localProps.getProperty("RELEASE_KEY_PASS", "")
            }
        }
    }

    buildTypes {
        release {
            val ks = file("../release-key.jks")
            if (ks.exists()) {
                signingConfig = signingConfigs.getByName("release")
            }
            isMinifyEnabled = false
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

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.activity:activity-compose:1.9.3")

    implementation(platform("androidx.compose:compose-bom:2024.11.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    implementation("androidx.browser:browser:1.8.0")
    implementation("androidx.webkit:webkit:1.12.1")

    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("io.coil-kt:coil-video:2.7.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
}
