import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy
import java.util.Properties
import java.net.URI

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.kotlin.serialization)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

val sharedConfigFile = rootProject.file("shared/app.properties")
val sharedConfigText = sharedConfigFile.readText(Charsets.UTF_8)
val sharedLines = sharedConfigText.lineSequence().map(String::trim)
  .filter { it.isNotEmpty() && !it.startsWith('#') && !it.startsWith('!') }.toList()
val sharedKeys = sharedLines.map { it.substringBefore('=').trim() }
require(sharedLines.all { '=' in it && '\\' !in it && it.none { char -> char.code < 32 } } &&
  sharedKeys.all { Regex("[A-Za-z0-9_.]+").matches(it) } && sharedKeys.distinct().size == sharedKeys.size) {
  "Shared settings must use unique key=value lines without escape sequences"
}
val sharedConfig = Properties().apply { sharedConfigText.reader().use { load(it) } }
fun sharedValue(key: String): String = sharedConfig.getProperty(key)?.trim()?.takeIf { it.isNotEmpty() }
  ?: error("Missing shared setting: $key")
fun quotedConfig(value: String): String = "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
val sharedVersion = System.getenv("PPV_BUILD_VERSION")?.trim()?.takeIf { it.isNotEmpty() }
  ?: sharedValue("app.version")
require(Regex("(0|[1-9][0-9]{0,2})\\.(0|[1-9][0-9]{0,2})\\.(0|[1-9][0-9]{0,2})").matches(sharedVersion)) {
  "app.version must be MAJOR.MINOR.PATCH, each from 0 to 999"
}
val versionParts = sharedVersion.split('.').map(String::toInt)
val sharedVersionCode = versionParts[0] * 1_000_000 + versionParts[1] * 1_000 + versionParts[2]
require(sharedVersionCode > 0) { "app.version must be greater than 0.0.0" }
val apiBase = URI(sharedValue("api.baseUrl"))
require(apiBase.scheme in listOf("http", "https") && apiBase.host != null &&
  apiBase.userInfo == null && apiBase.query == null && apiBase.fragment == null &&
  sharedValue("api.baseUrl").endsWith('/')) { "Invalid shared api.baseUrl" }
val streamsPath = sharedValue("api.streamsPath")
require(Regex("[A-Za-z0-9_./-]+").matches(streamsPath) && !streamsPath.startsWith('/') &&
  ".." !in streamsPath.split('/')) { "Invalid shared api.streamsPath" }
val sharedStrings = mapOf(
  "app_name" to "app.name", "nav_home" to "nav.home", "nav_categories" to "nav.categories",
  "nav_channels" to "nav.channels", "nav_favorites" to "nav.favorites", "nav_search" to "nav.search",
  "action_refresh" to "action.refresh", "action_watch_now" to "action.watch",
)
val sharedThemes = listOf("background", "surface", "surfaceElevated", "surfaceHighlight", "primary",
  "onPrimary", "secondary", "onSecondary", "textPrimary", "textSecondary", "textMuted",
  "upcoming", "ended", "error", "border", "focusRing")
val updateRepository = sharedConfig.getProperty("updates.repository")?.trim().orEmpty()
  .ifEmpty { System.getenv("GITHUB_REPOSITORY").orEmpty() }
