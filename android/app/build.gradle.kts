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

// Firma del APK de producción (el que se instala en los teléfonos de los clientes).
// Nada va en el código: ruta y contraseñas salen de ~/.gradle/gradle.properties o de
// variables de entorno. Sin ellas el release se genera sin firmar (no se puede instalar).
fun signingValue(property: String, variable: String) =
    providers.gradleProperty(property).orElse(providers.environmentVariable(variable)).orNull
val releaseKeystore = signingValue("cabina360KeystoreFile", "CABINA360_KEYSTORE_FILE")
val releaseKeystorePassword = signingValue("cabina360KeystorePassword", "CABINA360_KEYSTORE_PASSWORD")
val releaseKeyAlias = signingValue("cabina360KeyAlias", "CABINA360_KEY_ALIAS")
val releaseKeyPassword = signingValue("cabina360KeyPassword", "CABINA360_KEY_PASSWORD")
val releaseSigningConfigured = listOf(releaseKeystore, releaseKeystorePassword, releaseKeyAlias, releaseKeyPassword)
    .all { !it.isNullOrBlank() }

android {
    namespace = "com.cabina360.operator"
    compileSdk = 37

    // Dos ediciones del mismo código, instalables a la vez (ids distintos):
    // - full:  la app de siempre, con servidor, cuentas y QR (com.cabina360.operator).
    // - local: sin red ni inicio de sesión; los videos se quedan en el teléfono
    //          (com.cabina360.operator.local). Su manifiesto no pide INTERNET.
    flavorDimensions += "edition"
    productFlavors {
        create("full") {
            dimension = "edition"
            isDefault = true
            buildConfigField("boolean", "LOCAL_ONLY", "false")
        }
        create("local") {
            dimension = "edition"
            applicationIdSuffix = ".local"
            versionNameSuffix = "-local"
            buildConfigField("boolean", "LOCAL_ONLY", "true")
        }
    }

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

    signingConfigs {
        if (releaseSigningConfigured) {
            create("release") {
                storeFile = file(requireNotNull(releaseKeystore))
                storePassword = releaseKeystorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            if (releaseSigningConfigured) signingConfig = signingConfigs.getByName("release")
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
// (La edición local no habla con ningún servidor, así que no aplica.)
tasks.matching { it.name == "preFullReleaseBuild" }.configureEach {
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
    implementation(libs.androidx.core.splashscreen)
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
