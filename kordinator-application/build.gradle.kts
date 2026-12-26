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
    api(project(":kordinator-domain"))
    api(project(":kordinator-repositories"))
    constraints {
        implementation("com.google.errorprone:error_prone_annotations:2.40.0")
        // Версии из прежнего полного графа; нужны и потребителям публичных типов Chameleon.
        api("commons-io:commons-io:2.19.0")
        api("commons-collections:commons-collections:3.2.2")
    }
    api("org.jetbrains.kotlinx:kotlinx-coroutines-core-jvm:1.11.0")
    api("javax.cache:cache-api:1.1.1")
    api("org.apache.commons:commons-configuration2:2.12.0") {
        exclude(group = "commons-logging", module = "commons-logging")
    }
    api("org.apache.lucene:lucene-core:8.9.0")
    api("net.jthink:jaudiotagger:3.0.1")
    api("io.dropwizard.metrics:metrics-core:4.2.35")
    api("com.github.muff1nman.chameleon:core:2.0.0-RELEASE") {
        exclude(group = "commons-logging", module = "commons-logging")
        exclude(group = "javax.xml.stream", module = "stax-api")
        exclude(group = "stax", module = "stax-api")
        exclude(group = "org.springframework", module = "spring-context")
        exclude(group = "commons-collections", module = "commons-collections")
    }
    api("com.github.muff1nman.chameleon:playlist-xspf:2.0.0-RELEASE") {
        exclude(group = "commons-logging", module = "commons-logging")
        exclude(group = "javax.xml.stream", module = "stax-api")
        exclude(group = "stax", module = "stax-api")
    }
    implementation("com.github.nnikitochka:LrcLib:1.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json-jvm:1.11.0")
    implementation("org.jetbrains.kotlin:kotlin-reflect:2.5.0")
    implementation("org.apache.lucene:lucene-analyzers-common:8.9.0")
    implementation("com.google.guava:guava:30.1-jre") {
        exclude(group = "org.checkerframework", module = "checker-qual")
    }
    implementation("io.dropwizard.metrics:metrics-jmx:4.2.35")
    implementation("org.hibernate.validator:hibernate-validator:8.0.3.Final")
    implementation("jakarta.validation:jakarta.validation-api:3.0.2")
    implementation("jakarta.annotation:jakarta.annotation-api:2.1.1")
    implementation("org.bouncycastle:bcprov-jdk18on:1.81")
    implementation("org.apache.commons:commons-collections4:4.5.0")
    implementation("commons-codec:commons-codec:1.18.0")
    implementation("de.androidpit:color-thief:1.1.2")
    implementation("commons-io:commons-io:2.19.0")
    implementation("commons-lang:commons-lang:2.6")
    implementation("org.apache.commons:commons-lang3:3.17.0")
    implementation("org.apache.httpcomponents:httpcore:4.4.16")
    implementation("org.apache.httpcomponents:httpclient:4.5.14")
    implementation("jakarta.mail:jakarta.mail-api:2.1.3")
    implementation("de.u-mass:lastfm-java:0.1.2")
    implementation("commons-beanutils:commons-beanutils:1.9.4") {
        exclude(group = "commons-logging", module = "commons-logging")
    }
    implementation("org.slf4j:slf4j-api:2.0.19")
    runtimeOnly("org.eclipse.angus:angus-mail:2.0.4")
    testImplementation("com.fasterxml.jackson.module:jackson-module-kotlin:2.19.2")
    testImplementation("com.fasterxml.jackson.datatype:jackson-datatype-jsr310:2.19.2")
    testImplementation(kotlin("test-junit5"))
    testImplementation("org.junit.jupiter:junit-jupiter:5.12.2")
    testImplementation("org.mockito:mockito-core:5.17.0")
    testImplementation("org.assertj:assertj-core:3.27.4")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:1.12.2")
    // Совпадает с прежним тестовым classpath основного модуля; поддерживает JDK 25.
    testRuntimeOnly("net.bytebuddy:byte-buddy:1.17.6")
    testRuntimeOnly("net.bytebuddy:byte-buddy-agent:1.17.7")
    testRuntimeOnly("ch.qos.logback:logback-classic:1.5.18")
}

tasks.test {
    useJUnitPlatform()
    forkEvery = 1
    doFirst {
        val agent = configurations.testRuntimeClasspath.get().files
            .firstOrNull { it.name.startsWith("byte-buddy-agent-") }
        if (agent != null) jvmArgs("-javaagent:${agent.absolutePath}")
    }
}
