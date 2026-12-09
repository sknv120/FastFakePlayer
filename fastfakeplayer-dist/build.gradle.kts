plugins {
    java
}

val bundleProjects = listOf(
    ":fastfakeplayer-api",
    ":fastfakeplayer-core",
    ":nms-v1_21_1",
    ":nms-v1_21_4",
    ":nms-v1_21_8",
    ":nms-v1_21_11"
)

bundleProjects.forEach { path ->
    evaluationDependsOn(path)
}

tasks.named<Jar>("jar") {
    archiveBaseName.set("FastFakePlayer")
    archiveVersion.set(project.version.toString())
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE

    manifest {
        attributes(
            "paperweight-mappings-namespace" to "mojang",
            "Implementation-Title" to "FastFakePlayer",
            "Implementation-Version" to project.version.toString()
        )
    }

    bundleProjects.forEach { path ->
        val sub = project(path)
        dependsOn(sub.tasks.named("classes"))
        from(sub.the<SourceSetContainer>().named("main").map { it.output })
    }
}
