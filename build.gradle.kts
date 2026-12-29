buildscript {
    repositories {
        google()
        mavenCentral()
    }
    dependencies { classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.4.10") }
}

plugins {
    id("com.android.application") version "9.3.2" apply false
    id("com.android.library") version "9.3.2" apply false
    id("dev.rikka.tools.refine") version "4.4.0" apply false
}

subprojects {
    // SESL occupies the corresponding AndroidX and Material namespaces.
    configurations.configureEach {
        listOf(
            "androidx.core" to "core", "androidx.core" to "core-ktx",
            "androidx.appcompat" to "appcompat", "androidx.fragment" to "fragment",
            "androidx.fragment" to "fragment-ktx", "androidx.customview" to "customview",
            "androidx.coordinatorlayout" to "coordinatorlayout", "androidx.drawerlayout" to "drawerlayout",
            "androidx.viewpager" to "viewpager", "androidx.viewpager2" to "viewpager2",
            "androidx.preference" to "preference", "androidx.recyclerview" to "recyclerview",
            "androidx.slidingpanelayout" to "slidingpanelayout",
            "androidx.swiperefreshlayout" to "swiperefreshlayout",
            "com.google.android.material" to "material",
        ).forEach { (group, module) -> exclude(group = group, module = module) }
    }
    if (name.startsWith("sesl-")) {
        apply(plugin = "com.android.library")
        // Mirror One UI Design's Samsung framework bindings. The compile-only
        // SemView/SemTextView stubs must not remain in the library bytecode.
        if (name == "sesl-design" || name == "sesl-stub") apply(plugin = "dev.rikka.tools.refine")
        apply(from = rootProject.file("gradle/oneui-source.gradle"))
    }
}
