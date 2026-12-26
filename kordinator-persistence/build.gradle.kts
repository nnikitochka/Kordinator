import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("jvm")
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
    api(project(":kordinator-repositories"))
    api(project(":kordinator-domain"))
    implementation("com.google.guava:guava:30.1-jre") {
        exclude(group = "org.checkerframework", module = "checker-qual")
    }
    implementation("commons-lang:commons-lang:2.6")
    implementation("org.apache.commons:commons-lang3:3.17.0")
    implementation("org.slf4j:slf4j-api:2.0.17")
    implementation("org.liquibase:liquibase-core:4.33.0")
    implementation("commons-io:commons-io:2.19.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json-jvm:1.11.0")
}
