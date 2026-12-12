import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.hilt)
    alias(libs.plugins.ksp)
}

fun String.escapeForBuildConfig(): String =
    replace("\\", "\\\\").replace("\"", "\\\"")

fun readLocalProperty(project: Project, vararg keys: String): String {
    val localFile = project.rootProject.file("local.properties")
    if (!localFile.exists()) return ""
    val props = Properties().apply { localFile.inputStream().use { load(it) } }
    for (key in keys) {
        val value = props.getProperty(key)?.trim().orEmpty()
        if (value.isNotEmpty()) return value
    }
    return ""
}

/**
 * URL по умолчанию (не секрет): -PserverBaseUrl / gradle.properties `serverBaseUrl` /
 * env SERVER_BASE_URL / local.properties. Иначе Beget sslip.io.
 */
fun resolveServerBaseUrl(project: Project): String {
    // findProperty читает и -P, и gradle.properties.
    val fromProp = project.findProperty("serverBaseUrl")?.toString()?.trim().orEmpty()
    if (fromProp.isNotEmpty()) return fromProp.trimEnd('/')
    val fromEnv = System.getenv("SERVER_BASE_URL")?.trim().orEmpty()
    if (fromEnv.isNotEmpty()) return fromEnv.trimEnd('/')
    val fromLocal = readLocalProperty(project, "serverBaseUrl", "SERVER_BASE_URL")
    if (fromLocal.isNotEmpty()) return fromLocal.trimEnd('/')
    return "https://45-67-59-150.sslip.io"
}

/**
 * Ingest-ключ (= DEVICE_SHARED_KEY на сервере). Значение НЕ коммитить.
 * Источники: -PdeviceSharedKey / env DEVICE_SHARED_KEY / local.properties.
 * Пустой ключ допустим: debug/CI должны собираться; выгрузка тогда выкл.
 */
fun resolveDeviceSharedKey(project: Project): String {
    val fromProp = project.findProperty("deviceSharedKey")?.toString()?.trim().orEmpty()
    if (fromProp.isNotEmpty()) return fromProp
    val fromEnv = System.getenv("DEVICE_SHARED_KEY")?.trim().orEmpty()
    if (fromEnv.isNotEmpty()) return fromEnv
    return readLocalProperty(project, "deviceSharedKey", "DEVICE_SHARED_KEY")
}

android {
    namespace = "ru.gauttama.appobserver"
    compileSdk = 34

    defaultConfig {
        applicationId = "ru.gauttama.appobserver"
        minSdk = 26
        targetSdk = 34
        versionCode = 3
        versionName = "0.1.2"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // URL из gradle.properties; ключ — DEVICE_SHARED_KEY / -PdeviceSharedKey (не в UI).
        val serverBaseUrl = resolveServerBaseUrl(project)
        val deviceSharedKey = resolveDeviceSharedKey(project)
        buildConfigField("String", "SERVER_BASE_URL", "\"${serverBaseUrl.escapeForBuildConfig()}\"")
        buildConfigField("String", "DEVICE_API_KEY", "\"${deviceSharedKey.escapeForBuildConfig()}\"")
    }

    // Подпись release только из env/CI secrets — keystore не в репозитории.
    val releaseStoreFile = System.getenv("ANDROID_KEYSTORE_PATH")
    val releaseStorePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
    val releaseKeyAlias = System.getenv("ANDROID_KEY_ALIAS")
    val releaseKeyPassword = System.getenv("ANDROID_KEY_PASSWORD")
    val canSignRelease = !releaseStoreFile.isNullOrBlank() &&
        !releaseStorePassword.isNullOrBlank() &&
        !releaseKeyAlias.isNullOrBlank() &&
        !releaseKeyPassword.isNullOrBlank()

    if (canSignRelease) {
        signingConfigs {
            create("release") {
                storeFile = file(releaseStoreFile!!)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            if (canSignRelease) {
                signingConfig = signingConfigs.getByName("release")
            }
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
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(project(":core-model"))
    implementation(project(":core-storage"))
    implementation(project(":collector-accessibility"))
    implementation(project(":collector-voice"))
    implementation(project(":collector-screen"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui.core)
    implementation(libs.compose.foundation)
    implementation(libs.compose.tooling.preview)
    implementation(libs.compose.material3)
    debugImplementation(libs.compose.tooling)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.hilt.navigation.compose)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.ktor.client.core)
    implementation(libs.ktor.client.okhttp)
    implementation(libs.ktor.client.content.negotiation)
    implementation(libs.ktor.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
}
