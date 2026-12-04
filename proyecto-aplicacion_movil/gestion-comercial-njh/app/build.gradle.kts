plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.google.services) apply false
}

if (file("google-services.json").isFile) apply(plugin = "com.google.gms.google-services")

val apiUrl = providers.gradleProperty("njhApiUrl").orElse("").get()
require(apiUrl.isEmpty() || (apiUrl.startsWith("https://") && apiUrl.endsWith("/") &&
        apiUrl.none { it.isWhitespace() || it == '"' || it == '\\' })) {
    "njhApiUrl debe ser una URL HTTPS terminada en /."
}

android {
    namespace = "com.example.gestion_comercial_njh"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.gestion_comercial_njh"
        minSdk = 28
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        viewBinding = true
        buildConfig = true
    }
    defaultConfig {
        buildConfigField("String", "API_URL", "\"$apiUrl\"")
        buildConfigField("boolean", "MODO_LOCAL", "false")
        buildConfigField("boolean", "AUTENTICACION_LOCAL", "false")
    }
    buildTypes.getByName("debug") {
        buildConfigField("String", "API_URL", "\"http://127.0.0.1:5044/\"")
        buildConfigField("boolean", "MODO_LOCAL", "true")
        buildConfigField("boolean", "AUTENTICACION_LOCAL", providers.gradleProperty("njhAutenticacionLocal")
            .map { (it == "true").toString() }.orElse("false").get())
    }
}

dependencies {
    implementation(libs.activity.ktx)
    implementation(libs.appcompat)
    implementation(libs.constraintlayout)
    implementation(libs.material)
    implementation(libs.lifecycle.viewmodel)
    implementation(libs.lifecycle.livedata)
    implementation(libs.recyclerview)
    implementation(libs.work.runtime)
    implementation(libs.datastore.preferences)
    implementation(libs.rxjava)
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.retrofit)
    implementation(libs.retrofit.gson)
    implementation(platform(libs.okhttp.bom))
    implementation(libs.okhttp)
    implementation(libs.gson)
    implementation(libs.maplibre)
    testImplementation(libs.junit)
    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(libs.ext.junit)
    androidTestImplementation(libs.test.runner)
}
