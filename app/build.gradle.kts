import com.android.build.gradle.internal.api.BaseVariantOutputImpl
import groovy.json.JsonSlurper
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
    id("com.google.gms.google-services") apply false
}

val stageRef = providers.gradleProperty("pingmeeVoiceStageRef").orNull.orEmpty()
val configuredFiles = listOf("config/private", "Archive/config/private").map(rootProject::file)
val firebaseConfig = file("google-services.json")
val firebaseSource = if (firebaseConfig.isFile) firebaseConfig else if (stageRef.isEmpty()) {
    configuredFiles.map { it.resolve("google-services.json") }.firstOrNull { it.isFile }
} else null
val hasFirebaseConfig = firebaseSource != null
if (providers.gradleProperty("requireFirebase").orNull == "true" && !hasFirebaseConfig) {
    throw GradleException("Firebase-enabled verification requires the private PingMee google-services.json.")
}
if (firebaseSource != null) {
    if (firebaseSource.length() == 0L) {
        throw GradleException("Firebase google-services.json at $firebaseSource is empty.")
    }
    val config = try {
        JsonSlurper().parse(firebaseSource) as? Map<*, *>
    } catch (e: Exception) {
        throw GradleException("Invalid JSON in Firebase config at $firebaseSource: ${e.message}", e)
    }
    val projectInfo = config?.get("project_info") as? Map<*, *>
    val clients = config?.get("client") as? List<*>
    val packageMatches = clients.orEmpty().any { client ->
        val clientInfo = (client as? Map<*, *>)?.get("client_info") as? Map<*, *>
        val androidInfo = clientInfo?.get("android_client_info") as? Map<*, *>
        androidInfo?.get("package_name") == "com.pingmee.app"
    }
    if (projectInfo?.get("project_id") != "pingmee-d2876" || !packageMatches) {
        throw GradleException("Firebase config must be for PingMee Android (com.pingmee.app).")
    }
    if (firebaseSource != firebaseConfig) firebaseSource.copyTo(firebaseConfig)
    pluginManager.apply("com.google.gms.google-services")
}

data class PingMeeVersion(val code: Int, val name: String)
val versionPropsFile = rootProject.file("version.properties")
fun readAppVersion(): PingMeeVersion {
    if (!versionPropsFile.isFile) throw GradleException(
        "Missing ${versionPropsFile}. Restore version.properties from the master source."
    )
    val raw = versionPropsFile.readText(Charsets.UTF_8).replace("\r\n", "\n")
    val m = Regex("""\AVERSION_CODE=([1-9][0-9]{0,9})\nVERSION_NAME=([0-9]+\.[0-9]+\.[0-9]+)\n?\z""").matchEntire(raw)
        ?: throw GradleException("Invalid canonical version.properties format.")
    val code = m.groupValues[1].toIntOrNull()
    val name = m.groupValues[2]
    if (code == null || code > 2_100_000_000 || name.substringAfterLast('.').toIntOrNull() == null) {
        throw GradleException("Canonical version is outside the supported range.")
    }
    return PingMeeVersion(code, name)
}
val appVersion = readAppVersion()
if (stageRef.isNotEmpty() && (!stageRef.matches(Regex("[a-z0-9]{20}")) ||
        stageRef == "jqaxymcmurmrfxzcezfv" || hasFirebaseConfig)) {
    throw GradleException("Voice staging requires a separate Supabase project, native debug UI, and no production Firebase config.")
}
val stageUrl = if (stageRef.isEmpty()) "" else "https://${stageRef}.supabase.co"
val supabaseFile = if (stageRef.isEmpty()) {
    (configuredFiles.map { it.resolve("supabase.properties") } + rootProject.file("supabase.properties"))
        .firstOrNull { it.isFile }
} else null
val localSupabase = Properties().apply { supabaseFile?.inputStream()?.use { load(it) } }
val suppliedSupabaseUrl = providers.gradleProperty("pingmeeSupabaseUrl")
    .orElse(providers.environmentVariable("PINGMEE_SUPABASE_URL")).orNull
val suppliedSupabaseKey = providers.gradleProperty("pingmeeSupabasePublishableKey")
    .orElse(providers.environmentVariable("PINGMEE_SUPABASE_PUBLISHABLE_KEY")).orNull
