import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val localProperties = Properties()
val localPropertiesFile = rootProject.file("local.properties")
if (localPropertiesFile.exists()) {
    localPropertiesFile.inputStream().use { localProperties.load(it) }
}
val geminiApiKey = localProperties.getProperty("GEMINI_API_KEY", "").trim()

val localBackendCmakeFile = file("src/main/cpp/CMakeLists.txt")
val useLocalBackendStub = !localBackendCmakeFile.exists()

android {
    namespace = "com.kimjiahn.llmexperimentdemo"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.kimjiahn.llmexperimentdemo"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField(
            "String",
            "GEMINI_API_KEY",
            "\"${geminiApiKey.replace("\\", "\\\\").replace("\"", "\\\"")}\""
        )

        ndk {
            abiFilters += listOf("arm64-v8a", "x86_64")
        }

        if (localBackendCmakeFile.exists()) {
            externalNativeBuild {
                cmake {
                    arguments += "-DCMAKE_BUILD_TYPE=Release"
                    arguments += "-DBUILD_SHARED_LIBS=OFF"
                    arguments += "-DLLAMA_BUILD_COMMON=OFF"
                    arguments += "-DLLAMA_BUILD_EXAMPLES=OFF"
                    arguments += "-DLLAMA_BUILD_TESTS=OFF"
                    arguments += "-DLLAMA_BUILD_TOOLS=OFF"
                    arguments += "-DLLAMA_OPENSSL=OFF"
                    arguments += "-DGGML_NATIVE=OFF"
                    arguments += "-DGGML_BACKEND_DL=OFF"
                    arguments += "-DGGML_CPU_ALL_VARIANTS=OFF"
                    arguments += "-DGGML_LLAMAFILE=OFF"
                }
            }
        }
    }

    buildTypes {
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
    if (localBackendCmakeFile.exists()) {
        externalNativeBuild {
            cmake {
                path(localBackendCmakeFile)
                version = "3.22.1"
            }
        }
    }
    sourceSets {
        getByName("main") {
            if (useLocalBackendStub) {
                java.srcDir("src/localStub/java")
                kotlin.srcDir("src/localStub/java")
            }
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.okhttp)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
