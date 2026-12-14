plugins {
    id("questlog.kmp.library")
    alias(libs.plugins.jetbrains.kotlin.plugin.serialization)
    alias(libs.plugins.buildconfig)
}

// Generates `internal object AutoBackupBuildFlags` into commonMain's generated sources, under build/. The value is the
// committed Gradle property `questlog.autoBackupAvailable` (gradle.properties), overridable with -P.
buildConfig {
    packageName("com.nikolasguillen.questlog.core.data.backup")
    className("AutoBackupBuildFlags")
    useKotlinOutput { internalVisibility = true }
    buildConfigField(
        "AVAILABLE",
        providers.gradleProperty("questlog.autoBackupAvailable").orNull?.toBoolean() ?: false,
    )
}

kotlin {
    android {
        // The release-reminder notification text lives in this module's own strings.xml.
        androidResources { enable = true }
    }

    sourceSets {
        commonMain.dependencies {
            implementation(project(":core:common"))
            implementation(project(":core:model"))
            implementation(project(":core:domain"))
            implementation(project(":core:network"))
            implementation(project(":core:database"))
            implementation(project(":core:cloud"))

            implementation(libs.koin.core)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.core)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.androidx.datastore.preferences.core)
            // :core:network's exceptions extend kotlinx.io.IOException, and the compiler needs it to name them.
            implementation(libs.kotlinx.io.core)
        }
        androidMain.dependencies {
            // ML Kit's on-device GenAI client has no multiplatform counterpart: Android only, reachable only from here.
            implementation(project(":core:ai"))

            implementation(libs.koin.android)
            implementation(libs.kotlinx.coroutines.android)
            implementation(libs.androidx.datastore.preferences)
            implementation(libs.androidx.work.runtime.ktx)
            implementation(libs.koin.androidx.workmanager)
        }
        androidHostTest.dependencies {
            implementation(libs.junit)
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.mockk)
        }
    }
}
