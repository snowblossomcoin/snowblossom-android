plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "org.snowblossom.android"
    compileSdk = 35

    defaultConfig {
        applicationId = "org.snowblossom.android"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.2.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName("debug")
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
    }

    packaging {
        resources {
            excludes += setOf(
                "META-INF/versions/9/OSGI-INF/MANIFEST.MF",
                "META-INF/DEPENDENCIES",
                "META-INF/LICENSE",
                "META-INF/LICENSE.txt",
                "META-INF/LICENSE.md",
                "META-INF/NOTICE",
                "META-INF/NOTICE.txt",
                "META-INF/NOTICE.md",
                "META-INF/INDEX.LIST",
                "META-INF/AL2.0",
                "META-INF/LGPL2.1",
                "META-INF/*.kotlin_module",
                "google/protobuf/*.proto",
            )
            pickFirsts += setOf(
                "org/bouncycastle/x509/CertPathReviewerMessages.properties",
                "org/bouncycastle/x509/CertPathReviewerMessages_de.properties",
            )
        }
    }
}

dependencies {
    // Bazel-built SnowBlossom core jars (synced via scripts/sync-snowblossom-core.sh)
    implementation(fileTree(mapOf("dir" to "libs", "include" to listOf("*.jar"))))

    // Cryptography (including Skein, secp256k1, DSTU4145, SPHINCS+, Dilithium, Falcon)
    implementation("org.bouncycastle:bcprov-jdk18on:1.80")

    // Protobuf & gRPC (OkHttp transport for Android)
    implementation("com.google.protobuf:protobuf-java:4.33.4")
    implementation("com.google.protobuf:protobuf-java-util:4.33.4")
    implementation("io.grpc:grpc-okhttp:1.75.0")
    implementation("io.grpc:grpc-protobuf:1.75.0")
    implementation("io.grpc:grpc-stub:1.75.0")
    implementation("javax.annotation:javax.annotation-api:1.3.2")

    // SnowBlossom lib & client dependencies
    implementation("org.bitcoinj:bitcoinj-core:0.15.10") {
        exclude(group = "org.bouncycastle")
        exclude(group = "com.google.protobuf")
        exclude(group = "org.slf4j")
    }
    implementation("com.lambdaworks:scrypt:1.4.0")
    implementation("com.google.guava:guava:33.3.1-android")
    implementation("commons-codec:commons-codec:1.11")
    implementation("org.apache.commons:commons-math3:3.6.1")
    implementation("com.thetransactioncompany:jsonrpc2-server:1.11")
    implementation("net.minidev:json-smart:2.4.7")
    implementation("org.slf4j:slf4j-nop:1.7.25")
    // Required at runtime because snowblossom.lib uses org.junit.Assert in production classes
    implementation("junit:junit:4.13.2")

    // QR Code generation & scanning (pure ZXing, no Google Play Services required)
    implementation("com.google.zxing:core:3.5.3")
    implementation("com.journeyapps:zxing-android-embedded:4.3.0") {
        isTransitive = false
    }
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.biometric:biometric:1.1.0")

    // AndroidX & Jetpack Compose
    val composeBom = platform("androidx.compose:compose-bom:2025.02.00")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")

    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:rules:1.6.1")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
}
