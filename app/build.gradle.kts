import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

// Local JVM tests do not need Firebase resources. The normal Android build always
// applies this plugin and validates the checked-out staging configuration.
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
val productionApiBaseUrl = configuredValue("productionApiBaseUrl", "PRODUCTION_API_BASE_URL")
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

gradle.taskGraph.whenReady {
    if (allTasks.any { it.name.contains("production", ignoreCase = true) }) {
        BuildConfiguration.requireProductionUrl(productionApiBaseUrl.orEmpty(), stagingApiBaseUrl)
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
        }
        create("production") {
            dimension = "environment"
            buildConfigField(
                "String",
                "API_BASE_URL",
                "\"${productionApiBaseUrl ?: ""}\"",
            )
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
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (uploadSigningConfigured) {
                signingConfig = signingConfigs.getByName("upload")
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

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.06.01"))
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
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

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
    androidTestImplementation(platform("androidx.compose:compose-bom:2025.06.01"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
