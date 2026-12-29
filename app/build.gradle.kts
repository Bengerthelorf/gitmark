plugins { id("com.android.application") }

android {
    namespace = "com.snaix.gitmark"
    compileSdk = 37
    compileSdkMinor = 1
    buildToolsVersion = "36.0.0"
    defaultConfig {
        applicationId = "com.example.gitmark"
        minSdk = 26
        targetSdk = 36
        versionCode = 2
        versionName = "1.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildTypes.getByName("debug") {
        applicationIdSuffix = ".test"
        versionNameSuffix = "-test"
    }
    buildTypes.getByName("release") {
        isMinifyEnabled = true
        isShrinkResources = true
        proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
    }
    // The installable preview has release optimizations and its own app ID.
    // It shares the debug signing key and label. Only src/release uses the original identity.
    buildTypes.create("preview") {
        initWith(buildTypes.getByName("release"))
        matchingFallbacks += "release"
        applicationIdSuffix = ".test"
        versionNameSuffix = "-test"
        signingConfig = signingConfigs.getByName("debug")
    }
    androidResources {
        localeFilters += listOf("en", "en-rUS", "en-rGB", "zh", "zh-rCN", "zh-rTW",
            "zh-rHK", "b+zh+Hans", "b+zh+Hant")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    testOptions.unitTests.isIncludeAndroidResources = true
}
kotlin {
    compilerOptions.jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
}

dependencies {
    if (findProject(":sesl-design") != null) {
        implementation(project(":sesl-design"))
    } else {
        implementation("io.github.tribalfs:oneui-design:0.9.20+oneui8") {
            exclude(group = "sesl.androidx.picker", module = "picker-app")
            exclude(group = "sesl.androidx.picker", module = "picker-color")
            exclude(group = "androidx.camera")
            exclude(group = "com.google.android.gms", module = "play-services-mlkit-barcode-scanning")
            exclude(group = "com.google.mlkit", module = "barcode-scanning-common")
        }
    }
    implementation("io.github.oneuiproject:icons:1.1.0")
    implementation("androidx.activity:activity:1.13.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel:2.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.10.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.google.code.gson:gson:2.15.0")
    implementation("org.jsoup:jsoup:1.24.1")
    implementation("org.commonmark:commonmark:0.26.0")
    implementation("org.commonmark:commonmark-ext-gfm-tables:0.26.0")
    implementation("org.commonmark:commonmark-ext-gfm-strikethrough:0.26.0")
    implementation("org.commonmark:commonmark-ext-task-list-items:0.26.0")
    implementation("org.commonmark:commonmark-ext-autolink:0.26.0")
    implementation("com.caverock:androidsvg-aar:1.4")
    implementation("ru.noties:jlatexmath-android:0.2.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20250517")
    testImplementation("org.robolectric:robolectric:4.18.1")
}

tasks.withType<Test>().configureEach {
    maxHeapSize = "3g"
    systemProperty("robolectric.dependency.repo.url", "https://repo.maven.apache.org/maven2")
    listOf("maven.repo.local", "robolectric.dependency.dir", "gitmark.fixtures", "gitmark.screens").forEach { key ->
        providers.systemProperty(key).orNull?.let { value -> systemProperty(key, value) }
    }
}
