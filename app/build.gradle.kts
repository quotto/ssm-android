import java.util.Properties
import java.net.URI

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

// Local JVM tests do not need Firebase resources. Release workflows provide the
// matching protected Firebase configuration outside version control.
if (!project.hasProperty("skipGoogleServices")) {
    apply(plugin = "com.google.gms.google-services")
}

val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.isFile) {
        file.inputStream().use(::load)
    }
}

fun configuredValue(name: String, environmentName: String = name): String? =
    providers.gradleProperty(name).orNull?.trim()?.takeIf { it.isNotEmpty() }
        ?: providers.environmentVariable(environmentName).orNull?.trim()?.takeIf { it.isNotEmpty() }
        ?: localProperties.getProperty(name)?.trim()?.takeIf { it.isNotEmpty() }

val appVersion = BuildConfiguration.resolveVersion(
    environment = listOf(
        "GITHUB_ACTIONS",
        "VERSION_MAJOR",
        "VERSION_MINOR",
        "GITHUB_RUN_NUMBER",
    ).mapNotNull { name ->
        providers.environmentVariable(name).orNull?.let { name to it }
    }.toMap(),
    properties = listOf("localVersionName", "localVersionCode").mapNotNull { name ->
        configuredValue(name)?.let { name to it }
    }.toMap(),
)

val stagingApiBaseUrl = configuredValue("stagingApiBaseUrl", "STAGING_API_BASE_URL")
    ?: "https://ssm-stg.wackwack.net"
BuildConfiguration.requireStagingUrl(stagingApiBaseUrl)
val configuredProductionApiBaseUrl = configuredValue("productionApiBaseUrl", "PRODUCTION_API_BASE_URL")
// A non-routable value keeps local productionDebug unit tests deterministic;
// productionGate always requires the protected real endpoint below.
val productionApiBaseUrl = configuredProductionApiBaseUrl ?: "https://production.invalid"
val sharingTermsUrl = configuredValue("sharingTermsUrl", "SHARING_TERMS_URL").orEmpty()
val sharingPrivacyUrl = configuredValue("sharingPrivacyUrl", "SHARING_PRIVACY_URL").orEmpty()
val stagingSharingLinkBaseUrl = configuredValue("stagingSharingLinkBaseUrl", "STAGING_SHARING_LINK_BASE_URL").orEmpty()
val productionSharingLinkBaseUrl = configuredValue("productionSharingLinkBaseUrl", "PRODUCTION_SHARING_LINK_BASE_URL").orEmpty()
fun requirePolicyUrl(url: String, name: String) {
    val parsed = URI(url)
    require(parsed.scheme == "https" && !parsed.host.isNullOrBlank() && parsed.userInfo == null) { "$name must be an HTTPS URL" }
}
requirePolicyUrl(sharingTermsUrl, "sharingTermsUrl")
requirePolicyUrl(sharingPrivacyUrl, "sharingPrivacyUrl")
fun requireSharingLinkHost(url: String, name: String): String {
    requirePolicyUrl(url, name)
    val parsed = URI(url)
    require(parsed.path.isNullOrEmpty() || parsed.path == "/") { "$name must be an origin" }
    require(parsed.query == null && parsed.fragment == null && parsed.port == -1) { "$name must be an origin" }
    return requireNotNull(parsed.host)
}
val stagingSharingLinkHost = requireSharingLinkHost(stagingSharingLinkBaseUrl, "stagingSharingLinkBaseUrl")
val productionSharingLinkHost = requireSharingLinkHost(productionSharingLinkBaseUrl, "productionSharingLinkBaseUrl")
require(stagingSharingLinkHost != productionSharingLinkHost) { "staging and production sharing link hostnames must differ" }
val uploadKeystorePath = configuredValue("androidUploadKeystorePath", "ANDROID_UPLOAD_KEYSTORE_PATH")
val uploadKeyAlias = configuredValue("androidUploadKeyAlias", "ANDROID_UPLOAD_KEY_ALIAS")
val uploadKeystorePassword = configuredValue("androidUploadKeystorePassword", "ANDROID_UPLOAD_KEYSTORE_PASSWORD")
val uploadKeyPassword = configuredValue("androidUploadKeyPassword", "ANDROID_UPLOAD_KEY_PASSWORD")
val uploadSigningConfigured = listOf(
    uploadKeystorePath,
    uploadKeyAlias,
    uploadKeystorePassword,
    uploadKeyPassword,
).all { !it.isNullOrBlank() }
if (uploadSigningConfigured) {
    require(rootProject.file(uploadKeystorePath!!).isFile) {
        "androidUploadKeystorePath must point to an existing keystore"
    }
}

