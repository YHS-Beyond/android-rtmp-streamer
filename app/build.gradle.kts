import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Optional release signing: keep secrets in ../keystore.properties (git-ignored).
val keystoreProperties = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

android {
    namespace = "com.example.rtmp"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.rtmp"
        minSdk = 23
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (keystoreProperties.isNotEmpty()) {
            create("release") {
                storeFile = rootProject.file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests {
            // Required by AGP's Compose preview tasks; also lets unit tests resolve resources.
            isIncludeAndroidResources = true
        }
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.rootencoder)
    testImplementation(libs.junit)
    debugImplementation(libs.androidx.compose.ui.tooling)
}

/**
 * 固定文件名的发布包：assembleRelease 结束后复制到 dist/RTMP-v<版本号>.apk，
 * 方便直接发给别人（原产物仍在 app/build/outputs/apk/release/）。
 * 名称在配置阶段算好（String），避免 configuration cache 无法序列化脚本对象。
 */
val distApkName = "RTMP-v${android.defaultConfig.versionName}.apk"
val distDir = rootProject.layout.projectDirectory.dir("dist")

val distRelease = tasks.register<Copy>("distRelease") {
    group = "distribution"
    description = "Copy the release APK to dist/$distApkName"
    dependsOn("packageRelease")
    from(layout.buildDirectory.dir("outputs/apk/release"))
    include("*.apk")
    exclude("*unsigned*")
    into(distDir)
    rename(".*\\.apk", distApkName)
}

tasks.matching { it.name == "assembleRelease" }.configureEach { finalizedBy(distRelease) }

// AGP 9 creates Compose-preview tasks per variant and requires unit tests to be enabled for
// every variant; otherwise the whole task list fails to build (Android Studio then shows none).
androidComponents {
    beforeVariants(selector().all()) { variant ->
        (variant as? com.android.build.api.variant.HasUnitTestBuilder)?.enableUnitTest = true
    }
}
