pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
        maven("https://repo.papermc.io/repository/maven-public/")
    }
}

rootProject.name = "FastFakePlayer"

include(
    "fastfakeplayer-api",
    "fastfakeplayer-core",
    "nms-v1_21_1",
    "nms-v1_21_4",
    "nms-v1_21_8",
    "nms-v1_21_11",
    "fastfakeplayer-dist"
)
