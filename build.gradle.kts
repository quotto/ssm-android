import org.jlleitschuh.gradle.ktlint.tasks.KtLintCheckTask

plugins {
    id("com.android.application") version "9.1.1" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.10" apply false
    id("com.google.devtools.ksp") version "2.3.10" apply false
    id("com.google.gms.google-services") version "4.4.4" apply false
    id("com.google.firebase.crashlytics") version "3.0.8" apply false
    id("com.mikepenz.aboutlibraries.plugin.android") version "15.3.0" apply false
    id("org.jlleitschuh.gradle.ktlint") version "14.2.0" apply false
}

project(":app") {
    pluginManager.apply("org.jlleitschuh.gradle.ktlint")
    extensions.configure<org.jlleitschuh.gradle.ktlint.KtlintExtension> {
        version.set("1.8.0")
    }
    afterEvaluate {
        tasks.named<KtLintCheckTask>("runKtlintCheckOverMainSourceSet") {
            val listPath = providers.gradleProperty("codexKtlintFileList").orNull
            if (listPath != null) {
                val paths =
                    rootProject
                        .file(listPath)
                        .readBytes()
                        .toString(Charsets.UTF_8)
                        .split('\u0000')
                        .filter(String::isNotEmpty)
                setSource(paths.map(rootProject::file))
                outputs.upToDateWhen { false }
            }
        }
    }
}
