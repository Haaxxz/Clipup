plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val stableKeystoreFile = System.getenv("KEYSTORE_FILE")?.trim().orEmpty()
val stableKeystorePassword = System.getenv("KEYSTORE_PASSWORD")?.trim().orEmpty()
val stableKeyAlias = System.getenv("KEY_ALIAS")?.trim().orEmpty()
val stableKeyPassword = System.getenv("KEY_PASSWORD")?.trim().orEmpty()
val hasStableSigning = stableKeystoreFile.isNotBlank() &&
    stableKeystorePassword.isNotBlank() &&
    stableKeyAlias.isNotBlank() &&
    stableKeyPassword.isNotBlank() &&
    file(stableKeystoreFile).exists()

android {
    namespace = "app.clipboard.board"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.clipboard.board"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
    }


    signingConfigs {
        create("stable") {
            if (hasStableSigning) {
                storeFile = file(stableKeystoreFile)
                storePassword = stableKeystorePassword
                keyAlias = stableKeyAlias
                keyPassword = stableKeyPassword
            }
        }
    }

    buildTypes {
        debug {
            if (hasStableSigning) {
                signingConfig = signingConfigs.getByName("stable")
            }
        }
        release {
            if (hasStableSigning) {
                signingConfig = signingConfigs.getByName("stable")
            }
        }
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
}
