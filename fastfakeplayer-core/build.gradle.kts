plugins {
    `java-library`
}

val paperApiBaseVersion: String by project
val commandApiVersion: String by project
val placeholderApiVersion: String by project
val gsonVersion: String by project

dependencies {
    api(project(":fastfakeplayer-api"))
    compileOnly("io.papermc.paper:paper-api:$paperApiBaseVersion")
    compileOnly("dev.jorel:commandapi-paper-core:$commandApiVersion")
    compileOnly("me.clip:placeholderapi:$placeholderApiVersion")
    compileOnly("com.google.code.gson:gson:$gsonVersion")
}

tasks.named<ProcessResources>("processResources") {
    val props = mapOf("version" to project.version.toString())
    inputs.properties(props)
    filteringCharset = "UTF-8"
    filesMatching("plugin.yml") {
        expand(props)
    }
}
