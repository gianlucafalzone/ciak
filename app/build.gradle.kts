import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// numero di versione: il numero del giro di GitHub (sempre crescente: Android installa sopra solo versioni più nuove)
val build = (System.getenv("VERSION_CODE") ?: "1").toInt()
// la chiave di firma di Ciak (segreti ANDROID_KEYSTORE e ANDROID_KEYSTORE_PASSWORD su GitHub).
// Senza: firma di prova, solo per provare
val keystore = System.getenv("KEYSTORE_FILE")

android {
    namespace = "app.ciak"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.ciak"
        minSdk = 26
        targetSdk = 35
        versionCode = build
        versionName = "1.$build"
    }

    signingConfigs {
        create("release") {
            if (keystore != null) {
                storeFile = file(keystore)
                storeType = "pkcs12"
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = "ciak"
                keyPassword = System.getenv("KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName(if (keystore != null) "release" else "debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions {
        // le schermate aperte su un Android simulato (OpenTest)
        unitTests.isIncludeAndroidResources = true
        // l'Android simulato (150 MB) si prende dalla copia di Maven Central tenuta da Google: l'originale ogni tanto rifiuta GitHub (429)
        unitTests.all { it.systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2") }
    }
    lint {
        // l'app si installa a mano, non dal Play Store
        checkReleaseBuilds = false
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    // FileProvider (l'aggiornamento da passare all'installatore)
    implementation("androidx.core:core:1.13.1")
    // le cartelle della scheda di memoria scelte con «Scegli la cartella» (lettore SD)
    implementation("androidx.documentfile:documentfile:1.0.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    // nei test android.jar ha solo gli stub (org.json lancia «Stub!»): la libreria vera
    testImplementation("org.json:json:20240303")
}
