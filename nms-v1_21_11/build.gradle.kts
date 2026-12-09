plugins {
    `java-library`
    id("io.papermc.paperweight.userdev")
}

paperweight.reobfArtifactConfiguration = io.papermc.paperweight.userdev.ReobfArtifactConfiguration.MOJANG_PRODUCTION

dependencies {
    compileOnly(project(":fastfakeplayer-api"))
    paperweight.paperDevBundle("1.21.11-R0.1-SNAPSHOT")
}
