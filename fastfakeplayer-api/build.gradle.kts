plugins {
    `java-library`
}

val paperApiBaseVersion: String by project

dependencies {
    compileOnly("io.papermc.paper:paper-api:$paperApiBaseVersion")
}
