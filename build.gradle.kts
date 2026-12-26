plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "app.padmapper"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.padmapper"
        minSdk = 26          // StrokeDescription.continueStroke (toques mantidos) exige API 26
        targetSdk = 34
        versionCode = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionName = "1.0.0"
    }

    signingConfigs {
        // Chave fixa (guardada no repositório como keystore.b64): todo APK novo instala por cima do anterior.
        create("padmapper") {
            storeFile = file("padmapper.jks")
            storePassword = "padmapper"
            keyAlias = "padmapper"
            keyPassword = "padmapper"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Assinado com a chave fixa do projeto (sideload).
            signingConfig = signingConfigs.getByName("padmapper")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
