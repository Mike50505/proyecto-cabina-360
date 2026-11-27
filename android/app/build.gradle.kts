plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

val configuredApiBaseUrl = providers.gradleProperty("cabina360ApiBaseUrl")
    .orElse("http://10.0.2.2/")
    .map { url -> if (url.endsWith("/")) url else "$url/" }
val configuredWhatsAppNumber = providers.gradleProperty("cabina360WhatsAppNumber").orElse("")
// Sin identificadores escritos en el código: se leen de ~/.gradle/gradle.properties
// (cabina360GoogleWebClientId=...) o de la variable CABINA360_GOOGLE_WEB_CLIENT_ID.
// Si falta, el botón "Continuar con Google" se oculta.
val configuredGoogleWebClientId = providers.gradleProperty("cabina360GoogleWebClientId")
    .orElse(providers.environmentVariable("CABINA360_GOOGLE_WEB_CLIENT_ID"))
    .orElse("")

android {
    namespace = "com.cabina360.operator"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.cabina360.operator"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "API_BASE_URL", "\"${configuredApiBaseUrl.get()}\"")
        buildConfigField("String", "WHATSAPP_NUMBER", "\"${configuredWhatsAppNumber.get().filter(Char::isDigit)}\"")
        buildConfigField("String", "GOOGLE_WEB_CLIENT_ID", "\"${configuredGoogleWebClientId.get()}\"")
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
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

kotlin {
    jvmToolchain(17)
}

// Un APK de producción nunca debe hablar con el servidor por HTTP sin cifrar
// (el manifiesto de release además bloquea el tráfico en claro: la app no funcionaría).
tasks.matching { it.name == "preReleaseBuild" }.configureEach {
    doFirst {
        val url = configuredApiBaseUrl.get()
        if (!url.startsWith("https://")) {
            throw GradleException(
                "cabina360ApiBaseUrl debe usar https:// para builds release (valor actual: $url)."
            )
        }
    }
}

room {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.icons)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.datastore)
    implementation(libs.androidx.credentials)
    implementation(libs.googleid)
    implementation(libs.androidx.work)
    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.video)
    implementation(libs.androidx.camera.view)
    implementation(libs.androidx.media3.transformer)
    implementation(libs.androidx.media3.effect)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.ui)
    implementation(libs.zxing.core)

    implementation(libs.retrofit.core)
    implementation(libs.retrofit.serialization)
    implementation(libs.okhttp.logging)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso)
    androidTestImplementation(libs.androidx.room.testing)
    androidTestImplementation(platform(libs.androidx.compose.bom))
}