val productionGate = providers.gradleProperty("productionGate").orNull == "true"
if (productionGate) {
    require(URI(sharingTermsUrl).host != "example.com" && URI(sharingPrivacyUrl).host != "example.com") {
        "productionGate requires real sharing policy URLs"
    }
    require(listOf(stagingSharingLinkHost, productionSharingLinkHost).none { it.endsWith(".invalid") || it.endsWith(".test") }) {
        "productionGate requires real sharing link hostnames"
    }
}
gradle.taskGraph.whenReady {
    if (allTasks.any { it.name.contains("production", ignoreCase = true) }) {
        BuildConfiguration.requireProductionUrl(
            if (productionGate) configuredProductionApiBaseUrl.orEmpty() else productionApiBaseUrl,
            stagingApiBaseUrl,
        )
    }
}

android {
    namespace = "com.simplesubscriptionmanager"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.simplesubscriptionmanager"
        minSdk = 31
        targetSdk = 36
        versionCode = appVersion.code
        versionName = appVersion.name

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables { useSupportLibrary = true }
    }

    flavorDimensions += "environment"

    productFlavors {
        create("staging") {
            dimension = "environment"
            applicationIdSuffix = ".staging"
            buildConfigField("String", "API_BASE_URL", "\"$stagingApiBaseUrl\"")
            buildConfigField("String", "SHARING_TERMS_URL", "\"$sharingTermsUrl\"")
            buildConfigField("String", "SHARING_PRIVACY_URL", "\"$sharingPrivacyUrl\"")
            buildConfigField("String", "SHARING_LINK_HOST", "\"$stagingSharingLinkHost\"")
            manifestPlaceholders["sharingLinkHost"] = stagingSharingLinkHost
        }
        create("production") {
            dimension = "environment"
            buildConfigField("String", "API_BASE_URL", "\"${productionApiBaseUrl.orEmpty()}\"")
            buildConfigField("String", "SHARING_TERMS_URL", "\"$sharingTermsUrl\"")
            buildConfigField("String", "SHARING_PRIVACY_URL", "\"$sharingPrivacyUrl\"")
            buildConfigField("String", "SHARING_LINK_HOST", "\"$productionSharingLinkHost\"")
            manifestPlaceholders["sharingLinkHost"] = productionSharingLinkHost
        }
    }

    signingConfigs {
        if (uploadSigningConfigured) {
            create("upload") {
                storeFile = rootProject.file(uploadKeystorePath!!)
                storePassword = uploadKeystorePassword
                keyAlias = uploadKeyAlias
                keyPassword = uploadKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            ndk {
                debugSymbolLevel = "FULL"
            }
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (uploadSigningConfigured) {
                signingConfig = signingConfigs.getByName("upload")
            }
        }
    }

    // The production gate runs the same instrumentation suite on both supported
    // API boundaries. The workflow supplies the software-rendering emulator flag.
    testOptions {
        managedDevices {
            localDevices {
                create("pixelApi31") {
                    device = "Pixel 2"
                    apiLevel = 31
                    systemImageSource = "aosp"
                    testedAbi = "x86_64"
                }
                create("pixelApi36") {
                    device = "Pixel 2"
                    apiLevel = 36
                    systemImageSource = "aosp"
                    testedAbi = "x86_64"
                }
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true; buildConfig = true }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
}

androidComponents {
    beforeVariants { variant ->
        if (variant.name == "productionRelease") {
            variant.isMinifyEnabled = true
        }
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.06.01"))
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.navigation:navigation-compose:2.9.6")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.room:room-runtime:2.8.1")
    implementation("androidx.room:room-ktx:2.8.1")
    ksp("androidx.room:room-compiler:2.8.1")
    implementation("androidx.datastore:datastore-preferences:1.1.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation(platform("com.google.firebase:firebase-bom:34.2.0"))
    implementation("com.google.firebase:firebase-auth")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.10.2")
    implementation("com.squareup.moshi:moshi:1.15.2")
    implementation("com.google.zxing:core:3.5.4")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
    androidTestImplementation(platform("androidx.compose:compose-bom:2025.06.01"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

// Keep the repository's established generic task names usable after adding
// environment flavors. Each alias runs both variants so no environment can be
// omitted accidentally from local verification.
tasks.register("testDebugUnitTest") {
    group = "verification"
    dependsOn("testStagingDebugUnitTest", "testProductionDebugUnitTest")
}
tasks.register("lintDebug") {
    group = "verification"
    dependsOn("lintStagingDebug", "lintProductionDebug")
}
tasks.register("connectedDebugAndroidTest") {
    group = "verification"
    dependsOn("connectedStagingDebugAndroidTest", "connectedProductionDebugAndroidTest")
}
tasks.register("assembleDebugAndroidTest") {
    group = "build"
    dependsOn("assembleStagingDebugAndroidTest", "assembleProductionDebugAndroidTest")
}
