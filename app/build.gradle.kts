import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// La clave de firma no está en el repositorio: se lee de keystore.properties (ignorado por git).
// Sin ese archivo, la versión release se firma con la clave de depuración.
val signProps = Properties().also { p ->
    rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { p.load(it) }
}

android {
    namespace = "com.dinamicisland.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.dinamicisland.app"
        minSdk = 30
        targetSdk = 35
        versionCode = 22
        versionName = "2.11"
    }

    signingConfigs {
        if (signProps.getProperty("storeFile") != null) create("release") {
            storeFile = rootProject.file(signProps.getProperty("storeFile"))
            storePassword = signProps.getProperty("storePassword")
            keyAlias = signProps.getProperty("keyAlias")
            keyPassword = signProps.getProperty("keyPassword")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    testOptions { unitTests.isIncludeAndroidResources = true }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
}
