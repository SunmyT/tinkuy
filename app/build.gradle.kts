plugins {
    alias(libs.plugins.hilt)
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp) // NUEVO (Room)
    id("com.google.gms.google-services")
}

android {
    namespace = "com.proyecto.myapplicationtinkuy"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.proyecto.myapplicationtinkuy"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("boolean", "COMMERCIAL_SYNC_ENABLED",
            (providers.gradleProperty("tinkuyCommercialSync").orNull == "true").toString())
        buildConfigField("boolean", "FIREBASE_EMULATORS", "false")
        manifestPlaceholders["tinkuyEmulatorMode"] = "false"
        for ((field, property) in mapOf("CLOUDINARY_CLOUD" to "tinkuyCloudinaryCloudName",
            "CLOUDINARY_PRODUCTS_PRESET" to "tinkuyCloudinaryProductsPreset",
            "CLOUDINARY_PROFILES_PRESET" to "tinkuyCloudinaryProfilesPreset")) {
            val value = providers.gradleProperty(property).orNull.orEmpty()
            require(value.matches(Regex("[A-Za-z0-9_-]*"))) { "Invalid Cloudinary upload configuration" }
            buildConfigField("String", field, "\"$value\"")
        }
    }

    buildTypes {
        debug {
            val emulators = providers.gradleProperty("tinkuyFirebaseEmulators").orNull == "true"
            buildConfigField("boolean", "FIREBASE_EMULATORS", emulators.toString())
            manifestPlaceholders["tinkuyEmulatorMode"] = emulators.toString()
        }
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.work.runtime)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.ui.test.junit4)
    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)
    implementation("androidx.navigation:navigation-compose:2.9.6")
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)

    // Room (base de datos local)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    // Para usar .await() con las tareas de Firebase
    implementation(libs.coroutines.play)

    // Firebase
    implementation(platform("com.google.firebase:firebase-bom:34.19.0"))
    implementation("com.google.firebase:firebase-analytics")
    implementation("com.google.firebase:firebase-auth")
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.storage)
}
