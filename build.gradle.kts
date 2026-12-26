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
        maven("https://jitpack.io") {
            content { includeModule("com.github.nnikitochka", "LrcLib") }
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
    ":kordinator-application" to setOf(":kordinator-domain", ":kordinator-repositories"),
    ":kordinator-http" to setOf(":kordinator-api", ":kordinator-domain", ":kordinator-application"),
    ":kordinator-main" to setOf(":kordinator-api", ":kordinator-domain", ":kordinator-repositories", ":kordinator-persistence", ":kordinator-application", ":kordinator-http"),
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
            // Граф закрывает межмодульные зависимости; отдельно проверяем прямые импорты внешних API.
            val noStorageImports = setOf(
                ":kordinator-model", ":kordinator-domain", ":kordinator-repositories",
                ":kordinator-api", ":kordinator-application", ":kordinator-http",
            )
            val noTransportImports = noStorageImports - ":kordinator-http" + ":kordinator-persistence"
            val storageImport = Regex("""^\s*import\s+(?:static\s+)?(java\.sql|javax\.sql|su\.nnedition\.kord\.dao)\.""")
            val transportImport = Regex("""^\s*import\s+(?:static\s+)?io\.ktor\.""")
            val violations = rootProject.subprojects.flatMap { module ->
                module.fileTree("src/main") { include("**/*.kt", "**/*.java") }.files.flatMap { file ->
                    file.readLines().mapIndexedNotNull { index, line ->
                        val forbidden = module.path in noStorageImports && storageImport.containsMatchIn(line) ||
                            module.path in noTransportImports && transportImport.containsMatchIn(line)
                        if (forbidden) "${module.path}:${file.relativeTo(module.projectDir)}:${index + 1}" else null
                    }
                }
            }
            check(violations.isEmpty()) { "Запрещённые импорты в архитектурных слоях: ${violations.joinToString()}" }
            logger.lifecycle("Граф межмодульных зависимостей и границы импорта соответствуют архитектуре.")
        }
    }
}

subprojects {
    plugins.withId("java") {
        tasks.named("check") { dependsOn(checkModuleDependencies) }
    }
}