require((suppliedSupabaseUrl == null) == (suppliedSupabaseKey == null)) {
    "Supply the Supabase URL and publishable key together."
}
val supabaseUrl = (suppliedSupabaseUrl ?: localSupabase.getProperty("url")).orEmpty().trim().trimEnd('/')
val supabaseKey = (suppliedSupabaseKey ?: localSupabase.getProperty("publishableKey")).orEmpty().trim()
require(
    (supabaseUrl.isEmpty() && supabaseKey.isEmpty()) ||
        (supabaseUrl.matches(Regex("https://[a-z0-9]{20}\\.supabase\\.co")) &&
            supabaseKey.matches(Regex("sb_publishable_[A-Za-z0-9_-]+"))),
) { "Configure a Supabase project URL and public publishable key together." }
require(stageUrl.isEmpty() || supabaseUrl.isEmpty() || stageUrl == supabaseUrl) {
    "Voice staging must use its own Supabase configuration."
}

android {
    namespace = "com.pingmee.app"
    compileSdk = 36
    buildToolsVersion = "36.0.0"
    defaultConfig {
        applicationId = "com.pingmee.app"
        minSdk = 26
        targetSdk = 36
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        versionCode = appVersion.code
        versionName = appVersion.name
        buildConfigField("String", "PINGMEE_VOICE_STAGE_URL", "\"$stageUrl\"")
        buildConfigField("String", "PINGMEE_SUPABASE_URL", "\"$supabaseUrl\"")
        buildConfigField("String", "PINGMEE_SUPABASE_KEY", "\"$supabaseKey\"")
        manifestPlaceholders["pingmeeAuthScheme"] = if (stageRef.isEmpty()) "com.pingmee.app" else "com.pingmee.app.voiceqa"
    }
    androidResources {
        localeFilters += listOf("en", "ar", "de", "es", "fr", "hi", "in", "it", "ja", "ko", "pt", "ru", "ta")
    }
    buildFeatures {
        buildConfig = true
        compose = true
    }
    applicationVariants.all {
        val variant = this
        outputs.all {
            (this as BaseVariantOutputImpl).outputFileName =
                "PingMee_${variant.versionName}_build${variant.versionCode}_${variant.name}.apk"
        }
    }
    sourceSets {
        if (hasFirebaseConfig) {
            getByName("main").java.srcDir("src/firebase/java")
            if (file("src/firebase/AndroidManifest.xml").isFile) {
                getByName("debug").manifest.srcFile("src/firebase/AndroidManifest.xml")
                getByName("release").manifest.srcFile("src/firebase/AndroidManifest.xml")
            }
        }
    }
    buildTypes {
        getByName("debug") {
            if (stageRef.isNotEmpty()) applicationIdSuffix = ".voiceqa"
        }
        getByName("release") {
            buildConfigField("String", "PINGMEE_VOICE_STAGE_URL", "\"\"")
            if (stageRef.isNotEmpty()) {
                buildConfigField("String", "PINGMEE_SUPABASE_URL", "\"\"")
                buildConfigField("String", "PINGMEE_SUPABASE_KEY", "\"\"")
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
kotlin { jvmToolchain(17) }

dependencies {
    implementation("androidx.room:room-runtime:2.7.2")
    implementation("androidx.room:room-ktx:2.7.2")
    implementation("androidx.datastore:datastore-preferences:1.1.7")
    implementation("androidx.work:work-runtime-ktx:2.10.1")
    ksp("androidx.room:room-compiler:2.7.2")
    val composeBom = "androidx.compose:compose-bom:2025.05.01"
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test:core:1.6.1")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:rules:1.6.1")
    androidTestImplementation(platform(composeBom))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("org.json:json:20250107")
    implementation(platform(composeBom))
    // Retained: supplies modern transitive androidx.fragment for play-services-base/basement (avoids downgrade to 1.1.0).
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation(platform("com.google.firebase:firebase-bom:35.2.0"))
    implementation("com.google.firebase:firebase-messaging")
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

tasks.register("bumpVersion") {
    group = "versioning"
    description = "Increments VERSION_CODE by 1 and patch of VERSION_NAME in version.properties"
    doLast {
        val current = readAppVersion()
        val parts = current.name.split('.')
        val patch = parts.last().toInt()
        if (current.code >= 2_100_000_000 || patch == Int.MAX_VALUE) {
            throw GradleException("Version increment exceeds the integer range in ${versionPropsFile}.")
        }
        val nextCode = current.code + 1
        val nextName = "${parts[0]}.${parts[1]}.${patch + 1}"
        val tmp = Files.createTempFile(versionPropsFile.parentFile.toPath(), ".version-", ".tmp")
        try {
            tmp.toFile().writeText("VERSION_CODE=$nextCode\nVERSION_NAME=$nextName\n", Charsets.UTF_8)
            Files.move(tmp, versionPropsFile.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(tmp)
        }
        println("Bumped PingMee version to $nextName (build $nextCode)")
    }
}
gradle.taskGraph.whenReady {
    if (hasTask(":app:bumpVersion") && allTasks.size != 1) {
        throw GradleException("Run :app:bumpVersion alone, then invoke the build separately.")
    }
}
