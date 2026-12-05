plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.google.services) apply false
}

val pruebasAisladas = providers.gradleProperty("njhPruebasAisladas").orNull == "true"
val autenticacionLocal = pruebasAisladas || providers.gradleProperty("njhAutenticacionLocal").orNull == "true"
val recursosReleasePruebas = providers.gradleProperty("njhReleasePruebasRes").orNull
val firebaseStaging = file("src/releasePruebas/google-services.json").isFile
val habilitarReleasePruebas = !pruebasAisladas && (firebaseStaging || recursosReleasePruebas != null)
if (!pruebasAisladas && recursosReleasePruebas == null && (file("google-services.json").isFile || firebaseStaging))
    apply(plugin = "com.google.gms.google-services")

val apiUrl = providers.gradleProperty("njhApiUrl").orElse("").get()
require(apiUrl.isEmpty() || (apiUrl.startsWith("https://") && apiUrl.endsWith("/") &&
        apiUrl.none { it.isWhitespace() || it == '"' || it == '\\' })) {
    "njhApiUrl debe ser una URL HTTPS terminada en /."
}
require(recursosReleasePruebas == null || (!pruebasAisladas && apiUrl.isNotEmpty())) {
    "Release de pruebas requiere su URL HTTPS y usa Firebase."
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
            proguardFile("proguard-rules.pro")
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
        if (habilitarReleasePruebas) {
            create("releasePruebas") {
                initWith(getByName("release"))
                applicationIdSuffix = ".releasepruebas"
                signingConfig = signingConfigs.getByName("debug")
                val urlPruebas = apiUrl.ifEmpty { "https://njh-staging.runasp.net/" }
                buildConfigField("String", "API_URL", "\"$urlPruebas\"")
                proguardFile("proguard-release-pruebas.pro")
                testProguardFile("proguard-instrumentacion.pro")
            }
        }
    }
    if (recursosReleasePruebas != null) {
        sourceSets.getByName("releasePruebas").res.directories.add(recursosReleasePruebas)
        testBuildType = "releasePruebas"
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
        if (pruebasAisladas) applicationIdSuffix = ".pruebas"
        val puertoLocal = if (pruebasAisladas) 5045 else 5044
        buildConfigField("String", "API_URL", "\"http://127.0.0.1:$puertoLocal/\"")
        buildConfigField("boolean", "MODO_LOCAL", "true")
        buildConfigField("boolean", "AUTENTICACION_LOCAL", autenticacionLocal.toString())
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
    implementation("com.github.PhilJay.MPAndroidChart:MPChartLib:v4.0.1")
    testImplementation(libs.junit)
    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(libs.ext.junit)
    androidTestImplementation(libs.test.runner)
}
