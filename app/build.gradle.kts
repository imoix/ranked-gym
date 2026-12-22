plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization") version "2.2.10"
    id("com.google.devtools.ksp")
}

android {
    namespace = "dev.rankedgym"
    compileSdk = 36
    defaultConfig {
        applicationId = "dev.rankedgym"
        minSdk = 34
        targetSdk = 36
        versionCode = 34
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        versionName = "1.0.0"
    }
    testBuildType = "release"
    val releaseCredentials = listOf(
        providers.environmentVariable("RANKEDGYM_RELEASE_STORE").orNull,
        providers.environmentVariable("RANKEDGYM_RELEASE_ALIAS").orNull,
        providers.environmentVariable("RANKEDGYM_RELEASE_STORE_PASSWORD").orNull,
        providers.environmentVariable("RANKEDGYM_RELEASE_KEY_PASSWORD").orNull,
    )
    val signingProvided = releaseCredentials.all { !it.isNullOrBlank() }
    require(signingProvided || releaseCredentials.all { it.isNullOrBlank() }) {
        "Provide all four Ranked-gym release signing variables, or none for an unsigned build."
    }
    if (signingProvided) {
        signingConfigs.create("publicRelease") {
            storeFile = file(requireNotNull(releaseCredentials[0]))
            keyAlias = requireNotNull(releaseCredentials[1])
            storePassword = requireNotNull(releaseCredentials[2])
            keyPassword = requireNotNull(releaseCredentials[3])
            storeType = "PKCS12"
        }
    }
    buildTypes {
        getByName("release") {
            signingConfig = signingConfigs.findByName("publicRelease")
            isDebuggable = false
        }
    }
    sourceSets["androidTest"].assets.srcDir("schemas")
    packaging {
        // Classifier JARs ship a standalone CLI plus native development files.
        // A debuggable Android APK accepts only the runtime libraries in lib/<abi>/.
        resources.excludes += setOf(
            "META-INF/native-image/**",
            "lib/*/tesseract",
            "lib/*/include/**",
            "lib/*/lib/**",
        )
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
ksp { arg("room.schemaLocation", "$projectDir/schemas") }

dependencies {
    implementation("androidx.work:work-runtime:2.11.2")
    implementation(project(":domain"))
    // Barcode and RU/EN label recognition run entirely on-device.
    implementation("com.google.zxing:core:3.5.4")
    implementation("androidx.camera:camera-camera2:1.5.1")
    implementation("androidx.camera:camera-lifecycle:1.5.1")
    implementation("androidx.camera:camera-view:1.5.1")
    implementation("org.bytedeco:tesseract:5.5.3-1.5.14")
    for (abi in listOf("android-arm64", "android-x86_64")) {
        implementation("org.bytedeco:tesseract:5.5.3-1.5.14:$abi")
        implementation("org.bytedeco:leptonica:1.87.0-1.5.14:$abi")
        implementation("org.bytedeco:javacpp:1.5.14:$abi")
    }
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    implementation(platform("androidx.compose:compose-bom:2025.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("androidx.room:room-runtime:2.8.3")
    implementation("androidx.datastore:datastore-preferences:1.2.1")
    ksp("androidx.room:room-compiler:2.8.3")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20250517")
}

