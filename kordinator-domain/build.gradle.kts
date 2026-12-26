import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("jvm")
    kotlin("plugin.serialization")
    `java-library`
}

kotlin {
    jvmToolchain(25)
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_25)
        javaParameters.set(true)
    }
}

dependencies {
    constraints {
        // Версия из ранее проверенного полного графа зависимостей Kordinator.
        implementation("com.google.errorprone:error_prone_annotations:2.40.0")
    }
    api(project(":kordinator-model"))
    api("org.jetbrains.kotlinx:kotlinx-serialization-json-jvm:1.11.0")
    implementation("com.google.guava:guava:30.1-jre") {
        exclude(group = "org.checkerframework", module = "checker-qual")
    }
    implementation("commons-io:commons-io:2.16.1")
    implementation("commons-lang:commons-lang:2.6")
    implementation("org.apache.commons:commons-lang3:3.17.0")
    api("org.apache.commons:commons-collections4:4.5.0")
    implementation("org.apache.maven:maven-artifact:3.6.0")
}
