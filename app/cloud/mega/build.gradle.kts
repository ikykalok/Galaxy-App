plugins {
    alias(libs.plugins.androidLibrary)
}

val hasSwigGenerated = file("src/swigGenerated/java/nz/mega/sdk/MegaNode.java").exists() &&
    file("src/swigGenerated/java/nz/mega/sdk/MegaRequest.java").exists()

android {
    namespace = "com.dot.gallery.cloud.mega"
    compileSdk = 37

    defaultConfig {
        minSdk = 29
        consumerProguardFiles("proguard-rules.pro")
    }

    sourceSets.named("main") {
        jniLibs.srcDirs("src/main/jniLibs")
        if (hasSwigGenerated) {
            java.setSrcDirs(listOf("src/sdkHandwritten/java", "src/swigGenerated/java"))
            kotlin.setSrcDirs(listOf("src/main/kotlin", "src/sdkHandwritten/kotlin"))
        } else {
            java.setSrcDirs(listOf("src/fallbackSdk/java"))
            kotlin.setSrcDirs(listOf("src/main/kotlin", "src/fallbackSdk/kotlin"))
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.exifinterface)
    implementation(libs.kotlinx.coroutines.core)
    implementation("org.jetbrains:annotations:23.0.0")
}
