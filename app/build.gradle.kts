plugins { id("com.android.application") }

val uiTest = providers.gradleProperty("checkUi").isPresent
android {
    namespace = "dev.redride"
    compileSdk = 37
    dependenciesInfo { includeInApk = false }
    packaging.jniLibs.keepDebugSymbols += "**/*.so"
    defaultConfig {
        applicationId = "dev.redride"
        minSdk = 33
        targetSdk = 37
        versionCode = 1
        versionName = "1.0.0"
        ndk { abiFilters += providers.gradleProperty("rideAbi").orElse("arm64-v8a").get() }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildTypes {
        release { isMinifyEnabled = false }
        debug { applicationIdSuffix = ".debug" }
    }
    if (uiTest) {
        sourceSets["test"].java.directories.add("../checks/ui")
        testOptions {
            unitTests.isIncludeAndroidResources = true
            unitTests.all {
                val sdk = providers.gradleProperty("roboSdk").orNull
                if (sdk != null) {
                    it.systemProperty("robolectric.dependency.dir", sdk)
                    it.systemProperty("robolectric.offline","true")
                }
                it.maxHeapSize = "1600m"
            }
        }
    }
}
dependencies {
    implementation("androidx.core:core:1.17.0")
    implementation("com.google.code.gson:gson:2.14.0")
    implementation("com.google.ai.edge.litertlm:litertlm-android:0.21.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20250517")
    if (uiTest) testImplementation("org.robolectric:robolectric:4.18.1")
}