require(updateRepository.isEmpty() || Regex("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+").matches(updateRepository)) {
  "updates.repository must be owner/repository or blank"
}

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.aistudio.ppvst.kxmtvr"
    minSdk = 24
    targetSdk = 36
    versionCode = sharedVersionCode
    versionName = sharedVersion

    buildConfigField("String", "PPV_API_BASE_URL", quotedConfig(sharedValue("api.baseUrl")))
    buildConfigField("String", "PPV_STREAMS_PATH", quotedConfig(streamsPath))
    buildConfigField("String", "PPV_BRAND_NAME", quotedConfig(sharedValue("app.brand")))
    buildConfigField("String", "PPV_APP_NAME", quotedConfig(sharedValue("app.name")))
    buildConfigField("String", "PPV_UPDATE_REPOSITORY", quotedConfig(updateRepository))
    for (key in listOf("nav.home", "nav.categories", "nav.channels", "nav.favorites", "nav.search", "action.refresh", "action.info")) {
      buildConfigField("String", "PPV_" + key.replace('.', '_').uppercase(), quotedConfig(sharedValue(key)))
    }
    for ((resourceName, key) in sharedStrings) {
      // AGP escapes XML. Quote Android string syntax to preserve apostrophes and spaces.
      resValue("string", resourceName, "\"" + sharedValue(key).replace("\"", "\\\"") + "\"")
    }
    for (key in sharedThemes) {
      val color = sharedValue("theme.$key")
      require(Regex("#[0-9a-fA-F]{6}").matches(color)) { "theme.$key must be #RRGGBB" }
      val fieldName = key.replace(Regex("([a-z])([A-Z])"), "$1_$2").uppercase()
      buildConfigField("long", "PPV_COLOR_$fieldName", "0xFF${color.drop(1)}L")
    }
    for ((resourceName, key) in mapOf("tv_primary" to "primary", "tv_background" to "background", "tv_surface" to "surface", "tv_accent_cyan" to "secondary")) {
      resValue("color", resourceName, sharedValue("theme.$key"))
    }
    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  // Do not remove or modify these signingConfigs. They are necessary for building, installing,
  // and updating Android apps in AI Studio.
  signingConfigs {
    create("release") {
      val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks"
      storeFile = file(keystorePath)
      storePassword = System.getenv("STORE_PASSWORD")
      keyAlias = "upload"
      keyPassword = System.getenv("KEY_PASSWORD")
    }
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  buildTypes {
    release {
      isCrunchPngs = false
      isMinifyEnabled = false
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("debugConfig")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    compose = true
    buildConfig = true
    resValues = true
  }
  testOptions { unitTests { isIncludeAndroidResources = true } }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}

tasks.withType<org.gradle.api.tasks.testing.Test>().configureEach {
  testLogging {
    exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
  }
}

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
}

googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  // implementation(platform(libs.firebase.bom))
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  // implementation(libs.androidx.camera.camera2)
  // implementation(libs.androidx.camera.core)
  // implementation(libs.androidx.camera.lifecycle)
  // implementation(libs.androidx.camera.view)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.tv.material)
  implementation(libs.androidx.media3.exoplayer)
  implementation(libs.androidx.media3.exoplayer.hls)
  implementation(libs.androidx.media3.exoplayer.dash)
  implementation(libs.androidx.media3.ui)
  implementation(libs.androidx.media3.common)
  implementation(libs.kotlinx.serialization.json)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.webkit)
  // implementation(libs.androidx.room.ktx)
  // implementation(libs.androidx.room.runtime)
  implementation(libs.coil.compose)
  // implementation(libs.converter.moshi)
  implementation(libs.converter.kotlinx.serialization)
  // implementation(libs.firebase.ai)
  // Uncomment to use Firestore:
  // implementation(libs.firebase.firestore)

  // Uncomment ALL FOUR of the following dependencies together to use Firebase Auth and Google
  // Sign-In via Credential Manager:
  // implementation(libs.firebase.auth)
  // implementation(libs.androidx.credentials)
  // implementation(libs.androidx.credentials.play.services)
  // implementation(libs.googleid)
  // implementation(libs.firebase.appcheck.recaptcha)
  // implementation(libs.firebase.appcheck.debug)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.logging.interceptor)
  // implementation(libs.moshi.kotlin)
  implementation(libs.okhttp)
  // implementation(libs.play.services.location)
  implementation(libs.retrofit)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
  // "ksp"(libs.androidx.room.compiler)
  // "ksp"(libs.moshi.kotlin.codegen)
}
