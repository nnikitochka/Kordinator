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
    api(project(":kordinator-application"))
    api(project(":kordinator-api"))
    api(project(":kordinator-domain"))
    api("io.ktor:ktor-http-jvm:3.6.0")
    api("io.ktor:ktor-server-core-jvm:3.6.0")
    api("org.jetbrains.kotlinx:kotlinx-coroutines-core-jvm:1.11.0")
    api("io.micrometer:micrometer-core:1.15.3")
    api("javax.cache:cache-api:1.1.1")
    implementation("io.ktor:ktor-utils-jvm:3.6.0")
    implementation("io.ktor:ktor-server-auth-jvm:3.6.0")
    implementation("io.ktor:ktor-server-content-negotiation-jvm:3.6.0")
    implementation("io.ktor:ktor-serialization-kotlinx-json-jvm:3.6.0")
    implementation("com.google.guava:guava:30.1-jre") {
        exclude(group = "org.checkerframework", module = "checker-qual")
    }
    constraints {
        implementation("com.google.errorprone:error_prone_annotations:2.40.0")
    }
    testImplementation("io.ktor:ktor-server-test-host-jvm:3.6.0")
    testImplementation(kotlin("test-junit5"))
    testImplementation("org.junit.jupiter:junit-jupiter:5.12.2")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.junit.vintage:junit-vintage-engine:5.12.2") {
        exclude(group = "org.hamcrest", module = "hamcrest-core")
    }
    testImplementation("org.hamcrest:hamcrest-core:3.0")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:1.12.2")
    testRuntimeOnly("ch.qos.logback:logback-classic:1.5.18")
}

tasks.test {
    useJUnitPlatform()
    forkEvery = 1
}
