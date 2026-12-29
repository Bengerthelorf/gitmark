pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        val login = providers.environmentVariable("ONEUI_MAVEN_USER")
        val token = providers.environmentVariable("ONEUI_MAVEN_TOKEN")
        if (login.isPresent && token.isPresent) {
            mapOf(
                "oneui-design" to "io.github.tribalfs",
                "sesl-androidx" to "sesl.androidx.*",
                "sesl-material-components-android" to "sesl.com.google.android.material",
            ).forEach { (repository, groups) ->
                maven {
                    name = "GitHubPackages-$repository"
                    url = uri("https://maven.pkg.github.com/tribalfs/$repository")
                    credentials {
                        username = login.get()
                        password = token.get()
                    }
                    content { includeGroupByRegex(groups.replace(".", "\\.").replace("*", ".*")) }
                }
            }
        }
    }
}
rootProject.name = "GitMark"
include(":app")

// The published artifacts and the source build share the same app module.
val upstream = file(providers.gradleProperty("oneuiSources").orElse(".oneui").get())
if (upstream.resolve("design/lib").isDirectory) {
    val jetpack = listOf("core", "core-ktx", "appcompat", "customview",
        "coordinatorlayout", "drawerlayout", "fragment", "indexscroll",
        "picker-basic", "picker-color", "preference", "recyclerview", "slidingpanelayout",
        "swiperefreshlayout", "viewpager", "viewpager2")
    val sources = jetpack.associateWith { name ->
        "androidx/${name.substringBefore('-')}/$name"
    } + mapOf("material" to "material/lib", "stub" to "design/stub", "design" to "design/lib")
    for ((name, path) in sources) {
        include(":sesl-$name")
        project(":sesl-$name").apply {
            projectDir = upstream.resolve(path)
            // Use GitMark's small build adapter instead of upstream's publishing plugins.
            buildFileName = "gitmark-source.gradle"
        }
    }
    dependencyResolutionManagement.versionCatalogs {
        create("jetpack") { from(files(upstream.resolve("androidx/gradle/libs.versions.toml"))) }
        create("designLibs") { from(files(upstream.resolve("design/gradle/libs.versions.toml"))) }
    }
}
