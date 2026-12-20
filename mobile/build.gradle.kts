plugins { id("com.android.application") }

val readerAssets = tasks.register<Sync>("copyReaderAssets") {
    from(rootProject.file("next")) { include("index.html", "reader.js", "store.js", "ui.css") }
    into(layout.buildDirectory.dir("generated/reader"))
}

android {
    namespace = "dev.chanflow.next"
    compileSdk = 35
    defaultConfig {
        applicationId = "dev.chanflow.next"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0-beta.1"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    sourceSets.getByName("main").assets.srcDir(layout.buildDirectory.dir("generated/reader"))
    signingConfigs {
        create("release") {
            System.getenv("CHANFLOW_KEYSTORE_PATH")?.let { storeFile = file(it) }
            storePassword = System.getenv("CHANFLOW_KEYSTORE_PASSWORD")
            keyAlias = "chanflow"
            keyPassword = System.getenv("CHANFLOW_KEYSTORE_PASSWORD")
        }
    }
    buildTypes {
        debug { applicationIdSuffix = ".debug" }
        release { signingConfig = signingConfigs.getByName("release") }
    }
}
tasks.named("preBuild").configure { dependsOn(readerAssets) }

dependencies {
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
}
