plugins {
    `java-library`
    kotlin("jvm")
    kotlin("plugin.serialization")
}

group = "su.nnedition.kord"
version = "0.1.0"

repositories {
    mavenCentral()
}

dependencies {
    api("org.jetbrains.kotlinx:kotlinx-serialization-core-jvm:1.11.0")
    testImplementation("org.jetbrains.kotlinx:kotlinx-serialization-json-jvm:1.11.0")
    testImplementation(kotlin("test-junit5"))
    testImplementation("org.junit.jupiter:junit-jupiter:5.12.2")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:1.12.2")
}

kotlin {
    jvmToolchain(25)
}

tasks.test {
    useJUnitPlatform()
}