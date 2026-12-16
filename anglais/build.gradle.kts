plugins {
    id("com.android.application")
}

android {
    namespace = "fr.luzconseils.vokki"
    compileSdk = 36
    buildToolsVersion = "36.0.0"

    defaultConfig {
        applicationId = "fr.luzconseils.vokki"   // changer cet identifiant crée une autre appli (progression non reprise)
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
        resValue("color", "fond_barres", "#f4f6ef")
        resValue("bool", "page_claire", "true")
        resValue("string", "app_name", "Vokki")
    }

    buildFeatures {
        resValues = true
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Pas de signingConfig : l’APK est signé après la construction (zipalign puis apksigner, voir INSTALL.md).
        }
    }

    sourceSets {
        getByName("main") {
            manifest.srcFile("../coquille/main/AndroidManifest.xml")
            java.srcDirs("../coquille/java")
            kotlin.srcDirs("../coquille/java")   // AGP 9 : les .kt hors src/main/java doivent être déclarés ici
            res.srcDirs("res")
            assets.srcDirs("../web")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        checkReleaseBuilds = false
    }
}

dependencies {
    implementation("androidx.webkit:webkit:1.18.0")
    implementation("androidx.activity:activity:1.13.0")
}
