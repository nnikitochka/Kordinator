import org.gradle.api.artifacts.ProjectDependency
import org.gradle.api.tasks.Copy
import org.gradle.api.tasks.Exec

plugins {
    kotlin("jvm") version "2.5.0" apply false
    kotlin("plugin.serialization") version "2.5.0" apply false
    id("com.gradleup.shadow") version "9.6.1" apply false
}

group = "su.nnedition.kord"
version = providers.gradleProperty("kordinatorVersion").getOrElse("0.1.0")

allprojects {
    group = rootProject.group
    version = rootProject.version

    repositories {
        mavenCentral()
        maven {
            name = "projectArtifacts"
            url = rootProject.layout.projectDirectory.dir("repo").asFile.toURI()
        }
    }
}

tasks.register<Copy>("prepareDockerContext") {
    group = "distribution"
    description = "Copies the executable Kordinator jar into the Docker build context."
    dependsOn(":kordinator-main:shadowJar")
    from(project(":kordinator-main").layout.buildDirectory.file("libs/kordinator.jar"))
    into(layout.projectDirectory.dir("install/docker/build/dependency"))
}

tasks.register<Exec>("dockerBuild") {
    group = "distribution"
    description = "Builds the local Kordinator Docker image."
    dependsOn("prepareDockerContext")
    workingDir(layout.projectDirectory.dir("install/docker"))
    commandLine("docker", "build", "-t", "ghcr.io/nnikitochka/kordinator:latest", ".")
}

val expectedModuleDependencies = mapOf(
    ":kordinator-model" to emptySet<String>(),
    ":kordinator-api" to setOf(":kordinator-model"),
    ":kordinator-domain" to setOf(":kordinator-model"),
    ":kordinator-repositories" to setOf(":kordinator-domain"),
    ":kordinator-persistence" to setOf(":kordinator-domain", ":kordinator-repositories"),
    ":kordinator-main" to setOf(":kordinator-api", ":kordinator-domain", ":kordinator-repositories", ":kordinator-persistence"),
)

val checkModuleDependencies = tasks.register("checkModuleDependencies") {
    group = "verification"
    description = "Проверяет согласованный граф межмодульных зависимостей."
}

gradle.projectsEvaluated {
    val actual = rootProject.subprojects.associate { module ->
        module.path to module.configurations.flatMap { configuration ->
            configuration.dependencies.withType(ProjectDependency::class.java).map { it.path }
        }.toSet()
    }
    checkModuleDependencies.configure {
        doLast {
            check(actual == expectedModuleDependencies) {
                "Несогласованный граф модулей. Ожидалось: $expectedModuleDependencies; фактически: $actual"
            }
            logger.lifecycle("Граф межмодульных зависимостей соответствует архитектуре.")
        }
    }
}

subprojects {
    plugins.withId("java") {
        tasks.named("check") { dependsOn(checkModuleDependencies) }
    }
}
